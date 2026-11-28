package com.englishomega.app.nativeai

/**
 * JNI boundary for the optional native engines.
 * Native libraries must be packaged for the device ABI before these calls are enabled.
 */
object NativeEngines {
    init { System.loadLibrary("englishomega_native") }

    external fun engineInfo(): String

    external fun llamaLoadModel(modelPath: String, contextSize: Int): Long
    external fun llamaGenerate(handle: Long, prompt: String, maxTokens: Int): String
    external fun llamaRelease(handle: Long)

    external fun whisperLoadModel(modelPath: String): Long
    external fun whisperTranscribe(handle: Long, pcm16Mono: ShortArray, sampleRate: Int): String
    external fun whisperRelease(handle: Long)
}
