package com.englishomega.app.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
}
