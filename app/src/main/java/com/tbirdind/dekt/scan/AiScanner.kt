package com.tbirdind.dekt.scan

import android.graphics.Bitmap
import android.util.Base64
import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.ScannedCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Optional backup for hard photos: sends the photo to the AI service the user picked, with their own key. */
object AiScanner {
    private const val PROMPT =
        "This photo shows Magic: The Gathering cards. List every physical card you can identify, including partly covered ones. " +
            "Count each physical copy. Use the exact English card name; for double-faced or split cards use \"Front // Back\". " +
            "Leave out cards you can't identify instead of guessing. " +
            "Reply with only a JSON array like [{\"name\":\"Lightning Bolt\",\"quantity\":2}], or [] if there are none."

    private const val SIDEBOARD_PROMPT =
        " If a small group of up to 15 cards sits clearly apart from a much larger group, it is the sideboard: " +
            "list those cards as separate entries with \"sideboard\":true. If there is no clear gap, leave that out."

    suspend fun read(photo: Bitmap, ai: AiSettings, index: NameIndex, findSideboard: Boolean): List<ScannedCard> = withContext(Dispatchers.IO) {
        val jpeg = ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        val body = ai.provider.request(ai.modelOrDefault, if (findSideboard) PROMPT + SIDEBOARD_PROMPT else PROMPT, Base64.encodeToString(jpeg, Base64.NO_WRAP))
        val reply = call(ai, ai.provider.scanUrl, body.toString())
        AiProvider.cards(ai.provider.replyText(reply), index)
    }

    /** Asks the service which models this key can use. */
    suspend fun models(ai: AiSettings): List<String> = withContext(Dispatchers.IO) {
        ai.provider.modelNames(call(ai, ai.provider.modelsUrl, null))
    }

    private fun call(ai: AiSettings, url: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 20_000
            connection.readTimeout = if (body == null) 30_000 else 180_000
            ai.provider.headers(ai.key).forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            if (code != 200) throw IOException(ai.provider.explain(code, connection.errorStream?.bufferedReader()?.use { it.readText() }))
            return connection.inputStream.bufferedReader().use { it.readText() }
        } catch (e: java.net.UnknownHostException) {
            throw IOException("Couldn't reach ${ai.provider.company}. Check your internet and try again.", e)
        } catch (e: java.net.SocketTimeoutException) {
            throw IOException("${ai.provider.company} took too long to answer. Try again, or choose a faster model.", e)
        } finally {
            connection.disconnect()
        }
    }
}
