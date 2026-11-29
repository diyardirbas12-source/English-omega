package com.englishomega.app

import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import com.englishomega.app.data.room.LearningDatabaseProvider
import com.englishomega.app.data.room.LearningDao
import com.englishomega.app.data.room.VocabularyEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * The PWA is the single application UI. Android contributes native storage and
 * platform capabilities behind the same screen; it is not opened as a dialog
 * or a secondary destination.
 */
private class NativeVocabularyBridge(private val dao: LearningDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    @JavascriptInterface
    fun loadVocabulary(): String = runCatching {
        val words = runBlocking(Dispatchers.IO) { dao.observeVocabulary().first() }
        JSONArray().apply {
            words.forEach { word ->
                put(JSONObject().apply {
                    put("id", word.id)
                    put("en", word.word)
                    put("ar", word.meaningArabic)
                    put("example", word.example)
                    put("level", word.level)
                    put("reps", word.repetitions)
                    put("interval", word.intervalDays)
                    put("ease", word.easeFactor)
                    put("due", word.nextReviewAt)
                })
            }
        }.toString()
    }.getOrElse { "[]" }

    @JavascriptInterface
    fun saveVocabulary(payload: String): Boolean {
        if (payload.length > 1_000_000) return false
        val parsed = runCatching { JSONArray(payload) }.getOrNull() ?: return false
        if (parsed.length() > 5000) return false
        val parsedEntries = (0 until parsed.length()).mapNotNull { index ->
            val item = parsed.optJSONObject(index) ?: return@mapNotNull null
            val word = item.optString("en").trim().take(120)
            val meaning = item.optString("ar").trim().take(300)
            if (word.isBlank() || meaning.isBlank()) return@mapNotNull null
            VocabularyEntity(
                word = word,
                meaningArabic = meaning,
                example = item.optString("example", "").take(600),
                level = item.optString("level", "A2").take(2),
                repetitions = item.optInt("reps", 0).coerceIn(0, 10000),
                intervalDays = item.optInt("interval", 0).coerceIn(0, 36500),
                easeFactor = item.optDouble("ease", 2.5).coerceIn(1.3, 3.0),
                nextReviewAt = item.optLong("due", System.currentTimeMillis()).coerceAtLeast(0L)
            )
        }
        if (parsedEntries.size != parsed.length()) return false
        val entries = parsedEntries.distinctBy { it.word.lowercase() }
        scope.launch {
            writeMutex.withLock {
                val current = dao.getAllVocabulary()
                val incomingKeys = entries.map { it.word.lowercase() }.toSet()
                current.filter { it.word.lowercase() !in incomingKeys }
                    .forEach { dao.deleteVocabulary(it.id) }
                val existingByWord = current.groupBy { it.word.lowercase() }
                existingByWord.values.forEach { duplicates ->
                    duplicates.drop(1).forEach { dao.deleteVocabulary(it.id) }
                }
                entries.forEach { item ->
                    val existing = existingByWord[item.word.lowercase()]?.firstOrNull()
                    if (existing == null) {
                        dao.insertVocabulary(item)
                    } else {
                        dao.updateVocabularyDetails(
                            id = existing.id,
                            meaningArabic = item.meaningArabic,
                            example = item.example,
                            level = item.level,
                            repetitions = item.repetitions,
                            intervalDays = item.intervalDays,
                            easeFactor = item.easeFactor,
                            nextReviewAt = item.nextReviewAt
                        )
                    }
                }
            }
        }
        return true
    }

    fun close() = scope.cancel()
}

@Composable
fun PwaExperienceScreen() {
    val context = LocalContext.current
    val database = remember(context) { LearningDatabaseProvider.get(context) }
    val dao = remember(database) { database.learningDao() }
    val bridge = remember(dao) { NativeVocabularyBridge(dao) }
    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }
    val webView = remember(context, assetLoader, bridge) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mediaPlaybackRequiresUserGesture = true
            addJavascriptInterface(bridge, "NativeVocabularyBridge")
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClientCompat() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ) = assetLoader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return request.url.scheme != "https" ||
                        request.url.host != "appassets.androidplatform.net"
                }
            }
            loadUrl("https://appassets.androidplatform.net/assets/english_omega_pwa/index.html")
        }
    }
    BackHandler(enabled = webView.canGoBack()) { webView.goBack() }
    DisposableEffect(webView, bridge) {
        onDispose {
            webView.stopLoading()
            webView.removeJavascriptInterface("NativeVocabularyBridge")
            webView.destroy()
            bridge.close()
        }
    }
    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize(), update = {})
}
