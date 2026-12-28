package com.tbirdind.dekt.scan

import android.graphics.Bitmap
import android.util.Base64
import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.ScannedCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Optional backup for hard photos: sends the photo to the Claude API with the user's own key. */
object AiScanner {
    const val DEFAULT_MODEL = "claude-sonnet-5-6"

    private const val PROMPT =
        "This photo shows Magic: The Gathering cards. List every physical card you can identify, including partly covered ones. " +
            "Count each physical copy. Use the exact English card name; for double-faced or split cards use \"Front // Back\". " +
            "Leave out cards you can't identify instead of guessing. " +
            "Reply with only a JSON array like [{\"name\":\"Lightning Bolt\",\"quantity\":2}], or [] if there are none."

    suspend fun read(photo: Bitmap, apiKey: String, model: String, index: NameIndex): List<ScannedCard> = withContext(Dispatchers.IO) {
        val jpeg = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        val image = JSONObject().put("type", "image").put(
            "source",
            JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
        )
        val content = JSONArray().put(image).put(JSONObject().put("type", "text").put("text", PROMPT))
        val body = JSONObject().put("model", model).put("max_tokens", 8000)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))

        val connection = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        val reply = try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 20_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("content-type", "application/json")
            connection.setRequestProperty("x-api-key", apiKey)
            connection.setRequestProperty("anthropic-version", "2023-06-01")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            if (code != 200) throw IOException(explain(code, connection.errorStream?.bufferedReader()?.use { it.readText() }))
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
        parse(reply, index)
    }

    private fun parse(reply: String, index: NameIndex): List<ScannedCard> {
        val parts = JSONObject(reply).getJSONArray("content")
        val text = (0 until parts.length()).map { parts.getJSONObject(it) }
            .filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end < start) throw IOException("The AI service sent an answer the app couldn't read. Try again.")
        val list = JSONArray(text.substring(start, end + 1))
        return (0 until list.length()).mapNotNull { i ->
            val o = list.getJSONObject(i)
            val name = o.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            val match = index.match(name)
            ScannedCard(match?.name ?: name, o.optInt("quantity", 1).coerceAtLeast(1), (match?.score ?: 0.0) < 0.93)
        }
    }

    private fun explain(code: Int, body: String?): String = when (code) {
        401 -> "The AI service didn't accept your API key. Check it in Settings."
        404 -> "The AI model name in Settings wasn't recognized."
        429 -> "The AI service is limiting your requests. Wait a minute and try again."
        else -> runCatching { JSONObject(body ?: "").getJSONObject("error").getString("message") }
            .getOrDefault("The AI service answered with error $code.")
    }
}
