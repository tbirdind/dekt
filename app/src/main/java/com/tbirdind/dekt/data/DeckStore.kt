package com.tbirdind.dekt.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckCard
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.PlayFormat
import com.tbirdind.dekt.core.PlayerInfo
import com.tbirdind.dekt.core.Section
import com.tbirdind.dekt.core.Visibility
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves decks as one JSON file on the phone. */
class DeckStore(context: Context) {
    private val path = File(context.filesDir, "decks.json")
    private val file = AtomicFile(path)

    fun load(): List<Deck> {
        if (!path.exists()) return emptyList()
        return try {
            val all = JSONArray(String(file.readFully()))
            (0 until all.length()).map { read(all.getJSONObject(it)) }
        } catch (e: Exception) {
            // Keep the unreadable file instead of letting the next save replace it.
            Log.e("DeckStore", "Could not read decks", e)
            path.copyTo(File(path.path + ".unreadable"), overwrite = true)
            emptyList()
        }
    }

    fun save(decks: List<Deck>) {
        val out = file.startWrite()
        try {
            out.write(JSONArray(decks.map { write(it) }).toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.e("DeckStore", "Could not save decks", e)
        }
    }

    private fun write(d: Deck) = JSONObject()
        .put("id", d.id).put("name", d.name).put("format", d.format.name)
        .putOpt("play", d.play?.name).putOpt("visibility", d.visibility?.name)
        .put("cards", JSONArray(d.cards.map {
            JSONObject().put("name", it.name).put("quantity", it.quantity).put("section", it.section.name)
        }))
        .put("info", JSONObject()
            .put("firstName", d.info.firstName).put("lastName", d.info.lastName).put("playerId", d.info.playerId)
            .put("event", d.info.event).put("location", d.info.location).put("date", d.info.date)
            .put("designer", d.info.designer))

    private fun read(o: JSONObject): Deck {
        val cards = o.getJSONArray("cards")
        val i = o.getJSONObject("info")
        val format = DeckFormat.valueOf(o.getString("format"))
        return Deck(
            id = o.getString("id"),
            name = o.getString("name"),
            format = format,
            cards = (0 until cards.length()).map { n ->
                val c = cards.getJSONObject(n)
                DeckCard(c.getString("name"), c.getInt("quantity"), Section.valueOf(c.getString("section")))
            },
            info = PlayerInfo(
                i.optString("firstName"), i.optString("lastName"), i.optString("playerId"), i.optString("event"),
                i.optString("location"), i.optString("date"), i.optString("designer")
            ),
            play = PlayFormat.entries.firstOrNull { it.name == o.optString("play") }
                ?: PlayFormat.COMMANDER.takeIf { format == DeckFormat.COMMANDER },
            visibility = Visibility.entries.firstOrNull { it.name == o.optString("visibility") }
        )
    }
}
