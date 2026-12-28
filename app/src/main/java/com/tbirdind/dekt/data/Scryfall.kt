package com.tbirdind.dekt.data

import com.tbirdind.dekt.core.DeckExport
import com.tbirdind.dekt.core.MtgoCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Scryfall {
    private const val API = "https://api.scryfall.com"

    /** Every card name. */
    fun cardNames(): JSONObject = get("/catalog/card-names") ?: throw IOException("Scryfall has no card list")

    /** Magic Online's number for each card. Cards that aren't on Magic Online are missing from the result. */
    suspend fun mtgoCards(names: Collection<String>): Map<String, MtgoCard> = withContext(Dispatchers.IO) {
        val found = HashMap<String, MtgoCard>()
        DeckExport.mtgoSearches(names).forEachIndexed { i, query ->
            if (i > 0) delay(600) // Scryfall asks apps to space out searches.
            val reply = get("/cards/search?unique=cards&q=" + URLEncoder.encode(query, "UTF-8")) ?: return@forEachIndexed
            val cards = reply.getJSONArray("data")
            for (n in 0 until cards.length()) {
                val card = cards.getJSONObject(n)
                val id = card.optInt("mtgo_id", 0).takeIf { it > 0 } ?: card.optInt("mtgo_foil_id", 0)
                if (id > 0) found[card.getString("name")] = MtgoCard(id, card.optString("layout") == "split")
            }
        }
        found
    }

    /** Null means Scryfall found nothing. */
    private fun get(path: String): JSONObject? {
        val connection = URL(API + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "Dekt/1.0")
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("Scryfall answered with $code")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
