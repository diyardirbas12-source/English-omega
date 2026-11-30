package com.englishomega.app.models

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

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
    private val appFilesDir = context.applicationContext.filesDir
    private val root = File(appFilesDir, "models").apply { mkdirs() }

    private fun ensureFreeSpace(requiredBytes: Long) {
        val reserveBytes = 64L * 1024 * 1024
        val availableBytes = StatFs(appFilesDir.absolutePath).availableBytes
        check(requiredBytes >= 0L && availableBytes >= requiredBytes + reserveBytes) {
            "مساحة التخزين غير كافية. اترك 64 ميغابايت إضافية على الأقل ثم أعد المحاولة."
        }
    }

    suspend fun install(spec: OfflineModelSpec, onProgress: (Int) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            require(spec.url.startsWith("https://")) { "Model downloads must use HTTPS." }
            require(spec.fileName.matches(Regex("[A-Za-z0-9._-]{1,120}"))) { "Invalid model filename." }
            require(spec.maxBytes in 1..(20L * 1024 * 1024 * 1024)) { "Invalid model size limit." }

            // The Kokoro runtime resolves its model directory under filesDir/tts.
            // Keep downloaded Kokoro assets at the same location as bundled assets.
            val destination = when (spec.kind) {
                OfflineModelKind.LLAMA_GGUF -> File(root, "llama").apply { mkdirs() }
                OfflineModelKind.WHISPER -> File(root, "whisper").apply { mkdirs() }
                OfflineModelKind.KOKORO_ZIP -> File(appFilesDir, "tts").apply { mkdirs() }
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
                check(connection.url.protocol.equals("https", ignoreCase = true)) { "Model download redirected to a non-HTTPS URL." }
                check(connection.responseCode in 200..299) { "Download failed: HTTP ${connection.responseCode}" }
                val declared = connection.contentLengthLong
                require(declared <= 0 || declared <= spec.maxBytes) { "Model exceeds the configured size limit." }
                ensureFreeSpace(declared.coerceAtLeast(0L))
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                var lastSpaceCheck = 0L
                BufferedInputStream(connection.inputStream).use { input ->
                    temp.outputStream().buffered().use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= spec.maxBytes) { "Model exceeds the configured size limit." }
                            if (total - lastSpaceCheck >= 8L * 1024 * 1024) {
                                ensureFreeSpace(8L * 1024 * 1024)
                                lastSpaceCheck = total
                            }
                            digest.update(buffer, 0, count)
                            out.write(buffer, 0, count)
                            if (declared > 0) onProgress(((total * 100) / declared).toInt().coerceIn(0, 100))
                        }
                    }
                }
                check(declared <= 0L || total == declared) { "Model download was truncated or its Content-Length did not match." }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!spec.sha256.isNullOrBlank()) {
                    require(actualHash.equals(spec.sha256, ignoreCase = true)) { "SHA-256 verification failed." }
                }
                if (spec.kind == OfflineModelKind.KOKORO_ZIP) {
                    val target = File(destination, "kokoro-en-v0_19")
                    val backup = File(destination, "kokoro-en-v0_19.previous")
                    backup.deleteRecursively()
                    if (target.exists()) check(target.renameTo(backup)) {
                        "Could not preserve the previous Kokoro model before replacement."
                    }
                    try {
                        extractTarBz2Safely(temp, target)
                        downloadKokoroLexicon(target)
                        check(listOf("model.onnx", "tokens.txt", "voices.bin", "lexicon-en-us.txt")
                            .all { name -> File(target, name).let { it.isFile && it.length() > 0L } } &&
                            File(target, "espeak-ng-data").isDirectory) {
                            "Kokoro archive is incomplete: model, tokens, voices and eSpeak data are required."
                        }
                        backup.deleteRecursively()
                    } catch (error: Throwable) {
                        target.deleteRecursively()
                        if (backup.exists()) check(backup.renameTo(target)) {
                            "Kokoro installation failed and the previous model could not be restored."
                        }
                        throw error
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
                    val backup = File(output.parentFile, output.name + ".previous")
                    if (backup.exists()) check(backup.delete()) { "Could not remove stale model backup." }
                    val hadPrevious = output.exists()
                    if (hadPrevious) check(output.renameTo(backup)) { "Could not preserve the previous model." }
                    if (!temp.renameTo(output)) {
                        if (hadPrevious) check(backup.renameTo(output)) {
                            "New model installation failed and the previous model could not be restored."
                        }
                        error("Could not finalize model file.")
                    }
                    backup.delete()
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

    private fun extractTarBz2Safely(archive: File, target: File) {
        val staging = File(target.parentFile, target.name + ".staging").apply { deleteRecursively(); mkdirs() }
        try {
            var expandedBytes = 0L
            var lastSpaceCheck = 0L
            var entries = 0
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    entries++
                    require(entries <= 30_000) { "Kokoro archive contains too many entries." }
                    require(!entry.isSymbolicLink && !entry.isLink) { "Kokoro archive contains unsupported links." }
                    val out = File(staging, entry.name).canonicalFile
                    require(out.path.startsWith(staging.canonicalPath + File.separator) || out == staging) { "Unsafe path in Kokoro archive." }
                    if (entry.isDirectory) out.mkdirs()
                    else if (entry.isFile) {
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = tar.read(buffer)
                                if (count < 0) break
                                expandedBytes += count
                                require(expandedBytes <= 2L * 1024 * 1024 * 1024) { "Expanded Kokoro archive exceeds the 2 GB safety limit." }
                                if (expandedBytes - lastSpaceCheck >= 8L * 1024 * 1024) {
                                    ensureFreeSpace(8L * 1024 * 1024)
                                    lastSpaceCheck = expandedBytes
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                }
            }
            val modelFile = staging.walkTopDown().firstOrNull { it.isFile && it.name == "model.onnx" } ?: error("Kokoro archive does not contain model.onnx.")
            val modelRoot = modelFile.parentFile ?: error("Invalid Kokoro model directory.")
            val required = listOf("model.onnx", "tokens.txt", "voices.bin", "espeak-ng-data")
            require(required.all { File(modelRoot, it).exists() }) { "Kokoro archive is missing required runtime files." }
            target.deleteRecursively()
            check(modelRoot.renameTo(target)) { "Could not finalize Kokoro model directory." }
        } catch (error: Throwable) { staging.deleteRecursively(); throw error }
        finally { staging.deleteRecursively() }
    }

    private fun downloadKokoroLexicon(target: File) {
        val lexicon = File(target, "lexicon-en-us.txt")
        val connection = (URL(ModelCatalog.kokoroLexiconUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000; readTimeout = 60_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "EnglishOmega/0.5")
        }
        try {
            connection.connect()
            check(connection.url.protocol.equals("https", ignoreCase = true)) { "Kokoro lexicon redirected to a non-HTTPS URL." }
            check(connection.responseCode in 200..299) { "Kokoro lexicon download failed: HTTP " + connection.responseCode }
            val declared = connection.contentLengthLong
            require(declared <= 16L * 1024 * 1024) { "Kokoro lexicon has an invalid size." }
            connection.inputStream.use { input -> lexicon.outputStream().buffered().use { output ->
                val buffer = ByteArray(16 * 1024); var total = 0L
                while (true) { val count = input.read(buffer); if (count < 0) break; total += count
                    require(total <= 16L * 1024 * 1024) { "Kokoro lexicon is too large." }; output.write(buffer, 0, count) }
                check(total > 0) { "Kokoro lexicon is empty." }
                if (declared > 0) check(total == declared) { "Kokoro lexicon download was truncated." }
            } }
        } catch (error: Throwable) { lexicon.delete(); target.deleteRecursively(); throw error }
        finally { connection.disconnect() }
    }
}
