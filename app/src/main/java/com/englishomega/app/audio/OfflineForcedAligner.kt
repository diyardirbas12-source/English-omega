package com.englishomega.app.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.ForcedAligner
import com.k2fsa.sherpa.onnx.ForcedAlignerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Local English MFA forced aligner for Kokoro's generated waveform.
 * The model is downloaded on demand; no speech is sent to a server.
 */
class OfflineForcedAligner(context: Context) {
    private val appContext = context.applicationContext
    private val modelDir = File(appContext.filesDir, "models/forced-aligner/english-mfa-v3.1.0")
    private val archiveUrl =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/fa-models/english-mfa-v3.1.0.tar.bz2"
    // SHA-256 published for the upstream english-mfa-v3.1.0 release archive.
    private val archiveSha256 = "cf6757c34ed027490399d0a08959143afcd6b58041fd38b48907493c344ea1d0"

    fun isInstalled(): Boolean =
        listOf("meta.json", "final.alimdl", "tree", "lexicon.txt")
            .all { File(modelDir, it).let { f -> f.isFile && f.length() > 0L } }

    suspend fun installIfNeeded(onProgress: (Int) -> Unit = {}) = withContext(Dispatchers.IO) {
        if (isInstalled()) return@withContext
        val root = modelDir.parentFile ?: error("Invalid forced-aligner model path.")
        root.mkdirs()
        val archive = File(root, "english-mfa-v3.1.0.tar.bz2.part")
        val staging = File(root, "english-mfa-v3.1.0.staging")
        val connection = (URL(archiveUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "EnglishOmega/0.6")
        }
        try {
            connection.connect()
            check(connection.url.protocol.equals("https", true)) { "Forced-aligner download redirected away from HTTPS." }
            check(connection.responseCode in 200..299) { "Forced-aligner download failed: HTTP ${connection.responseCode}" }
            val declared = connection.contentLengthLong
            require(declared in 1..(256L * 1024 * 1024)) { "Forced-aligner archive has an invalid size." }
            val available = android.os.StatFs(appContext.filesDir.absolutePath).availableBytes
            check(available >= declared + 64L * 1024 * 1024) { "Not enough free storage for the English alignment model." }
            var total = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                BufferedInputStream(input).use { buffered ->
                    archive.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = buffered.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 256L * 1024 * 1024) { "Forced-aligner archive exceeds its size limit." }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            onProgress(if (declared > 0) ((total * 100) / declared).toInt().coerceIn(0, 99) else 0)
                        }
                    }
                }
            }
            check(total == declared) { "Forced-aligner archive download was incomplete." }
            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            check(actualSha256.equals(archiveSha256, ignoreCase = true)) {
                "English MFA archive SHA-256 verification failed."
            }
            staging.deleteRecursively()
            staging.mkdirs()
            var expanded = 0L
            var entries = 0
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    entries++
                    require(entries <= 20_000) { "Forced-aligner archive has too many entries." }
                    require(!entry.isSymbolicLink && !entry.isLink) { "Unsupported link in forced-aligner archive." }
                    val out = File(staging, entry.name).canonicalFile
                    require(out.path.startsWith(staging.canonicalPath + File.separator) || out == staging) {
                        "Unsafe path in forced-aligner archive."
                    }
                    if (entry.isDirectory) out.mkdirs()
                    else if (entry.isFile) {
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered().use { sink ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val count = tar.read(buffer)
                                if (count < 0) break
                                expanded += count
                                require(expanded <= 512L * 1024 * 1024) { "Expanded alignment model exceeds 512 MiB." }
                                sink.write(buffer, 0, count)
                            }
                        }
                    }
                }
            }
            val found = staging.walkTopDown().firstOrNull { f ->
                f.isDirectory && listOf("meta.json", "final.alimdl", "tree", "lexicon.txt")
                    .all { File(f, it).isFile && File(f, it).length() > 0L }
            } ?: error("English MFA archive is missing required alignment files.")
            val backup = File(root, "english-mfa-v3.1.0.previous")
            backup.deleteRecursively()
            if (modelDir.exists()) check(modelDir.renameTo(backup)) { "Could not preserve the previous alignment model." }
            modelDir.parentFile?.mkdirs()
            if (!found.renameTo(modelDir)) {
                if (backup.exists()) check(backup.renameTo(modelDir)) { "Could not restore the previous alignment model." }
                error("Could not finalize the English alignment model.")
            }
            backup.deleteRecursively()
            onProgress(100)
        } catch (error: Throwable) {
            throw error
        } finally {
            archive.delete()
            staging.deleteRecursively()
            connection.disconnect()
        }
    }

    private fun resampleMono(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
        if (sourceRate == targetRate) return input
        val outputSize = ((input.size.toLong() * targetRate) / sourceRate).toInt().coerceAtLeast(1)
        return FloatArray(outputSize) { index ->
            val sourcePosition = index.toDouble() * sourceRate / targetRate
            val left = sourcePosition.toInt().coerceIn(0, input.lastIndex)
            val right = (left + 1).coerceAtMost(input.lastIndex)
            val fraction = (sourcePosition - left).toFloat().coerceIn(0f, 1f)
            input[left] * (1f - fraction) + input[right] * fraction
        }
    }

    suspend fun align(samples: FloatArray, sampleRate: Int, transcript: String): List<AlignedPhone> =
        withContext(Dispatchers.Default) {
            require(samples.isNotEmpty()) { "Cannot align an empty waveform." }
            require(sampleRate > 0) { "Invalid waveform sample rate." }
            require(transcript.isNotBlank()) { "Alignment transcript is empty." }
            check(isInstalled()) { "English forced-aligner model is not installed." }
            val aligner = ForcedAligner(
                config = ForcedAlignerConfig(
                    modelDir = modelDir.absolutePath,
                    lexicon = File(modelDir, "lexicon.txt").absolutePath
                )
            )
            try {
                val stream = aligner.createStream()
                try {
                    // English MFA acoustic models use 16 kHz audio. Resample Kokoro's
                    // waveform explicitly so the feature chain receives the expected rate.
                    val modelRate = 16_000
                    val modelSamples = resampleMono(samples, sampleRate, modelRate)
                    stream.acceptWaveform(modelSamples, modelRate)
                    val result = aligner.compute(stream, transcript)
                    val phones = result.tiers.firstOrNull { it.name == "phones" }?.intervals
                        ?: error("Forced aligner returned no phone tier.")
                    val aligned = phones.mapNotNull { interval ->
                        val label = interval.text.trim()
                        if (label.isEmpty() || interval.end <= interval.start) null
                        else AlignedPhone(label, interval.start, interval.end)
                    }
                    check(aligned.isNotEmpty()) { "Forced aligner returned no usable phone intervals." }
                    aligned
                } finally {
                    stream.release()
                }
            } finally {
                aligner.release()
            }
        }
}
