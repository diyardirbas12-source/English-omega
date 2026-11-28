package com.englishomega.app.models

import android.content.Context
import java.io.File

/**
 * Copies model payloads bundled in APK assets into app-private storage.
 * Copying is atomic per file; existing files with matching sizes are reused.
 */
object BundledModelInstaller {
    fun install(context: Context): Result<Unit> = runCatching {
        val assets = context.assets
        val root = File(context.filesDir, "models").apply { mkdirs() }
        copyTree(assets, "bundled_models/llama", File(root, "llama"))
        copyTree(assets, "bundled_models/whisper", File(root, "whisper"))
        copyTree(assets, "bundled_models/tts", File(context.filesDir, "tts"))
        val llama = File(root, "llama/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf")
        val whisper = File(root, "whisper/ggml-tiny.en.bin")
        val kokoro = File(context.filesDir, "tts/kokoro-en-v0_19")
        check(llama.isFile && llama.length() > 0L) { "Bundled Qwen model is missing." }
        check(whisper.isFile && whisper.length() > 0L) { "Bundled Whisper model is missing." }
        check(File(kokoro, "model.onnx").isFile &&
            File(kokoro, "tokens.txt").isFile &&
            File(kokoro, "voices.bin").isFile &&
            File(kokoro, "lexicon-en-us.txt").isFile &&
            File(kokoro, "espeak-ng-data").isDirectory) {
            "Bundled Kokoro model files are incomplete."
        }
    }

    private fun copyTree(context: android.content.res.AssetManager, assetPath: String, destination: File) {
        val children = context.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            val temp = File(destination.parentFile, destination.name + ".part")
            context.open(assetPath).use { input ->
                temp.outputStream().buffered().use { output -> input.copyTo(output, 256 * 1024) }
            }
            check(temp.length() > 0L) { "Bundled asset is empty: $assetPath" }
            if (destination.exists() && destination.length() == temp.length()) {
                temp.delete()
            } else {
                check(temp.renameTo(destination)) { "Could not install bundled asset: $assetPath" }
            }
        } else {
            destination.mkdirs()
            children.forEach { child ->
                copyTree(context, "$assetPath/$child", File(destination, child))
            }
        }
    }
}
