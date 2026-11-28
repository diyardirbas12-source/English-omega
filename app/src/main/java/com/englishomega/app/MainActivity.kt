package com.englishomega.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.englishomega.app.audio.AndroidSpeechRecognizer
import com.englishomega.app.audio.AndroidTextSpeaker
import com.englishomega.app.audio.OfflineAudioRecorder
import com.englishomega.app.nativeai.OfflineNativeEngines
import com.englishomega.app.audio.SherpaKokoroSpeaker
import com.englishomega.app.models.OfflineModelManagerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.englishomega.app.data.ai.TutorClient
import com.englishomega.app.data.room.LearningDatabaseProvider
import com.englishomega.app.data.room.ConversationMessageEntity
import com.englishomega.app.data.room.LearningProgressEntity
import com.englishomega.app.data.room.MistakeEntity
import com.englishomega.app.domain.CefrLevel
import com.englishomega.app.domain.AdaptiveLearningEngine
import com.englishomega.app.domain.ExerciseAttempt
import com.englishomega.app.domain.ExerciseType
import com.englishomega.app.domain.CefrPlacementDialog
import com.englishomega.app.domain.AdaptivePracticeDialog
import com.englishomega.app.domain.SpacedRepetitionService
import com.englishomega.app.domain.RecallGrade
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private val NightScheme = darkColorScheme(
    primary = Color(0xFFB4A7FF), secondary = Color(0xFF65D6C4),
    background = Color(0xFF090C14), surface = Color(0xFF151B29),
    onBackground = Color(0xFFF4F4FA), onSurface = Color(0xFFF4F4FA)
)
private enum class TutorState { OFFLINE, IDLE, LISTENING, THINKING, SPEAKING }
private data class ChatMessage(val text: String, val fromTutor: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = NightScheme) { EnglishOmegaApp() } }
    }
}


