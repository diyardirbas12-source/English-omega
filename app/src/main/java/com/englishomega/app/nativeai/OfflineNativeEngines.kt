package com.englishomega.app.nativeai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Owns native model handles and protects their lifetime against concurrent
 * inference, reload and Activity teardown.
 */
class OfflineNativeEngines {
    private val nativeLock = ReentrantLock()
    @Volatile private var llamaHandle: Long = 0L
    @Volatile private var whisperHandle: Long = 0L

    // Status reads must not block the WebView while a large model is loading.
    val isLlamaLoaded: Boolean get() = llamaHandle != 0L
    val isWhisperLoaded: Boolean get() = whisperHandle != 0L

    suspend fun loadLlama(model: File, contextSize: Int = 2048): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(model.isFile && model.extension.equals("gguf", true)) { "اختر ملف GGUF صالحاً." }
                nativeLock.withLock {
                    if (llamaHandle != 0L) {
                        NativeEngines.llamaRelease(llamaHandle)
                        llamaHandle = 0L
                    }
                    val handle = NativeEngines.llamaLoadModel(model.absolutePath, contextSize)
                    check(handle != 0L) { "تعذر تحميل نموذج GGUF. تحقق من توافق النموذج والذاكرة." }
                    llamaHandle = handle
                }
            }
        }

    suspend fun generate(prompt: String, maxTokens: Int = 256): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(prompt.isNotBlank()) { "النص المدخل فارغ." }
                nativeLock.withLock {
                    check(llamaHandle != 0L) { "لم يتم تحميل نموذج اللغة بعد." }
                    val result = NativeEngines.llamaGenerate(llamaHandle, prompt, maxTokens)
                    check(!result.startsWith("ERROR:")) { result.removePrefix("ERROR:").trim() }
                    result
                }
            }
        }

    suspend fun loadWhisper(model: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(model.isFile && model.length() > 0) { "اختر ملف Whisper صالحاً." }
            nativeLock.withLock {
                if (whisperHandle != 0L) {
                    NativeEngines.whisperRelease(whisperHandle)
                    whisperHandle = 0L
                }
                val handle = NativeEngines.whisperLoadModel(model.absolutePath)
                check(handle != 0L) { "تعذر تحميل نموذج Whisper." }
                whisperHandle = handle
            }
        }
    }

    suspend fun transcribe(pcm16Mono16k: ShortArray): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(pcm16Mono16k.isNotEmpty()) { "لا توجد عينات صوتية للتفريغ." }
            nativeLock.withLock {
                check(whisperHandle != 0L) { "لم يتم تحميل نموذج Whisper بعد." }
                val result = NativeEngines.whisperTranscribe(whisperHandle, pcm16Mono16k, 16000)
                check(!result.startsWith("ERROR:")) { result.removePrefix("ERROR:").trim() }
                result
            }
        }
    }

    fun releaseLlama() = nativeLock.withLock {
        if (llamaHandle != 0L) {
            NativeEngines.llamaRelease(llamaHandle)
            llamaHandle = 0L
        }
    }

    fun releaseWhisper() = nativeLock.withLock {
        if (whisperHandle != 0L) {
            NativeEngines.whisperRelease(whisperHandle)
            whisperHandle = 0L
        }
    }

    fun releaseAll() = nativeLock.withLock {
        if (llamaHandle != 0L) {
            NativeEngines.llamaRelease(llamaHandle)
            llamaHandle = 0L
        }
        if (whisperHandle != 0L) {
            NativeEngines.whisperRelease(whisperHandle)
            whisperHandle = 0L
        }
    }
}
