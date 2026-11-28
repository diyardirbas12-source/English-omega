package com.englishomega.app.nativeai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Owns native model handles and serializes access to each engine.
 * Native inference is deliberately run off the main thread.
 */
class OfflineNativeEngines {
    private var llamaHandle: Long = 0L
    private var whisperHandle: Long = 0L

    val isLlamaLoaded: Boolean get() = llamaHandle != 0L
    val isWhisperLoaded: Boolean get() = whisperHandle != 0L

    suspend fun loadLlama(model: File, contextSize: Int = 2048): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(model.isFile && model.extension.equals("gguf", true)) { "اختر ملف GGUF صالحاً." }
                releaseLlama()
                val handle = NativeEngines.llamaLoadModel(model.absolutePath, contextSize)
                check(handle != 0L) { "تعذر تحميل نموذج GGUF. تحقق من توافق النموذج والذاكرة." }
                llamaHandle = handle
            }
        }

    suspend fun generate(prompt: String, maxTokens: Int = 256): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(llamaHandle != 0L) { "لم يتم تحميل نموذج اللغة بعد." }
                require(prompt.isNotBlank()) { "النص المدخل فارغ." }
                val result = NativeEngines.llamaGenerate(llamaHandle, prompt, maxTokens)
                check(!result.startsWith("ERROR:")) { result.removePrefix("ERROR:").trim() }
                result
            }
        }

    suspend fun loadWhisper(model: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(model.isFile && model.length() > 0) { "اختر ملف Whisper صالحاً." }
            releaseWhisper()
            val handle = NativeEngines.whisperLoadModel(model.absolutePath)
            check(handle != 0L) { "تعذر تحميل نموذج Whisper." }
            whisperHandle = handle
        }
    }

    suspend fun transcribe(pcm16Mono16k: ShortArray): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            check(whisperHandle != 0L) { "لم يتم تحميل نموذج Whisper بعد." }
            val result = NativeEngines.whisperTranscribe(whisperHandle, pcm16Mono16k, 16000)
            check(!result.startsWith("ERROR:")) { result.removePrefix("ERROR:").trim() }
            result
        }
    }

    @Synchronized
    fun releaseLlama() {
        if (llamaHandle != 0L) {
            NativeEngines.llamaRelease(llamaHandle)
            llamaHandle = 0L
        }
    }

    @Synchronized
    fun releaseWhisper() {
        if (whisperHandle != 0L) {
            NativeEngines.whisperRelease(whisperHandle)
            whisperHandle = 0L
        }
    }

    fun releaseAll() {
        releaseLlama()
        releaseWhisper()
    }
}
