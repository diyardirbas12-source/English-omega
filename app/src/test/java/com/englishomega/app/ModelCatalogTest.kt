package com.englishomega.app.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {
    @Test
    fun recommendedModelsUsePinnedHttpsSources() {
        listOf(ModelCatalog.llama, ModelCatalog.whisper, ModelCatalog.kokoro).forEach {
            assertTrue(it.url.startsWith("https://"))
            assertTrue(it.fileName.isNotBlank())
            assertTrue(it.maxBytes > 0L)
        }
    }

    @Test
    fun llamaAndWhisperHaveSha256Checksums() {
        listOf(ModelCatalog.llama, ModelCatalog.whisper).forEach {
            assertEquals(64, it.sha256?.length)
            assertTrue(it.sha256!!.matches(Regex("[0-9a-f]{64}")))
        }
    }

    @Test
    fun catalogMapsToExpectedEngineTypes() {
        assertEquals(OfflineModelKind.LLAMA_GGUF, ModelCatalog.llama.kind)
        assertEquals(OfflineModelKind.WHISPER, ModelCatalog.whisper.kind)
        assertEquals(OfflineModelKind.KOKORO_ZIP, ModelCatalog.kokoro.kind)
    }
}
