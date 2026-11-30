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
 * Model files are bundled in APK assets and copied into app-private storage
 * on first launch by BundledModelInstaller:
 * filesDir/tts/kokoro-en-v0_19/{model.onnx,voices.bin,tokens.txt,lexicon-en-us.txt}
 */
class SherpaKokoroSpeaker(context: Context) {
    private val modelDir = File(context.filesDir, "tts/kokoro-en-v0_19")
    private var tts: OfflineTts? = null
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var stopRequested: Boolean = false

    fun isModelInstalled(): Boolean =
        File(modelDir, "model.onnx").isFile &&
        File(modelDir, "voices.bin").isFile &&
        File(modelDir, "tokens.txt").isFile &&
        File(modelDir, "lexicon-en-us.txt").isFile

    fun isInitialized(): Boolean = synchronized(this) { tts != null }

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
        onViseme: ((String) -> Unit)? = null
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

            val visemeTimeline = buildVisemeTimeline(text)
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
                while (offset < audio.samples.size && !stopRequested) {
                    val requested = minOf(2048, audio.samples.size - offset)
                    val written = track.write(
                        audio.samples, offset, requested, AudioTrack.WRITE_BLOCKING
                    )
                    if (stopRequested && written < 0) break
                    check(written > 0) { "AudioTrack failed while writing Kokoro audio: $written" }
                    var energy = 0.0
                    for (index in offset until offset + written) {
                        val sample = audio.samples[index].toDouble()
                        energy += sample * sample
                    }
                    val rms = sqrt(energy / written).toFloat()
                    onAudioLevel?.invoke((rms * 3.5f).coerceIn(0f, 1f))
                    // Approximate viseme timing from text and playback position.
                    // This is duration-weighted grapheme timing, not phoneme alignment from Kokoro.
                    val played = track.playbackHeadPosition.coerceAtLeast(0)
                    val progress = (played.toFloat() / audio.samples.size).coerceIn(0f, 0.999f)
                    onViseme?.invoke(visemeAtProgress(visemeTimeline, progress))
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
