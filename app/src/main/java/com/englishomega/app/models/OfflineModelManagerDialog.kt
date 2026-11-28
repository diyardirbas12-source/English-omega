package com.englishomega.app.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun OfflineModelManagerDialog(
    onDismiss: () -> Unit,
    onInstalled: (OfflineModelKind, java.io.File) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val installer = remember(context) { OfflineModelInstaller(context) }
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(OfflineModelKind.LLAMA_GGUF) }
    var url by remember { mutableStateOf("") }
    var filename by remember { mutableStateOf("model.gguf") }
    var maxMb by remember { mutableStateOf("4096") }
    var sha by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("أدخل رابط HTTPS موثوقاً للنموذج. لا تُضمّن النماذج الكبيرة داخل APK.") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("إدارة النماذج المحلية") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("نوع النموذج", style = MaterialTheme.typography.labelLarge)
                OfflineModelKind.entries.forEach { option ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = kind == option, onClick = {
                            kind = option
                            filename = when (option) {
                                OfflineModelKind.LLAMA_GGUF -> "model.gguf"
                                OfflineModelKind.WHISPER -> "ggml-base.en.bin"
                                OfflineModelKind.KOKORO_ZIP -> "kokoro-model.zip"
                            }
                            maxMb = when (option) {
                                OfflineModelKind.LLAMA_GGUF -> "4096"
                                OfflineModelKind.WHISPER -> "512"
                                OfflineModelKind.KOKORO_ZIP -> "1024"
                            }
                        })
                        Text(when(option) {
                            OfflineModelKind.LLAMA_GGUF -> "llama.cpp — GGUF"
                            OfflineModelKind.WHISPER -> "whisper.cpp — Model"
                            OfflineModelKind.KOKORO_ZIP -> "Kokoro — ZIP archive"
                        })
                    }
                }
                Button(onClick = {
                    val preset = when (kind) {
                        OfflineModelKind.LLAMA_GGUF -> ModelCatalog.llama
                        OfflineModelKind.WHISPER -> ModelCatalog.whisper
                        OfflineModelKind.KOKORO_ZIP -> ModelCatalog.kokoro
                    }
                    url = preset.url
                    filename = preset.fileName
                    maxMb = (preset.maxBytes / (1024L * 1024L)).toString()
                    sha = preset.sha256.orEmpty()
                    message = "تم اختيار النموذج الموصى به. سيُتحقق من SHA-256 عند توفره وبنية الملفات بعد التنزيل."
                }, modifier = Modifier.fillMaxWidth()) { Text("استخدام رابط النموذج الموصى به") }
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("رابط HTTPS") }, singleLine = true)
                OutlinedTextField(filename, { filename = it }, Modifier.fillMaxWidth(), label = { Text("اسم الملف") }, singleLine = true)
                OutlinedTextField(maxMb, { maxMb = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), label = { Text("الحد الأقصى للحجم (MB)") }, singleLine = true)
                OutlinedTextField(sha, { sha = it.trim().take(64) }, Modifier.fillMaxWidth(), label = { Text("SHA-256 (اختياري لكنه موصى به)") }, singleLine = true)
                if (busy) {
                    LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
                    Text("$progress%")
                }
                Text(message, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && url.startsWith("https://") && filename.isNotBlank() &&
                    (maxMb.toLongOrNull() ?: 0L) in 1..20480,
                onClick = {
                    busy = true
                    progress = 0
                    message = "جارٍ تنزيل النموذج والتحقق منه…"
                    scope.launch {
                        val result = runCatching {
                            installer.install(
                                OfflineModelSpec(
                                    kind = kind,
                                    url = url.trim(),
                                    fileName = filename.trim(),
                                    sha256 = sha.takeIf { it.isNotBlank() },
                                    maxBytes = (maxMb.toLong() * 1024L * 1024L)
                                )
                            ) { progress = it }
                        }
                        busy = false
                        result.onSuccess { installed ->
                            onInstalled(kind, installed)
                        }
                        message = result.fold(
                            onSuccess = { "اكتمل التثبيت: ${it.absolutePath}" },
                            onFailure = { "فشل التثبيت: ${it.message ?: "خطأ غير معروف"}" }
                        )
                    }
                }
            ) { Text(if (busy) "جارٍ التنزيل" else "تنزيل وتثبيت") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("إغلاق") } }
    )
}
