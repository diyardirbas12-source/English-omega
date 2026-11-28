package com.englishomega.app.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class TutorReply(
    val text: String,
    val correctedText: String? = null,
    val explanationArabic: String? = null
)

/**
 * OpenAI-compatible chat-completions client.
 * Point baseUrl to a llama.cpp server (for example http://PHONE_LAN_HOST:8080/v1)
 * or another compatible endpoint. No API key is bundled in the APK.
 */
class TutorClient {
    suspend fun reply(
        baseUrl: String,
        apiKey: String,
        model: String,
        level: String,
        history: List<Pair<String, String>>,
        userText: String
    ): Result<TutorReply> = withContext(Dispatchers.IO) {
        runCatching {
            require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
                "أدخل عنوان خادم صحيحاً يبدأ بـ http:// أو https://"
            }
            val endpoint = baseUrl.trimEnd('/') + "/chat/completions"
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put(
                    "content",
                    "You are Emma, a context-aware and precise English tutor. Student CEFR level: $level.\nTreat the conversation as one continuous dialogue, not isolated messages.\nUse recent history to resolve references such as \"it\", \"that\", \"the previous one\", \"why?\", \"another one\", and short follow-up messages.\nPreserve the current topic, student's stated goals, constraints, and facts already established. Do not ask the student to repeat information already present in the history.\nAnswer short follow-ups in the context of the immediately preceding exchange.\nIf multiple interpretations remain genuinely plausible and would materially change the answer, ask one concise clarification question instead of guessing.\nNever invent personal facts, learning progress, or details absent from the conversation.\nAdapt English complexity to the student's CEFR level. Reply in clear English and explain important grammar and vocabulary in concise Arabic.\nWhen correcting, include a line beginning exactly with \"Correction: \" followed by the corrected sentence, then explain why in Arabic.\nAvoid repeating explanations unless asked. Ask at most one relevant follow-up question, and only when it advances the learning goal.\nFollow topic and language switches naturally while retaining relevant context."
                ))
                history.takeLast(12).forEach { (role, content) ->
                    put(JSONObject().put("role", role).put("content", content))
                }
                put(JSONObject().put("role", "user").put("content", userText))
            }
            val payload = JSONObject()
                .put("model", model.ifBlank { "local-model" })
                .put("messages", messages)
                .put("temperature", 0.6)
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 90_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            connection.disconnect()
            if (code !in 200..299) error("خادم الذكاء الاصطناعي أعاد HTTP $code: $body")
            val root = JSONObject(body)
            val answer = root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content").trim()
            TutorReply(text = answer)
        }
    }
}
