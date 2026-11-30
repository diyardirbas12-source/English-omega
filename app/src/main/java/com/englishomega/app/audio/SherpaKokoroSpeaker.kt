package com.englishomega.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt

/**
 * Fully offline English TTS using sherpa-onnx + Kokoro.
 *
 * Model files are downloaded on demand by OfflineModelInstaller into app-private storage:
 * filesDir/tts/kokoro-en-v0_19/{model.onnx,voices.bin,tokens.txt,lexicon-en-us.txt}
 */
/** A phone interval returned by a forced aligner, in audio-relative seconds. */
data class AlignedPhone(
    val phone: String,
    val startSeconds: Float,
    val endSeconds: Float
) {
    init {
        require(phone.isNotBlank())
        require(startSeconds >= 0f && endSeconds >= startSeconds)
    }
}

/** Maps English ARPABET phones to the facial viseme groups supported by Emma's rig. */
object EnglishPhoneVisemeMapper {
    /** MFA English models emit IPA phone labels, not ARPABET. */
    fun map(phone: String): String {
        // English MFA dictionaries use ARPABET labels (AA, AE, DH, ...).
        // Keep IPA aliases too, so the mapper tolerates either model phone table.
        val p = phone.trim().lowercase()
            .replace(Regex("[0-9ːˑ]"), "")
            .replace(Regex("_[bies]$"), "")
        if (p.isEmpty() || p in setOf("sil", "sp", "spn", "<eps>", "silence")) return "rest"
        return when (p) {
            // Bilabial closures are the clearest visible closed-lip phones.
            "m", "b", "p", "ɱ" -> "closed"
            // Labiodental and dental fricatives require the lower lip/teeth or tongue/teeth cue.
            "f", "v", "θ", "ð", "th", "dh" -> "teeth"
            // Rounded vowels and labiovelar approximants.
            "ao", "ow", "oy", "uh", "uw", "w", "u", "ʊ", "o", "ɔ", "ɒ", "ʊə" -> "round"
            // Open/back vowels and diphthongs beginning with an open vowel.
            "aa", "ae", "ah", "ao", "aw", "ay", "ɑ", "ʌ", "ə", "ɐ", "a", "æ" -> "open"
            // Front vowels, affricates and sibilants use a spread/narrow visible mouth.
            "eh", "er", "ey", "ih", "iy", "ch", "jh", "sh", "zh", "s", "z",
            "ʃ", "ʒ", "tʃ", "dʒ", "i", "ɪ", "e", "ɛ", "j" -> "wide"
            // Nasals/alveolars are not all closed-lip: only bilabials are.
            "ng", "n", "ŋ", "l", "r", "ɹ" -> "neutral"
            else -> when {
                p.startsWith("w") || p.startsWith("u") || p.startsWith("ʊ") ||
                    p.startsWith("o") || p.startsWith("ɔ") -> "round"
                p.startsWith("a") || p.startsWith("ɑ") || p.startsWith("ʌ") ||
                    p.startsWith("ə") || p.startsWith("æ") -> "open"
                p.startsWith("i") || p.startsWith("ɪ") || p.startsWith("e") ||
                    p.startsWith("ɛ") || p.startsWith("j") || p.startsWith("s") ||
                    p.startsWith("z") || p.startsWith("ʃ") || p.startsWith("ʒ") -> "wide"
                else -> "neutral"
            }
        }
    }
}

class SherpaKokoroSpeaker(context: Context) {
    private val modelDir = File(context.filesDir, "tts/kokoro-en-v0_19")
    @Volatile private var tts: OfflineTts? = null
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var stopRequested: Boolean = false
    private val forcedAligner = OfflineForcedAligner(context.applicationContext)

    fun isModelInstalled(): Boolean =
        listOf("model.onnx", "voices.bin", "tokens.txt", "lexicon-en-us.txt")
            .all { name -> File(modelDir, name).let { it.isFile && it.length() > 0L } } &&
        File(modelDir, "espeak-ng-data").isDirectory

    fun isInitialized(): Boolean = tts != null

    fun isForcedAlignerInstalled(): Boolean = forcedAligner.isInstalled()

    @Synchronized
    fun initialize(): Boolean {
        if (tts != null) return true
        if (!isModelInstalled()) return false
        val config = getOfflineTtsConfig(
            modelDir = modelDir.absolutePath,
            modelName = "model.onnx",
            acousticModelName = "",
            vocoder = "",
            voices = "voices.bin",
            lexicon = "lexicon-en-us.txt",
            dataDir = File(modelDir, "espeak-ng-data").absolutePath,
            dictDir = "",
            ruleFsts = "",
            ruleFars = "",
            numThreads = 2
        )
        tts = OfflineTts(config = config)
        return true
    }

