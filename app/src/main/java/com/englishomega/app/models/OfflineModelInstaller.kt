package com.englishomega.app.models

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

enum class OfflineModelKind { LLAMA_GGUF, WHISPER, KOKORO_ZIP }

data class OfflineModelSpec(
    val kind: OfflineModelKind,
    val url: String,
    val fileName: String,
    val sha256: String? = null,
    val maxBytes: Long
)

/** Downloads only user-selected model URLs into app-private storage; no model is bundled. */
class OfflineModelInstaller(context: Context) {
    private val root = File(context.filesDir, "models").apply { mkdirs() }

    suspend fun install(spec: OfflineModelSpec, onProgress: (Int) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            require(spec.url.startsWith("https://")) { "Model downloads must use HTTPS." }
            require(spec.fileName.matches(Regex("[A-Za-z0-9._-]{1,120}"))) { "Invalid model filename." }
            require(spec.maxBytes in 1..(20L * 1024 * 1024 * 1024)) { "Invalid model size limit." }

            val destination = when (spec.kind) {
                OfflineModelKind.LLAMA_GGUF -> File(root, "llama").apply { mkdirs() }
                OfflineModelKind.WHISPER -> File(root, "whisper").apply { mkdirs() }
                OfflineModelKind.KOKORO_ZIP -> File(root, "tts").apply { mkdirs() }
            }
            val output = if (spec.kind == OfflineModelKind.KOKORO_ZIP)
                File(destination, spec.fileName) else File(destination, spec.fileName)
            val temp = File(output.parentFile, output.name + ".part")
            val connection = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "EnglishOmega/0.4")
            }
            try {
                connection.connect()
                check(connection.responseCode in 200..299) { "Download failed: HTTP ${connection.responseCode}" }
                val declared = connection.contentLengthLong
                require(declared <= 0 || declared <= spec.maxBytes) { "Model exceeds the configured size limit." }
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                BufferedInputStream(connection.inputStream).use { input ->
                    temp.outputStream().buffered().use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= spec.maxBytes) { "Model exceeds the configured size limit." }
                            digest.update(buffer, 0, count)
                            out.write(buffer, 0, count)
                            if (declared > 0) onProgress(((total * 100) / declared).toInt().coerceIn(0, 100))
                        }
                    }
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!spec.sha256.isNullOrBlank()) {
                    require(actualHash.equals(spec.sha256, ignoreCase = true)) { "SHA-256 verification failed." }
                }
                if (spec.kind == OfflineModelKind.KOKORO_ZIP) {
                    val target = File(destination, "kokoro-en-v0_19")
                    extractZipSafely(temp, target)
                    check(File(target, "model.onnx").isFile && File(target, "tokens.txt").isFile &&
                        File(target, "voices.bin").isFile && File(target, "lexicon-en-us.txt").isFile) {
                        "Kokoro archive must contain model.onnx, tokens.txt, voices.bin and lexicon-en-us.txt."
                    }
                    temp.delete()
                    onProgress(100)
                    target
                } else {
                    when (spec.kind) {
                        OfflineModelKind.LLAMA_GGUF -> require(output.extension.equals("gguf", true)) {
                            "llama.cpp models must use the .gguf extension."
                        }
                        OfflineModelKind.WHISPER -> require(output.extension.equals("bin", true)) {
                            "whisper.cpp model files must use the .bin extension."
                        }
                        OfflineModelKind.KOKORO_ZIP -> Unit
                    }
                    check(temp.renameTo(output)) { "Could not finalize model file." }
                    onProgress(100)
                    output
                }
            } catch (error: Throwable) {
                temp.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

    private fun extractZipSafely(archive: File, target: File) {
        val staging = File(target.parentFile, target.name + ".staging").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            var expandedBytes = 0L
            var entries = 0
            ZipInputStream(archive.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entries++
                    require(entries <= 20_000) { "Kokoro archive contains too many entries." }
                    val out = File(staging, entry.name).canonicalFile
                    require(out.path.startsWith(staging.canonicalPath + File.separator) || out == staging) {
                        "Unsafe path in model archive."
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                expandedBytes += count
                                require(expandedBytes <= 3L * 1024 * 1024 * 1024) {
                                    "Expanded Kokoro archive exceeds the 3 GB safety limit."
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val modelFile = staging.walkTopDown().firstOrNull { it.isFile && it.name == "model.onnx" }
                ?: error("Kokoro archive does not contain model.onnx.")
            val modelRoot = modelFile.parentFile ?: error("Invalid Kokoro model directory.")
            val required = listOf("model.onnx", "tokens.txt", "voices.bin", "lexicon-en-us.txt")
            require(required.all { File(modelRoot, it).isFile }) {
                "Kokoro archive must include all required files in one directory."
            }
            target.deleteRecursively()
            check(modelRoot.renameTo(target)) { "Could not finalize Kokoro model directory." }
        } catch (error: Throwable) {
            staging.deleteRecursively()
            throw error
        } finally {
            staging.deleteRecursively()
        }
    }
}