@Composable
private fun EmmaAnimatedPortrait(state: TutorState, audioLevel: Float) {
    val motion = rememberInfiniteTransition(label = "emma_motion")
    val floatY by motion.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "emma_float"
    )
    val pulse = 0.25f + audioLevel.coerceIn(0f, 1f) * 1.4f
    val targetScale = when (state) {
        TutorState.LISTENING -> 1.025f
        TutorState.THINKING -> 1.012f
        TutorState.SPEAKING -> 1.025f + audioLevel.coerceIn(0f, 1f) * 0.018f
        else -> 1f
    }
    val stateScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "emma_state_scale"
    )
    val tilt = when (state) {
        TutorState.LISTENING -> -1.2f
        TutorState.THINKING -> 0.8f
        else -> 0f
    }

    Box(
        modifier = Modifier.width(112.dp).height(128.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Image(
            painter = painterResource(id = R.drawable.tutor_emma),
            contentDescription = "Emma, AI English tutor",
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(18.dp))
                .graphicsLayer {
                    translationY = floatY
                    scaleX = stateScale
                    scaleY = stateScale
                    rotationZ = tilt
                },
            contentScale = ContentScale.Crop
        )
        if (state == TutorState.SPEAKING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 7.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val levels = listOf(0.55f, 0.9f, 1.25f, 0.8f, 1.05f, 0.65f, 0.95f)
                levels.forEachIndexed { index, level ->
                    val wave = if (index % 2 == 0) pulse else 1.76f - pulse
                    Box(
                        Modifier
                            .padding(horizontal = 1.5.dp)
                            .width(3.dp)
                            .height((8f + 12f * level * wave).dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF75E6D0))
                    )
                }
            }
        }
        if (state == TutorState.LISTENING) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp),
                color = Color(0xCC172D39),
                shape = RoundedCornerShape(50)
            ) {
                Text("● تستمع", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    color = Color(0xFF8BE8D7), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EnglishOmegaApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val database = remember(context) { LearningDatabaseProvider.get(context) }
    val dao = remember(database) { database.learningDao() }
    val spaced = remember(dao) { SpacedRepetitionService(dao) }
    val vocabulary by spaced.observeAll().collectAsState(initial = emptyList())
    val dueWords by spaced.observeDue().collectAsState(initial = emptyList())
    val savedExerciseRows by dao.observeExerciseAttempts().collectAsState(initial = emptyList())
    val adaptiveAttempts = remember(savedExerciseRows) {
        savedExerciseRows.map { row ->
            ExerciseAttempt(
                exerciseId = row.exerciseId,
                level = CefrLevel.from(row.level),
                type = runCatching { ExerciseType.valueOf(row.type) }.getOrDefault(ExerciseType.GRAMMAR),
                correct = row.correct,
                answeredAt = row.answeredAt
            )
        }
    }
    var showVocabulary by remember { mutableStateOf(false) }
    var newWord by remember { mutableStateOf("") }
    var newMeaning by remember { mutableStateOf("") }
    var newExample by remember { mutableStateOf("") }
    val tutorClient = remember { TutorClient() }
    var input by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("local-model") }
    var apiKey by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(CefrLevel.B1) }
    val nextLessons = remember(adaptiveAttempts, level) {
        AdaptiveLearningEngine().planNextLessons(adaptiveAttempts, level)
    }
    var tutorState by remember { mutableStateOf(TutorState.OFFLINE) }
    var speechLevel by remember { mutableFloatStateOf(0f) }
    var engineRevision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("لم يتم تحميل نموذج ذكاء اصطناعي بعد. افتح «النماذج» لإضافة نموذج محلي.") }
    var showSettings by remember { mutableStateOf(false) }
    var showModelManager by remember { mutableStateOf(false) }
    var showPlacement by remember { mutableStateOf(false) }
    var showPractice by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf(ChatMessage("Hello! I’m Emma. I can help you practise English, correct your sentences and explain mistakes in Arabic.", true)) }
    val history = remember { mutableStateListOf<Pair<String, String>>() }
    var conversationReady by remember { mutableStateOf(false) }
    var continuousConversation by remember { mutableStateOf(false) }
    var pendingContinuousPermission by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                continuousConversation = false
                pendingContinuousPermission = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val speaker = remember(context) { AndroidTextSpeaker(context) }
    val kokoroSpeaker = remember(context) { SherpaKokoroSpeaker(context) }
    val offlineEngines = remember { OfflineNativeEngines() }
    val offlineRecorder = remember { OfflineAudioRecorder() }
    val speech = remember(context) {
        AndroidSpeechRecognizer(context, onResult = { input = it; tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE },
            onError = { status = it; tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE })
    }
    fun startVoiceInput() {
        if (offlineEngines.isWhisperLoaded) {
            scope.launch {
                tutorState = TutorState.LISTENING
                status = "جارٍ تسجيل الصوت محلياً…"
                val result = runCatching { offlineRecorder.record(6) }
                    .mapCatching { pcm -> offlineEngines.transcribe(pcm).getOrThrow() }
                result.onSuccess { text ->
                    input = text
                    status = if (text.isBlank()) "لم يتم التعرف على كلام واضح." else "تم التعرف على الكلام محلياً باستخدام Whisper."
                }.onFailure { status = "تعذر التسجيل أو التفريغ: ${it.message}" }
                tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE
            }
        } else {
            tutorState = TutorState.LISTENING
            status = "Whisper غير محمّل؛ يستخدم التطبيق التعرف الصوتي المدمج مؤقتاً. حمّل Whisper للتعرف المحلي."
            speech.start()
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (pendingContinuousPermission) {
                pendingContinuousPermission = false
                continuousConversation = true
            } else {
                startVoiceInput()
            }
        } else {
            pendingContinuousPermission = false
            continuousConversation = false
            status = "يجب السماح باستخدام الميكروفون لتفعيل الإملاء الصوتي."
        }
    }
    DisposableEffect(Unit) { onDispose { speech.destroy(); speaker.shutdown(); kokoroSpeaker.release(); offlineEngines.releaseAll() } }

    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { dao.getRecentConversationMessages(200).reversed() }
        if (saved.isNotEmpty()) {
            messages.clear()
            history.clear()
            saved.forEach { row ->
                val fromTutor = row.role == "assistant"
                messages.add(ChatMessage(row.content, fromTutor))
                history.add(row.role to row.content)
            }
        }
        conversationReady = true
        status = "جارٍ تثبيت نماذج الذكاء الاصطناعي المضمّنة داخل التطبيق…"
        val bundled = withContext(Dispatchers.IO) {
            com.englishomega.app.models.BundledModelInstaller.install(context)
        }
        if (bundled.isFailure) {
            status = "تعذر تجهيز النماذج المضمّنة: " + bundled.exceptionOrNull()?.message
            tutorState = TutorState.OFFLINE
            return@LaunchedEffect
        }
        status = "تم تجهيز ملفات النماذج؛ جارٍ تشغيل المحركات المحلية…"
        val modelRoot = java.io.File(context.filesDir, "models")
        val gguf = java.io.File(modelRoot, "llama").listFiles()
            ?.firstOrNull { it.isFile && it.extension.equals("gguf", true) && it.length() > 0L }
        val whisper = java.io.File(modelRoot, "whisper").listFiles()
            ?.firstOrNull { it.isFile && it.extension.equals("bin", true) && it.length() > 0L }
        if (gguf != null) offlineEngines.loadLlama(gguf).onFailure {
            status = "تعذر تحميل نموذج اللغة المحفوظ: " + it.message
        }
        if (whisper != null) offlineEngines.loadWhisper(whisper).onFailure {
            status = "تعذر تحميل نموذج Whisper المحفوظ: " + it.message
        }
        val kokoroReady = withContext(Dispatchers.IO) { kokoroSpeaker.initialize() }
        engineRevision++
        tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE
        status = buildList {
            add(if (offlineEngines.isLlamaLoaded) "نموذج Qwen المحلي جاهز" else "تعذر تشغيل Qwen المحلي")
            add(if (offlineEngines.isWhisperLoaded) "Whisper جاهز" else "تعذر تشغيل Whisper")
            add(if (kokoroReady) "صوت Emma Kokoro جاهز" else "تعذر تشغيل Kokoro")
        }.joinToString(" • ")
    }

    LaunchedEffect(Unit) {
        if (dao.observeProgress().first() == null) dao.saveProgress(LearningProgressEntity())
    }

    fun sendMessage() {
        val question = input.trim()
        if (question.isEmpty() || busy) return
        if (!conversationReady) {
            status = "جارٍ استعادة سجل المحادثة؛ انتظر لحظة ثم أرسل رسالتك."
            return
        }
        input = ""
        messages.add(ChatMessage(question, false))
        history.add("user" to question)
        busy = true
        tutorState = TutorState.THINKING
        status = "Emma is preparing a response…"
        scope.launch {
            // Persist the user turn before generating/persisting Emma's reply to preserve order.
            withContext(Dispatchers.IO) {
                dao.insertConversationMessage(ConversationMessageEntity(role = "user", content = question))
                dao.trimConversationHistory(200)
            }
            val result = if (offlineEngines.isLlamaLoaded) {
                val prompt = buildString {
                    append("<|im_start|>system\n")
                    append("""You are Emma, a context-aware and precise English tutor.
                        |Student CEFR level: ${level.name}.
                        |Treat this as one continuous conversation, not isolated messages.
                        |Use recent turns to resolve references such as "it", "that", "the previous one", "why?", and short follow-ups.
                        |Preserve the current topic, stated goals, constraints, and facts already established. Do not ask the student to repeat known information.
                        |Answer short follow-ups in the context of the immediately preceding exchange.
                        |If multiple interpretations remain plausible and materially change the answer, ask one concise clarification question.
                        |Never invent personal facts or learning progress.
                        |Adapt English complexity to the student's CEFR level. Explain important corrections and grammar in concise Arabic.
                        |When correcting, include a line beginning exactly with "Correction: " followed by the corrected sentence.
                        |Avoid repeating explanations unless asked. Ask at most one useful follow-up question.
                        |<|im_end|>
                        |""".trimMargin())
                    history.dropLast(1).takeLast(16).forEach { (role, text) ->
                        append(if (role == "user") "<|im_start|>user\n" else "<|im_start|>assistant\n")
                        append(text)
                        append("<|im_end|>\n")
                    }
                    append("<|im_start|>user\n")
                    append(question)
                    append("<|im_end|>\n<|im_start|>assistant\n")
                }
                offlineEngines.generate(prompt, 320).map { com.englishomega.app.data.ai.TutorReply(it) }
            } else if (endpoint.isNotBlank()) {
                tutorClient.reply(endpoint, apiKey, model, level.name, history.dropLast(1).toList(), question)
            } else {
                Result.failure(IllegalStateException("لم يتم تحميل نموذج لغة محلي ولم يتم إعداد خادم خارجي. افتح «النماذج» لتحميل GGUF، أو أدخل عنوان خادم صالحاً من الإعدادات."))
            }
            result.onSuccess { answer ->
                messages.add(ChatMessage(answer.text, true))
                history.add("assistant" to answer.text)
                withContext(Dispatchers.IO) {
                    dao.insertConversationMessage(ConversationMessageEntity(role = "assistant", content = answer.text))
                    dao.trimConversationHistory(200)
                }
                val correction = Regex("(?im)^\\s*Correction:\\s*(.+)$").find(answer.text)?.groupValues?.getOrNull(1)
                if (correction != null) {
                    dao.insertMistake(MistakeEntity(originalText = question, correction = correction, explanationArabic = answer.text.take(1200)))
                }
                val previous = dao.observeProgress().first() ?: LearningProgressEntity()
                dao.saveProgress(previous.copy(
                    cefrLevel = level.name,
                    totalMessages = previous.totalMessages + 2,
                    totalMistakes = dao.mistakeCount(),
                    totalVocabulary = dao.vocabularyCount(),
                    updatedAt = System.currentTimeMillis()
                ))
                status = "تم الاتصال بالنموذج واستلام الإجابة."
                tutorState = TutorState.IDLE
            }.onFailure { error ->
                messages.add(ChatMessage("تعذر تشغيل نموذج Emma المحلي: " + (error.message ?: "خطأ غير معروف") + "\nافتح «النماذج» وثبّت نموذج Qwen المتوافق.", true))
                status = "لم يتم توليد إجابة؛ محرك اللغة المحلي غير متاح."
                tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE
            }
            busy = false
        }
    }

    LaunchedEffect(continuousConversation) {
        if (!continuousConversation) return@LaunchedEffect
        if (!offlineEngines.isWhisperLoaded || !offlineEngines.isLlamaLoaded) {
            status = "المحادثة المستمرة تتطلب تحميل Whisper وQwen المحليين."
            continuousConversation = false
            return@LaunchedEffect
        }
        try {
            while (continuousConversation) {
                tutorState = TutorState.LISTENING
                status = "تحدث الآن؛ ستتوقف Emma تلقائياً عند انتهاء كلامك…"
                val audio = offlineRecorder.recordUntilSilence()
                if (!continuousConversation) break
                if (audio.isEmpty()) continue

                val transcription = offlineEngines.transcribe(audio)
                if (transcription.isFailure) {
                    status = "تعذر تفريغ الصوت: ${transcription.exceptionOrNull()?.message}"
                    continue
                }
                val recognizedText = transcription.getOrNull()?.trim().orEmpty()
                if (recognizedText.isBlank()) continue

                input = recognizedText
                sendMessage()
                while (busy && continuousConversation) kotlinx.coroutines.delay(100)
                if (!continuousConversation) break

                val answer = messages.lastOrNull { it.fromTutor }?.text.orEmpty()
                if (answer.isNotBlank()) {
                    tutorState = TutorState.SPEAKING
                    status = "Emma تجيب صوتياً…"
                    val played = kokoroSpeaker.speak(answer, speakerId = 7) { level ->
                        scope.launch(Dispatchers.Main.immediate) { speechLevel = level }
                    }
                    speechLevel = 0f
                    if (!played) status = "تعذر تشغيل صوت Emma؛ ستعود للاستماع بعد لحظة."
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            status = "توقفت المحادثة الصوتية: ${error.message}"
            continuousConversation = false
        } finally {
            speechLevel = 0f
            if (!continuousConversation) {
                tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE
            }
        }
    }

    if (showModelManager) OfflineModelManagerDialog(
        onDismiss = { showModelManager = false },
        onInstalled = { kind, installed ->
            scope.launch {
                when (kind) {
                    com.englishomega.app.models.OfflineModelKind.LLAMA_GGUF -> {
                        status = "جارٍ تحميل نموذج اللغة المحلي…"
                        offlineEngines.loadLlama(installed).onSuccess {
                            engineRevision++
                            tutorState = TutorState.IDLE
                            status = "تم تحميل نموذج llama.cpp المحلي بنجاح."
                        }.onFailure { status = "فشل تحميل llama.cpp: " + it.message }
                    }
                    com.englishomega.app.models.OfflineModelKind.WHISPER -> {
                        status = "جارٍ تحميل نموذج التعرف الصوتي…"
                        offlineEngines.loadWhisper(installed).onSuccess {
                            engineRevision++
                            status = "تم تحميل whisper.cpp بنجاح."
                        }.onFailure { status = "فشل تحميل Whisper: " + it.message }
                    }
                    com.englishomega.app.models.OfflineModelKind.KOKORO_ZIP -> {
                        status = "جارٍ تهيئة Kokoro…"
                        val ready = withContext(Dispatchers.IO) { kokoroSpeaker.initialize() }
                        engineRevision++
                        status = if (ready) "تم تثبيت Kokoro وتهيئته بنجاح." else
                            "اكتمل التنزيل، لكن ملفات Kokoro أو مساراتها غير مكتملة."
                    }
                }
            }
        }
    )
    if (showPractice) AdaptivePracticeDialog(dao = dao, level = level, onDismiss = { showPractice = false })
    if (showPlacement) CefrPlacementDialog(
        onDismiss = { showPlacement = false },
        onComplete = { result ->
            level = result.estimatedLevel
            scope.launch {
                val previous = dao.observeProgress().first() ?: LearningProgressEntity()
                dao.saveProgress(previous.copy(cefrLevel = result.estimatedLevel.name, updatedAt = System.currentTimeMillis()))
            }
        }
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    EmmaAnimatedPortrait(state = tutorState, audioLevel = speechLevel)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("ENGLISH Ω", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Emma • AI English Tutor", color = Color(0xFFAAAFC2), fontSize = 12.sp)
                        Text(
                            if (offlineEngines.isLlamaLoaded) "نموذج اللغة المحلي محمّل" else "لم يتم تحميل نموذج اللغة",
                            color = if (offlineEngines.isLlamaLoaded) MaterialTheme.colorScheme.secondary else Color(0xFFFFC078),
                            fontSize = 11.sp
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showModelManager = true }, modifier = Modifier.weight(1f)) { Text("النماذج", maxLines = 1) }
                    TextButton(onClick = { showPlacement = true }, modifier = Modifier.weight(1f)) { Text("اختبار CEFR", maxLines = 1) }
                    TextButton(onClick = { showPractice = true }, modifier = Modifier.weight(1f)) { Text("تدريب تكيفي", maxLines = 1) }
                    TextButton(onClick = { showSettings = !showSettings }, modifier = Modifier.weight(1f)) { Text(if (showSettings) "إغلاق" else "الإعدادات", maxLines = 1) }
                }
                OutlinedButton(
                    onClick = {
                        if (continuousConversation) {
                            continuousConversation = false
                            status = "تم إيقاف المحادثة الصوتية المستمرة."
                        } else {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (granted) continuousConversation = true
                            else {
                                pendingContinuousPermission = true
                                micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = continuousConversation || (offlineEngines.isWhisperLoaded && offlineEngines.isLlamaLoaded && !busy)
                ) {
                    Text(if (continuousConversation) "إيقاف المحادثة الصوتية المستمرة" else "بدء محادثة صوتية دون لمس الميكروفون")
                }
            }
            if (showSettings) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("إعداد اتصال نموذج الذكاء الاصطناعي", fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("عنوان API الأساسي") },
                            supportingText = { Text("مثال: http://192.168.1.10:8080/v1") })
                        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("اسم النموذج") })
                        OutlinedTextField(apiKey, { apiKey = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("API Key (اختياري)") })
                        Text("لا تحفظ مفتاحاً سرياً في المستودع أو داخل APK.", color = Color(0xFFFFC078), fontSize = 11.sp)
                        Button(onClick = {
                            scope.launch {
                                status = withContext(Dispatchers.IO) {
                                    runCatching { com.englishomega.app.nativeai.NativeEngines.engineInfo() }
                                        .getOrElse { "تعذر تحميل المكتبة الأصلية: ${it.message}" }
                                }
                            }
                        }) { Text("فحص مكتبات llama.cpp و whisper.cpp") }
                        Button(onClick = {
                            scope.launch {
                                status = "جارٍ فحص ملفات النماذج المحلية…"
                                val modelRoot = java.io.File(context.filesDir, "models")
                                val gguf = java.io.File(modelRoot, "llama").listFiles()?.firstOrNull { it.isFile && it.extension.equals("gguf", true) }
                                val whisper = java.io.File(modelRoot, "whisper").listFiles()?.firstOrNull { it.isFile && it.extension.equals("bin", true) && it.length() > 0L }
                                val messages = mutableListOf<String>()
                                if (gguf != null) offlineEngines.loadLlama(gguf).onSuccess { messages += "LLM جاهز" }.onFailure { messages += "LLM: ${it.message}" }
                                else messages += "لم يُعثر على GGUF"
                                if (whisper != null) offlineEngines.loadWhisper(whisper).onSuccess { messages += "Whisper جاهز" }.onFailure { messages += "Whisper: ${it.message}" }
                                else messages += "لم يُعثر على نموذج Whisper"
                                status = messages.joinToString(" • ")
                            }
                        }) { Text("تحميل محركات الذكاء الاصطناعي المحلية") }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("مستوى التعلم", color = Color(0xFFAAAFC2), fontSize = 12.sp)
                        Text("${level.name} • ${level.title}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(level.descriptionArabic, color = Color(0xFFAAAFC2), fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("CEFR", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                        TextButton(onClick = {
                            val all = CefrLevel.entries
                            level = all[(all.indexOf(level) + 1) % all.size]
                        }) { Text("تغيير المستوى") }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("خطة التعلم التالية", fontWeight = FontWeight.Bold)
                    Text(
                        if (adaptiveAttempts.isEmpty()) "خطة مبدئية؛ ستتحسن الأولويات بعد تسجيل نتائج التدريبات."
                        else "تُحدَّث الخطة تلقائياً وفق آخر نتائجك المحفوظة.",
                        color = Color(0xFFAAAFC2), fontSize = 11.sp
                    )
                    nextLessons.forEachIndexed { index, lesson ->
                        val skillName = when (lesson.type) {
                            ExerciseType.GRAMMAR -> "القواعد"
                            ExerciseType.VOCABULARY -> "المفردات"
                            ExerciseType.READING -> "القراءة"
                            ExerciseType.LISTENING -> "الاستماع"
                            ExerciseType.WRITING -> "الكتابة"
                            ExerciseType.SPEAKING -> "المحادثة"
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Text("${index + 1}. $skillName", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${lesson.minutes} دقيقة", color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp)
                        }
                        Text(lesson.reasonArabic, color = Color(0xFFAAAFC2), fontSize = 11.sp)
                    }
                    TextButton(onClick = { showPractice = true }) { Text("ابدأ التدريب التكيفي") }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Saved words: " + vocabulary.size, fontWeight = FontWeight.SemiBold)
                        Text("Due today: " + dueWords.size, color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showVocabulary = !showVocabulary }) { Text("Vocabulary") }
                }
            }
            if (showVocabulary) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(newWord, { newWord = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("English word") })
                        OutlinedTextField(newMeaning, { newMeaning = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Arabic meaning") })
                        OutlinedTextField(newExample, { newExample = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Example") })
                        Button(onClick = { scope.launch { spaced.add(newWord, newMeaning, newExample, level.name); newWord = ""; newMeaning = ""; newExample = "" } }, enabled = newWord.isNotBlank() && newMeaning.isNotBlank()) { Text("Save word") }
                        Text("Words due for review", fontWeight = FontWeight.SemiBold)
                        if (dueWords.isEmpty()) Text("No words are due right now.", fontSize = 12.sp)
                        dueWords.take(3).forEach { word ->
                            Column {
                                Text(word.word, fontWeight = FontWeight.Bold)
                                Text(word.meaningArabic, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { scope.launch { spaced.grade(word.id, RecallGrade.AGAIN) } }) { Text("Again") }
                                    TextButton(onClick = { scope.launch { spaced.grade(word.id, RecallGrade.GOOD) } }) { Text("Good") }
                                    TextButton(onClick = { scope.launch { spaced.grade(word.id, RecallGrade.EASY) } }) { Text("Easy") }
                                }
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (tutorState) {
                    TutorState.OFFLINE -> "Emma غير متصلة بمحرك الذكاء الاصطناعي"
                    TutorState.IDLE -> if (engineRevision > 0 && offlineEngines.isLlamaLoaded) "Emma جاهزة • نموذج محلي" else "Emma بانتظار تحميل نموذج اللغة"
                    TutorState.LISTENING -> "Emma تستمع…"
                    TutorState.THINKING -> "Emma تفكر…"
                    TutorState.SPEAKING -> "Emma تتحدث…"
                }, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                itemsIndexed(messages) { _, message ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromTutor) Arrangement.Start else Arrangement.End) {
                        Card(Modifier.fillMaxWidth(0.9f), shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = if (message.fromTutor) MaterialTheme.colorScheme.surface else Color(0xFF30294F))) {
                            Column(Modifier.padding(12.dp)) {
                                Text(if (message.fromTutor) "EMMA" else "YOU", color = MaterialTheme.colorScheme.secondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(message.text, fontSize = 14.sp, lineHeight = 20.sp)
                                if (message.fromTutor) TextButton(onClick = {
                                    scope.launch {
                                        tutorState = TutorState.SPEAKING
                                        speechLevel = 0f
                                        try {
                                            val kokoroReady = withContext(Dispatchers.IO) { kokoroSpeaker.initialize() }
                                            if (kokoroReady) {
                                                val played = kokoroSpeaker.speak(message.text, speakerId = 7) { level ->
                                                    scope.launch(Dispatchers.Main.immediate) { speechLevel = level }
                                                }
                                                if (!played) status = "تعذر تشغيل صوت Emma."
                                            } else {
                                                status = "Kokoro غير مثبت؛ ثبّت نموذج النطق من «النماذج»."
                                            }
                                        } catch (error: Exception) {
                                            status = "تعذر تشغيل صوت Emma: ${error.message}"
                                        } finally {
                                            speechLevel = 0f
                                            tutorState = if (offlineEngines.isLlamaLoaded) TutorState.IDLE else TutorState.OFFLINE
                                        }
                                    }
                                }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Default.VolumeUp, contentDescription = "Speak", modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("استمع للنطق")
                                }
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("اكتب جملة باللغة الإنجليزية…") }, shape = RoundedCornerShape(16.dp),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (granted) startVoiceInput()
                            else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }) { Icon(Icons.Default.Mic, contentDescription = "Voice input", tint = MaterialTheme.colorScheme.secondary) }
                        IconButton(onClick = { sendMessage() }, enabled = input.isNotBlank() && !busy) {
                            Icon(Icons.Default.Send, contentDescription = "Send")
                        }
                    }
                }
            )
            Text(status, Modifier.align(Alignment.CenterHorizontally), color = Color(0xFF9CA4B8), fontSize = 10.sp)
        }
    }
}
