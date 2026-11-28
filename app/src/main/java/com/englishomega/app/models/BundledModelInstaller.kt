package com.englishomega.app.models

import android.content.Context
import java.io.File

/**
 * Installs model payloads bundled in APK assets into app-private storage.
 * A version marker prevents copying hundreds of megabytes on every launch.
 */
object BundledModelInstaller {
    private const val INSTALL_MARKER = ".bundled-models-v1-installed"

    fun install(context: Context): Result<Unit> = runCatching {
        val assets = context.assets
        val files = context.filesDir
        val root = File(files, "models")
        val llama = File(root, "llama/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf")
        val whisper = File(root, "whisper/ggml-tiny.en.bin")
        val kokoro = File(files, "tts/kokoro-en-v0_19")
        val marker = File(files, INSTALL_MARKER)

        if (marker.isFile && llama.isFile && llama.length() > 0L &&
            whisper.isFile && whisper.length() > 0L &&
            File(kokoro, "model.onnx").isFile &&
            File(kokoro, "tokens.txt").isFile &&
            File(kokoro, "voices.bin").isFile &&
            File(kokoro, "lexicon-en-us.txt").isFile &&
            File(kokoro, "espeak-ng-data").isDirectory &&
            File(kokoro, "espeak-ng-data").list()?.isNotEmpty() == true
        ) return@runCatching

        marker.delete()
        root.mkdirs()
        copyTree(assets, "bundled_models/llama", File(root, "llama"))
        copyTree(assets, "bundled_models/whisper", File(root, "whisper"))
        copyTree(assets, "bundled_models/tts", File(files, "tts"))

        check(llama.isFile && llama.length() > 0L) { "Bundled Qwen model is missing." }
        check(whisper.isFile && whisper.length() > 0L) { "Bundled Whisper model is missing." }
        check(File(kokoro, "model.onnx").isFile &&
            File(kokoro, "tokens.txt").isFile &&
            File(kokoro, "voices.bin").isFile &&
            File(kokoro, "lexicon-en-us.txt").isFile &&
            File(kokoro, "espeak-ng-data").isDirectory &&
            File(kokoro, "espeak-ng-data").list()?.isNotEmpty() == true
        ) { "Bundled Kokoro model files are incomplete." }

        val tempMarker = File(files, "$INSTALL_MARKER.tmp")
        tempMarker.writeText("version=1")
        check(tempMarker.renameTo(marker)) { "Could not finalize bundled model installation." }
    }

    private fun copyTree(
        assets: android.content.res.AssetManager,
        assetPath: String,
        destination: File
    ) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            val temp = File(destination.parentFile, destination.name + ".part")
            assets.open(assetPath).use { input ->
                temp.outputStream().buffered().use { output ->
                    input.copyTo(output, 256 * 1024)
                }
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
                copyTree(assets, "$assetPath/$child", File(destination, child))
            }
        }
    }
}
