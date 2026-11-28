package com.englishomega.app.nativeai

import java.io.File

data class NativeEngineStatus(
    val llamaAvailable: Boolean,
    val whisperAvailable: Boolean,
    val ggufModel: File?,
    val whisperModel: File?,
    val detail: String
)

/** Reports runtime readiness without pretending that a model is loaded. */
object NativeEngineStatusReader {
    fun inspect(gguf: File?, whisper: File?): NativeEngineStatus {
        val libraryPresent = runCatching { System.loadLibrary("englishomega_native"); true }.getOrDefault(false)
        val validGguf = gguf?.let { it.isFile && it.extension.equals("gguf", true) } == true
        val validWhisper = whisper?.let { it.isFile && it.length() > 0L } == true
        return NativeEngineStatus(
            llamaAvailable = libraryPresent && validGguf,
            whisperAvailable = libraryPresent && validWhisper,
            ggufModel = gguf?.takeIf { validGguf },
            whisperModel = whisper?.takeIf { validWhisper },
            detail = if (!libraryPresent) "Native engine library is not packaged; model files alone do not enable inference."
                else "Native library detected. Runtime model load must still be verified."
        )
    }
}
