package com.englishomega.app.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** Captures mono 16 kHz PCM16 audio for the local whisper.cpp engine. */
class OfflineAudioRecorder {
    suspend fun record(seconds: Int = 6): ShortArray = withContext(Dispatchers.IO) {
        require(seconds in 1..30) { "Recording duration must be between 1 and 30 seconds." }
        val sampleRate = 16_000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "AudioRecord is unavailable on this device." }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, sampleRate * 2 / 2)
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Could not initialize the microphone."
        }
        val result = ShortArray(sampleRate * seconds)
        try {
            recorder.startRecording()
            var offset = 0
            while (offset < result.size) {
                currentCoroutineContext().ensureActive()
                val count = recorder.read(result, offset, result.size - offset, AudioRecord.READ_BLOCKING)
                check(count > 0) { "Microphone read failed: $count" }
                offset += count
            }
            result
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    /**
     * Records one utterance and stops after sustained silence.
     * Returns an empty array when no speech is detected before the start timeout.
     * Uses non-blocking reads so cancellation (for example, tapping Stop) is responsive.
     */
    suspend fun recordUntilSilence(
        silenceMillis: Long = 900L,
        startTimeoutMillis: Long = 8_000L,
        maxDurationMillis: Long = 15_000L,
        rmsThreshold: Double = 520.0
    ): ShortArray = withContext(Dispatchers.IO) {
        require(silenceMillis in 300L..3_000L)
        require(startTimeoutMillis in 1_000L..30_000L)
        require(maxDurationMillis in 2_000L..30_000L)
        require(rmsThreshold > 0.0)

        val sampleRate = 16_000
        val chunkSize = 1_600 // 100 ms at 16 kHz
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "AudioRecord is unavailable on this device." }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, chunkSize * 2)
        )
        check(recorder.state == AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            "Could not initialize the microphone."
        }

        var captured = ShortArray(chunkSize * 8)
        var capturedSize = 0
        var speechStartedAt = 0L
        var lastVoiceAt = 0L
        val startedAt = SystemClock.elapsedRealtime()
        val chunk = ShortArray(chunkSize)

        try {
            recorder.startRecording()
            while (true) {
                currentCoroutineContext().ensureActive()
                val now = SystemClock.elapsedRealtime()
                if (speechStartedAt == 0L && now - startedAt >= startTimeoutMillis) {
                    return@withContext ShortArray(0)
                }
                if (speechStartedAt != 0L && now - speechStartedAt >= maxDurationMillis) break

                val count = recorder.read(chunk, 0, chunk.size, AudioRecord.READ_NON_BLOCKING)
                if (count < 0) error("Microphone read failed: $count")
                if (count == 0) {
                    delay(10)
                    continue
                }

                var energy = 0.0
                for (i in 0 until count) {
                    val sample = chunk[i].toDouble()
                    energy += sample * sample
                }
                val rms = sqrt(energy / count)
                val voiced = rms >= rmsThreshold
                if (voiced) {
                    if (speechStartedAt == 0L) speechStartedAt = now
                    lastVoiceAt = now
                }

                if (speechStartedAt != 0L) {
                    if (capturedSize + count > captured.size) {
                        captured = captured.copyOf(maxOf(captured.size * 2, capturedSize + count))
                    }
                    chunk.copyInto(captured, capturedSize, 0, count)
                    capturedSize += count
                    if (!voiced && lastVoiceAt > 0L && now - lastVoiceAt >= silenceMillis) break
                }
            }
            if (capturedSize < sampleRate / 2) ShortArray(0) else captured.copyOf(capturedSize)
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }
}
