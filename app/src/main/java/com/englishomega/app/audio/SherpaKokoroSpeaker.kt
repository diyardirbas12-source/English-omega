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

    fun isModelInstalled(): Boolean =
        File(modelDir, "model.onnx").isFile &&
        File(modelDir, "voices.bin").isFile &&
        File(modelDir, "tokens.txt").isFile &&
        File(modelDir, "lexicon-en-us.txt").isFile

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
        onAudioLevel: ((Float) -> Unit)? = null
    ): Boolean =
        withContext(Dispatchers.IO) {
            require(text.isNotBlank()) { "Text must not be blank" }
            require(speed in 0.6f..1.5f) { "Speed must be between 0.6 and 1.5" }
            val engine = synchronized(this@SherpaKokoroSpeaker) { tts } ?: return@withContext false
            val audio = engine.generateWithConfig(
                text,
                GenerationConfig(sid = speakerId, speed = speed)
            )
            if (audio.samples.isEmpty() || audio.sampleRate <= 0) return@withContext false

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
                .setBufferSizeInBytes(maxOf(minBytes, 64 * 1024))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                track.play()
                var offset = 0
                while (offset < audio.samples.size) {
                    val requested = minOf(2048, audio.samples.size - offset)
                    val written = track.write(
                        audio.samples, offset, requested, AudioTrack.WRITE_BLOCKING
                    )
                    check(written > 0) { "AudioTrack failed while writing Kokoro audio: $written" }
                    var energy = 0.0
                    for (index in offset until offset + written) {
                        val sample = audio.samples[index].toDouble()
                        energy += sample * sample
                    }
                    val rms = sqrt(energy / written).toFloat()
                    onAudioLevel?.invoke((rms * 3.5f).coerceIn(0f, 1f))
                    offset += written
                }
                while (track.playbackHeadPosition < audio.samples.size) {
                    kotlinx.coroutines.delay(20)
                }
                true
            } finally {
                onAudioLevel?.invoke(0f)
                track.stop()
                track.release()
            }
        }

    @Synchronized
    fun release() {
        tts?.release()
        tts = null
    }
}
