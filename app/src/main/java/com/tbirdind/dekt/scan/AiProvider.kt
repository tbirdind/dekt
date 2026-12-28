package com.tbirdind.dekt.scan

import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.ScannedCard
import com.tbirdind.dekt.core.Section
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException

/** The AI services a scan can be sent to. All but Claude share the same request format. */
enum class AiProvider(
    val label: String,
    val company: String,
    val baseUrl: String,
    val defaultModel: String,
    val keyPage: String
) {
    CLAUDE("Claude", "Anthropic", "https://api.anthropic.com/v1", "claude-sonnet-5-6", "https://console.anthropic.com/settings/keys"),
    CHATGPT("ChatGPT", "OpenAI", "https://api.openai.com/v1", "gpt-6.2-sol", "https://platform.openai.com/api-keys"),
    GEMINI("Gemini", "Google", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-3.8-flash", "https://aistudio.google.com/apikey"),
    GROK("Grok", "xAI", "https://api.x.ai/v1", "grok-4.6", "https://console.x.ai"),
    MISTRAL("Mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-large-4-0", "https://console.mistral.ai/api-keys"),
    OPENROUTER("OpenRouter", "OpenRouter", "https://openrouter.ai/api/v1", "openrouter/auto", "https://openrouter.ai/keys");

    val scanUrl: String get() = baseUrl + if (this == CLAUDE) "/messages" else "/chat/completions"
    val modelsUrl: String get() = baseUrl + if (this == CLAUDE) "/models?limit=1000" else "/models"

    fun headers(key: String): Map<String, String> =
        if (this == CLAUDE) mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        else mapOf("Authorization" to "Bearer $key")

    fun request(model: String, prompt: String, jpegBase64: String): JSONObject {
        val text = JSONObject().put("type", "text").put("text", prompt)
        val dataUrl = "data:image/jpeg;base64,$jpegBase64"
        val image = when (this) {
            CLAUDE -> JSONObject().put("type", "image").put(
                "source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", jpegBase64)
            )
            MISTRAL -> JSONObject().put("type", "image_url").put("image_url", dataUrl)
            else -> JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl))
        }
        val message = JSONObject().put("role", "user").put("content", JSONArray().put(text).put(image))
        val body = JSONObject().put("model", model).put("messages", JSONArray().put(message))
        if (this == CLAUDE) body.put("max_tokens", 8000)
        return body
    }

    /** The words in a reply, whichever way the provider wraps them. */
    fun replyText(reply: String): String {
        val json = JSONObject(reply)
        val content: Any? =
            if (this == CLAUDE) json.opt("content")
            else json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")
        return when (content) {
            is String -> content
            is JSONArray -> (0 until content.length()).mapNotNull { content.optJSONObject(it) }
                .filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
            else -> ""
        }
    }

    fun modelNames(reply: String): List<String> {
        val data = JSONObject(reply).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id").removePrefix("models/") }
            .filter { id -> NOT_FOR_PHOTOS.none { it in id.lowercase() } }.distinct().sorted()
    }

    fun explain(code: Int, body: String?): String {
        val detail = errorMessage(body)
        val lower = detail.lowercase()
        return when {
            code == 401 || (code == 400 && "api key" in lower) -> "$company didn't accept your API key. Check it in Settings."
            code == 402 || (code == 429 && ("quota" in lower || "billing" in lower || "credit" in lower)) ->
                "Your $company account is out of credit or over its limit. Check billing on their site."
            code == 429 -> "$company is limiting your requests. Wait a minute and try again."
            code == 404 -> "$company doesn't recognize that model. Choose another one in Settings."
            detail.isNotEmpty() -> "$company said: $detail"
            else -> "$company answered with error $code. Try again in a minute."
        }
    }

    private fun errorMessage(body: String?): String = runCatching {
        var json: Any? = JSONTokener(body ?: "").nextValue()
        if (json is JSONArray) json = json.opt(0)
        val top = json as JSONObject
        when (val error = top.opt("error")) {
            is JSONObject -> error.optString("message")
            is String -> error
            else -> top.optString("message")
        }
    }.getOrDefault("")

    companion object {
        private val NOT_FOR_PHOTOS = listOf(
            "embed", "whisper", "tts", "audio", "speech", "transcribe", "realtime", "moderation", "image", "video", "imagine", "dall-e", "sora", "veo", "ocr"
        )

        /** Reads the card list out of a reply, matching each name to a real card. */
        fun cards(text: String, index: NameIndex): List<ScannedCard> {
            val start = text.indexOf('[')
            val end = text.lastIndexOf(']')
            if (start < 0 || end < start) throw IOException("The AI sent an answer the app couldn't read. Try again, or choose another model.")
            val list = try {
                JSONArray(text.substring(start, end + 1))
            } catch (e: org.json.JSONException) {
                throw IOException("The AI sent an answer the app couldn't read. Try again, or choose another model.", e)
            }
            return (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name").trim()
                if (name.isEmpty()) return@mapNotNull null
                val match = index.match(name)
                ScannedCard(match?.name ?: name, o.optInt("quantity", 1).coerceAtLeast(1), (match?.score ?: 0.0) < 0.93,
                    if (o.optBoolean("sideboard")) Section.SIDEBOARD else Section.MAIN)
            }
        }
    }
}

data class AiSettings(val provider: AiProvider, val key: String, val model: String) {
    val ready: Boolean get() = key.isNotEmpty()
    val modelOrDefault: String get() = model.ifEmpty { provider.defaultModel }
}
