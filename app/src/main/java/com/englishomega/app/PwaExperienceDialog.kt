package com.englishomega.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import com.englishomega.app.audio.OfflineAudioRecorder
import com.englishomega.app.audio.SherpaKokoroSpeaker
import com.englishomega.app.data.room.*
import com.englishomega.app.nativeai.OfflineNativeEngines
import com.englishomega.app.models.OfflineModelInstaller
import com.englishomega.app.models.OfflineModelKind
import com.englishomega.app.models.ModelCatalog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Native capabilities behind the one PWA surface: Qwen inference, Whisper,
 * Kokoro, and the shared Room learning store.
 */
private class NativeLearningBridge(
    private val context: android.content.Context,
    private val dao: LearningDao,
    private val engines: OfflineNativeEngines,
    private val recorder: OfflineAudioRecorder,
    private val speaker: SherpaKokoroSpeaker,
    private val requestMicPermission: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writeMutex = Mutex()
    private val speechMutex = Mutex()
    private val modelMutex = Mutex()
    private val engineLoadMutex = Mutex()
    private val modelInstaller = OfflineModelInstaller(context.applicationContext)
    @Volatile private var webView: WebView? = null

    fun attach(view: WebView) { webView = view }

    private fun callback(function: String, id: String, value: String, failed: Boolean = false) {
        val safeId = JSONObject.quote(id)
        val safeValue = JSONObject.quote(value)
        webView?.post {
            webView?.evaluateJavascript(
                "window.NativeLearningBridge && window.EmmaNativeCallbacks?.$function($safeId,$safeValue,${failed});",
                null
            )
        }
    }

    @JavascriptInterface
    fun getModelStatus(): String = runCatching {
        val modelRoot = File(context.filesDir, "models")
        val llama = modelRoot.resolve("llama").listFiles()
            ?.firstOrNull { it.isFile && it.extension.equals("gguf", true) && it.length() > 0L }
        val whisper = modelRoot.resolve("whisper").listFiles()
            ?.firstOrNull { it.isFile && it.extension.equals("bin", true) && it.length() > 0L }
        val kokoroDir = File(context.filesDir, "tts/kokoro-en-v0_19")
        JSONObject()
            .put("qwenInstalled", llama != null)
            .put("qwenReady", engines.isLlamaLoaded)
            .put("qwenBytes", llama?.length() ?: 0L)
            .put("whisperInstalled", whisper != null)
            .put("whisperReady", engines.isWhisperLoaded)
            .put("whisperBytes", whisper?.length() ?: 0L)
            .put("kokoroInstalled", speaker.isModelInstalled())
            .put("kokoroReady", speaker.isInitialized())
            .put("forcedAlignerInstalled", speaker.isForcedAlignerInstalled())
            .put("kokoroBytes", listOf("model.onnx", "voices.bin", "tokens.txt", "lexicon-en-us.txt").sumOf { File(kokoroDir, it).takeIf { file -> file.isFile }?.length() ?: 0L })
            .toString()
    }.getOrElse { "{}" }

    @JavascriptInterface
    fun installRecommendedModel(requestId: String, kindName: String) {
        if (requestId.isBlank() || requestId.length > 80) return
        val kind = runCatching { OfflineModelKind.valueOf(kindName) }.getOrNull()
        if (kind == null) {
            callback("onModelResult", requestId, JSONObject().put("success", false).put("message", "نوع النموذج غير معروف.").toString(), true)
            return
        }
        scope.launch {
            modelMutex.withLock {
                try {
                    val spec = when (kind) {
                        OfflineModelKind.LLAMA_GGUF -> ModelCatalog.llama
                        OfflineModelKind.WHISPER -> ModelCatalog.whisper
                        OfflineModelKind.KOKORO_ZIP -> ModelCatalog.kokoro
                    }
                    modelInstaller.install(spec) { percent ->
                        callback("onModelProgress", requestId,
                            JSONObject().put("kind", kind.name).put("progress", percent).toString())
                    }
                    callback("onModelResult", requestId,
                        JSONObject().put("kind", kind.name).put("success", true)
                            .put("message", "تم تنزيل النموذج والتحقق من ملفاته. سيُحمّل عند أول استخدام لتقليل استهلاك الذاكرة.")
                            .put("status", getModelStatus()).toString())
                } catch (e: Exception) {
                    callback("onModelResult", requestId,
                        JSONObject().put("kind", kind.name).put("success", false)
                            .put("message", e.message ?: "فشل تنزيل النموذج أو تشغيله.").toString(), true)
                }
            }
        }
    }

    private suspend fun ensureLlamaReady() = engineLoadMutex.withLock {
        if (!engines.isLlamaLoaded) {
            val model = File(context.filesDir, "models/llama").listFiles()
                ?.firstOrNull { it.isFile && it.extension.equals("gguf", true) && it.length() > 0L }
            check(model != null) { "نزّل نموذج Qwen من الإعدادات أولاً." }
            engines.loadLlama(model).getOrThrow()
        }
    }

    private suspend fun ensureWhisperReady() = engineLoadMutex.withLock {
        if (!engines.isWhisperLoaded) {
            val model = File(context.filesDir, "models/whisper").listFiles()
                ?.firstOrNull { it.isFile && it.extension.equals("bin", true) && it.length() > 0L }
            check(model != null) { "نزّل نموذج Whisper من الإعدادات أولاً." }
            engines.loadWhisper(model).getOrThrow()
        }
    }

    private suspend fun ensureKokoroReady() = engineLoadMutex.withLock {
        if (!speaker.isInitialized()) {
            check(speaker.isModelInstalled()) { "نزّل نموذج Kokoro من الإعدادات أولاً." }
            check(withContext(Dispatchers.IO) { speaker.initialize() }) {
                "تعذر تهيئة نموذج Kokoro المحلي."
            }
        }
    }

    @JavascriptInterface
    fun sendMessage(requestId: String, userText: String, level: String) {
        if (requestId.length > 80 || userText.isBlank() || userText.length > 4000) {
            callback("onChatResult", requestId.take(80), "الرسالة فارغة أو طويلة جداً.", true)
            return
        }
        scope.launch {
            writeMutex.withLock {
                try {
                    ensureLlamaReady()
                    dao.insertConversationMessage(ConversationMessageEntity(role = "user", content = userText))
                    val recent = withContext(Dispatchers.IO) {
                        dao.getRecentConversationMessages(20).reversed()
                    }
                    val history = recent.dropLast(1).joinToString("\n") { row ->
                        (if (row.role == "assistant") "Emma" else "Student") + ": " + row.content
                    }
                    val prompt = """<|im_start|>system
You are Emma, a precise and supportive English tutor. Student CEFR level: ${level.take(2)}.
Maintain the conversation context. Answer primarily in clear English and explain corrections in concise Arabic.
If the student's English contains an error, include a line beginning exactly with "Correction: " followed by the corrected sentence, then explain the reason in Arabic.
Do not invent facts. Keep the answer focused and useful.
<|im_end|>
<|im_start|>user
Conversation history:
$history

New student message:
$userText
<|im_end|>
<|im_start|>assistant
"""
                    val generated = engines.generate(prompt, 320).getOrThrow().trim()
                    check(generated.isNotBlank()) { "أعاد نموذج Qwen إجابة فارغة." }
                    dao.insertConversationMessage(ConversationMessageEntity(role = "assistant", content = generated))
                    val correction = Regex("(?im)^Correction:\\s*(.+)$").find(generated)?.groupValues?.get(1)?.trim()
                    if (correction != null) {
                        val explanation = generated.substringAfter(correction, "").trim().take(1200)
                        dao.insertMistake(MistakeEntity(
                            originalText = userText.take(1200),
                            correction = correction.take(1200),
                            explanationArabic = explanation.ifBlank { "راجع الجملة المصححة ولاحظ ترتيب الكلمات والقواعد." }
                        ))
                    }
                    val progress = dao.observeProgress().first() ?: LearningProgressEntity()
                    dao.saveProgress(progress.copy(
                        cefrLevel = level.take(2),
                        totalMessages = progress.totalMessages + 1,
                        totalMistakes = if (correction != null) progress.totalMistakes + 1 else progress.totalMistakes,
                        updatedAt = System.currentTimeMillis()
                    ))
                    callback("onChatResult", requestId, generated)
                } catch (e: Exception) {
                    callback("onChatResult", requestId, e.message ?: "تعذر تشغيل المحرك المحلي.", true)
                }
            }
        }
    }

    @JavascriptInterface
    fun requestTranscription(requestId: String) {
        if (requestId.length > 80) return
        Handler(Looper.getMainLooper()).post { requestMicPermission(requestId) }
    }

    fun transcribe(requestId: String) {
        scope.launch {
            try {
                ensureWhisperReady()
                val pcm = recorder.record(6)
                val text = engines.transcribe(pcm).getOrThrow()
                callback("onTranscriptionResult", requestId, text)
            } catch (e: Exception) {
                callback("onTranscriptionResult", requestId, e.message ?: "تعذر التعرف على الصوت.", true)
            }
        }
    }

    @JavascriptInterface
    fun speak(text: String) {
        if (text.isBlank() || text.length > 5000) return
        scope.launch {
            speechMutex.withLock {
                try {
                    ensureKokoroReady()
                    callback("onStatus", "tts", "Emma تتحدث الآن…")
                    val played = speaker.speak(
                        text = text.take(5000),
                        speakerId = 0,
                        onAudioLevel = { level ->
                            callback("onAudioLevel", "tts", level.coerceIn(0f, 1f).toString())
                        },
                        onViseme = { shape ->
                            callback("onViseme", "tts", shape)
                        },
                        onAlignmentProgress = { percent ->
                            callback("onStatus", "alignment", "تنزيل نموذج محاذاة الفونيمات: $percent%")
                        },
                        onAlignmentStatus = { mode ->
                            val message = if (mode == "aligned") {
                                "تم استخراج توقيتات الفونيمات من الصوت الفعلي."
                            } else {
                                "تعذرت المحاذاة الصوتية؛ تُستخدم حركة فم تقديرية لهذه الجملة."
                            }
                            callback("onStatus", "alignment", message)
                        }
                    )
                    check(played) { "تعذر توليد أو تشغيل صوت Emma." }
                    callback("onAudioLevel", "tts", "0")
                    callback("onViseme", "tts", "rest")
                    callback("onStatus", "tts", "انتهى صوت Emma.")
                } catch (e: Exception) {
                    callback("onAudioLevel", "tts", "0")
                    callback("onViseme", "tts", "rest")
                    callback("onStatus", "tts", e.message ?: "تعذر تشغيل صوت Emma.", true)
                }
            }
        }
    }

    @JavascriptInterface
    fun stopSpeaking() {
        speaker.stopPlayback()
        callback("onAudioLevel", "tts", "0")
        callback("onViseme", "tts", "rest")
        callback("onStatus", "tts", "تم إيقاف صوت Emma.")
    }


    @JavascriptInterface
    fun loadConversation(): String = runCatching {
        val rows = runBlocking(Dispatchers.IO) { dao.getRecentConversationMessages(200).reversed() }
        JSONArray().apply { rows.forEach { put(JSONObject().put("role", it.role).put("content", it.content).put("createdAt", it.createdAt)) } }.toString()
    }.getOrElse { "[]" }

    @JavascriptInterface
    fun loadMistakes(): String = runCatching {
        val rows = runBlocking(Dispatchers.IO) { dao.observeMistakes().first() }
        JSONArray().apply { rows.forEach { put(JSONObject().put("original", it.originalText).put("correction", it.correction).put("explanation", it.explanationArabic).put("createdAt", it.createdAt)) } }.toString()
    }.getOrElse { "[]" }

    @JavascriptInterface
    fun loadProgress(): String = runCatching {
        val stats = runBlocking(Dispatchers.IO) {
            val row = dao.observeProgress().first() ?: LearningProgressEntity()
            Triple(row, dao.vocabularyCount(), dao.mistakeCount())
        }
        JSONObject().put("level", stats.first.cefrLevel).put("messages", stats.first.totalMessages)
            .put("vocabulary", stats.second).put("mistakes", stats.third)
            .put("updatedAt", stats.first.updatedAt).toString()
    }.getOrElse { "{}" }

    @JavascriptInterface
    fun loadVocabulary(): String = runCatching {
        val words = runBlocking(Dispatchers.IO) { dao.observeVocabulary().first() }
        JSONArray().apply {
            words.forEach { word ->
                put(JSONObject().apply {
                    put("id", word.id); put("en", word.word); put("ar", word.meaningArabic)
                    put("example", word.example); put("level", word.level); put("reps", word.repetitions)
                    put("interval", word.intervalDays); put("ease", word.easeFactor); put("due", word.nextReviewAt)
                })
            }
        }.toString()
    }.getOrElse { "[]" }

    @JavascriptInterface
    fun saveVocabulary(payload: String): Boolean {
        if (payload.length > 1_000_000) return false
        val parsed = runCatching { JSONArray(payload) }.getOrNull() ?: return false
        if (parsed.length() > 5000) return false
        val entries = (0 until parsed.length()).mapNotNull { index ->
            val item = parsed.optJSONObject(index) ?: return@mapNotNull null
            val word = item.optString("en").trim().take(120)
            val meaning = item.optString("ar").trim().take(300)
            if (word.isBlank() || meaning.isBlank()) return@mapNotNull null
            VocabularyEntity(
                word = word, meaningArabic = meaning, example = item.optString("example", "").take(600),
                level = item.optString("level", "A2").take(2),
                repetitions = item.optInt("reps", 0).coerceIn(0, 10000),
                intervalDays = item.optInt("interval", 0).coerceIn(0, 36500),
                easeFactor = item.optDouble("ease", 2.5).coerceIn(1.3, 3.0),
                nextReviewAt = item.optLong("due", System.currentTimeMillis()).coerceAtLeast(0L)
            )
        }
        if (entries.size != parsed.length()) return false
        scope.launch {
            writeMutex.withLock {
                val current = dao.getAllVocabulary()
                val uniqueEntries = entries.distinctBy { it.word.lowercase() }
                val incomingWords = uniqueEntries.map { it.word.lowercase() }.toSet()
                current.filter { it.word.lowercase() !in incomingWords }.forEach { dao.deleteVocabulary(it.id) }
                val byWord = current.associateBy { it.word.lowercase() }
                uniqueEntries.forEach { item ->
                    val existing = byWord[item.word.lowercase()]
                    if (existing == null) dao.insertVocabulary(item)
                    else dao.updateVocabularyDetails(
                        existing.id, item.meaningArabic, item.example, item.level,
                        item.repetitions, item.intervalDays, item.easeFactor, item.nextReviewAt
                    )
                }
                val progress = dao.observeProgress().first() ?: LearningProgressEntity()
                dao.saveProgress(progress.copy(totalVocabulary = dao.vocabularyCount(), updatedAt = System.currentTimeMillis()))
            }
        }
        return true
    }

    fun close() {
        webView = null
        scope.cancel()
    }
}