    suspend fun speak(
        text: String,
        speakerId: Int = 0,
        speed: Float = 1.0f,
        onAudioLevel: ((Float) -> Unit)? = null,
        onViseme: ((String) -> Unit)? = null,
        alignedPhones: List<AlignedPhone> = emptyList()
    ): Boolean =
        withContext(Dispatchers.IO) {
            require(text.isNotBlank()) { "Text must not be blank" }
            require(speed in 0.6f..1.5f) { "Speed must be between 0.6 and 1.5" }
            val engine = synchronized(this@SherpaKokoroSpeaker) { tts } ?: return@withContext false
            stopRequested = false
            val audio = engine.generateWithConfig(
                text,
                GenerationConfig(sid = speakerId, speed = speed)
            )
            if (audio.samples.isEmpty() || audio.sampleRate <= 0) return@withContext false

            // Run local MFA forced alignment on the exact Kokoro waveform and transcript.
            // If installation/alignment fails, preserve speech playback and expose only
            // the clearly-labeled grapheme fallback rather than pretending it is aligned.
            val measuredPhones = if (alignedPhones.isNotEmpty()) alignedPhones else try {
                forcedAligner.installIfNeeded()
                forcedAligner.align(audio.samples, audio.sampleRate, text)
            } catch (_: Exception) {
                emptyList()
            }
            val visemeTimeline = if (measuredPhones.isEmpty()) buildVisemeTimeline(text) else emptyList()
            val sortedPhones = measuredPhones.sortedBy { it.startSeconds }
            val minBytes = AudioTrack.getMinBufferSize(
                audio.sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT
            )
            if (minBytes <= 0) return@withContext false

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(audio.sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBytes * 2, 8 * 1024))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                activeTrack = track
                track.play()
                var offset = 0
                var lastMeterFrame = 0
                while (offset < audio.samples.size && !stopRequested) {
                    // 20 ms write slices keep viseme scheduling responsive.
                    val requested = minOf(480, audio.samples.size - offset)
                    val written = track.write(
                        audio.samples, offset, requested, AudioTrack.WRITE_BLOCKING
                    )
                    if (stopRequested && written < 0) break
                    check(written > 0) { "AudioTrack failed while writing Kokoro audio: $written" }
                    // Drive both the viseme and the meter from samples that have actually
                    // reached the playback head, not from audio merely queued to AudioTrack.
                    val played = track.playbackHeadPosition.coerceAtLeast(0)
                        .coerceAtMost(audio.samples.size)
                    if (played > lastMeterFrame) {
                        var energy = 0.0
                        for (index in lastMeterFrame until played) {
                            val sample = audio.samples[index].toDouble()
                            energy += sample * sample
                        }
                        val rms = sqrt(energy / (played - lastMeterFrame)).toFloat()
                        onAudioLevel?.invoke((rms * 3.5f).coerceIn(0f, 1f))
                        lastMeterFrame = played
                    }
                    val playbackSeconds = played.toFloat() / audio.sampleRate
                    val aligned = sortedPhones.lastOrNull {
                        playbackSeconds >= it.startSeconds && playbackSeconds < it.endSeconds
                    }
                    val shape = if (sortedPhones.isNotEmpty()) {
                        aligned?.let { EnglishPhoneVisemeMapper.map(it.phone) } ?: "rest"
                    } else {
                        val progress = (played.toFloat() / audio.samples.size).coerceIn(0f, 0.999f)
                        visemeAtProgress(visemeTimeline, progress)
                    }
                    onViseme?.invoke(shape)
                    offset += written
                }
                while (!stopRequested && track.playbackHeadPosition < audio.samples.size) {
                    kotlinx.coroutines.delay(20)
                }
                true
            } finally {
                onAudioLevel?.invoke(0f)
                if (activeTrack === track) activeTrack = null
                runCatching { track.stop() }
                track.release()
            }
        }

    /**
     * Duration-weighted grapheme timeline. Sherpa/Kokoro currently exposes generated
     * audio but no phoneme timestamps, so this is a better heuristic, not forced alignment.
     */
    private data class VisemeSegment(val endProgress: Float, val shape: String)

    private fun buildVisemeTimeline(text: String): List<VisemeSegment> {
        val raw = mutableListOf<Pair<String, Float>>()
        var i = 0
        while (i < text.length) {
            val current = text[i].lowercaseChar()
            val next = text.getOrNull(i + 1)?.lowercaseChar()
            val pair = if (next != null) "$current$next" else ""
            val shape: String
            val weight: Float
            when {
                pair == "th" -> { shape = "teeth"; weight = 1.05f; i += 2 }
                pair in setOf("sh", "ch", "wh") -> { shape = "round"; weight = 1.15f; i += 2 }
                pair == "ng" -> { shape = "neutral"; weight = .9f; i += 2 }
                pair in setOf("oo", "ou", "ow", "oa") -> { shape = "round"; weight = 1.35f; i += 2 }
                pair in setOf("ee", "ea", "ie", "ai", "ay") -> { shape = "wide"; weight = 1.25f; i += 2 }
                current.isWhitespace() -> { shape = "rest"; weight = .32f; i++ }
                current in charArrayOf(',', '.', '!', '?', ';', ':') -> { shape = "rest"; weight = 1.55f; i++ }
                current in charArrayOf('a', 'e', 'i', 'o', 'u', 'y') -> {
                    shape = when (current) { 'a' -> "open"; 'o', 'u' -> "round"; else -> "wide" }
                    weight = 1.25f
                    i++
                }
                current in charArrayOf('m', 'b', 'p') -> { shape = "closed"; weight = .95f; i++ }
                current in charArrayOf('f', 'v') -> { shape = "teeth"; weight = .95f; i++ }
                else -> { shape = "neutral"; weight = .82f; i++ }
            }
            raw.add(shape to weight)
        }
        val total = raw.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(.001f)
        var elapsed = 0f
        return raw.map { (shape, weight) ->
            elapsed += weight / total
            VisemeSegment(elapsed.coerceAtMost(1f), shape)
        }
    }

    private fun visemeAtProgress(timeline: List<VisemeSegment>, progress: Float): String {
        if (timeline.isEmpty()) return "rest"
        val p = progress.coerceIn(0f, 1f)
        return timeline.firstOrNull { p <= it.endProgress }?.shape ?: "rest"
    }

    /** Stops the currently playing utterance without waiting for its full duration. */
    fun stopPlayback() {
        stopRequested = true
        activeTrack?.let { track ->
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
        }
    }

    @Synchronized
    fun release() {
        stopPlayback()
        tts?.release()
        tts = null
    }
}
