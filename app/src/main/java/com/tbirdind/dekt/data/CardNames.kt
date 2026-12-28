package com.tbirdind.dekt.data

import android.content.Context
import com.tbirdind.dekt.core.NameIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** The list of every Magic card name, downloaded from Scryfall and kept on the phone. */
class CardNames(context: Context) {
    private val file = File(context.filesDir, "card-names.txt")

    suspend fun load(): NameIndex {
        if (!file.exists()) download()
        return withContext(Dispatchers.Default) {
            val names = file.readLines()
            count = names.size
            NameIndex(names)
        }
    }

    /** How many cards are in the list that was last loaded. */
    var count = 0
        private set

    /** When the saved list was downloaded, or 0 if there isn't one. */
    val updatedAt: Long get() = file.lastModified()

    val isStale: Boolean
        get() = System.currentTimeMillis() - updatedAt > TimeUnit.DAYS.toMillis(7)

    suspend fun download() = withContext(Dispatchers.IO) {
        val connection = URL("https://api.scryfall.com/catalog/card-names").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Dekt/1.0")
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("Scryfall answered with ${connection.responseCode}")
            val names = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getJSONArray("data")
            if (names.length() < 1000) throw IOException("Scryfall sent an incomplete list")
            val temp = File(file.path + ".new")
            temp.bufferedWriter().use { out ->
                for (i in 0 until names.length()) { out.write(names.getString(i)); out.newLine() }
            }
            if (!temp.renameTo(file)) throw IOException("Couldn't save the card list")
        } finally {
            connection.disconnect()
        }
    }
}