@Composable
fun PwaExperienceScreen() {
    val context = LocalContext.current
    val database = remember(context) { LearningDatabaseProvider.get(context) }
    val dao = remember(database) { database.learningDao() }
    val engines = remember { OfflineNativeEngines() }
    val recorder = remember { OfflineAudioRecorder() }
    val speaker = remember(context) { SherpaKokoroSpeaker(context) }
    var pendingTranscription by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val id = pendingTranscription
        if (id != null) {
            if (granted) {
                // The bridge is installed before the user can request microphone access.
                (webViewRef?.tag as? NativeLearningBridge)?.transcribe(id)
            } else {
                webViewRef?.evaluateJavascript(
                    "window.EmmaNativeCallbacks?.onTranscriptionResult(${JSONObject.quote(id)},\"تم رفض إذن الميكروفون\",true)", null
                )
            }
            pendingTranscription = null
        }
    }
    val bridge = remember(dao, engines, recorder, speaker) {
        NativeLearningBridge(context.applicationContext, dao, engines, recorder, speaker) { id ->
            pendingTranscription = id
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                // Permission already granted: start immediately through the next composition callback.
                webViewRef?.post { (webViewRef?.tag as? NativeLearningBridge)?.transcribe(id) }
                pendingTranscription = null
            } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context)).build()
    }
    val webView = remember(context, assetLoader, bridge) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mediaPlaybackRequiresUserGesture = true
            tag = bridge
            bridge.attach(this)
            addJavascriptInterface(bridge, "NativeLearningBridge")
            addJavascriptInterface(bridge, "NativeVocabularyBridge")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClientCompat() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    assetLoader.shouldInterceptRequest(request.url)
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.url.scheme != "https" || request.url.host != "appassets.androidplatform.net"
                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    view.evaluateJavascript("window.refreshModelStatus?.()", null)
                }
            }
            loadUrl("https://appassets.androidplatform.net/assets/english_omega_pwa/index.html")
        }
    }
    webViewRef = webView
    LaunchedEffect(Unit) {
        // Do not load all large models at launch. Each engine is loaded lazily
        // on first use so lower-memory Android devices are not exhausted.
        if (dao.observeProgress().first() == null) dao.saveProgress(LearningProgressEntity())
        webView.post {
            webView.evaluateJavascript(
                "window.dispatchEvent(new CustomEvent('native-engines-ready',{detail:{lazy:true}}))",
                null
            )
        }
    }
    BackHandler(enabled = webView.canGoBack()) { webView.goBack() }
    DisposableEffect(webView, bridge, engines, speaker) {
        onDispose {
            webView.stopLoading()
            webView.removeJavascriptInterface("NativeLearningBridge")
            webView.destroy()
            bridge.close()
            speaker.release()
            engines.releaseAll()
        }
    }
    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize(), update = {})
}
