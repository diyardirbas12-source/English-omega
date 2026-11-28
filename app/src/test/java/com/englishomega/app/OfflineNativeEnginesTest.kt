package com.englishomega.app

import com.englishomega.app.nativeai.OfflineNativeEngines
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OfflineNativeEnginesTest {
    @Test
    fun missingLlamaModelFailsWithoutLoadingNativeLibrary() = runBlocking {
        val engines = OfflineNativeEngines()
        val result = engines.loadLlama(File("missing-test-model.gguf"))
        assertTrue(result.isFailure)
        assertFalse(engines.isLlamaLoaded)
    }

    @Test
    fun missingWhisperModelFailsWithoutLoadingNativeLibrary() = runBlocking {
        val engines = OfflineNativeEngines()
        val result = engines.loadWhisper(File("missing-test-whisper.bin"))
        assertTrue(result.isFailure)
        assertFalse(engines.isWhisperLoaded)
    }

    @Test
    fun inferenceWithoutLoadedModelReturnsFailure() = runBlocking {
        val engines = OfflineNativeEngines()
        assertTrue(engines.generate("Hello").isFailure)
        assertTrue(engines.transcribe(shortArrayOf(1, 2, 3)).isFailure)
    }
}