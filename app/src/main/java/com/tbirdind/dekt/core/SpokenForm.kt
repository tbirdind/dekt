package com.tbirdind.dekt.core

/** What was understood: the boxes that were named, any words said without naming a box, and whether the person said "done". */
data class Heard<K>(val values: Map<K, String>, val unnamed: String, val done: Boolean)

/**
 * Splits speech like "first name Sam last name Rivera event Friday Night Magic" into boxes.
 * [names] lists the ways each box can be called, in lowercase.
 */
class SpokenForm<K>(names: Map<K, List<String>>) {
    private class Part<K>(val key: K, val called: List<String>, val words: MutableList<String> = ArrayList())

    private val phrases = names.flatMap { (key, all) -> all.map { key to it.split(" ") } }.sortedByDescending { it.second.size }

    /** Uses whichever of the phone's guesses names the most boxes; on a tie, the one it trusts most. */
    fun read(guesses: List<String>): Heard<K> =
        guesses.filter { it.isNotBlank() }.map { readOne(it) }.maxByOrNull { it.values.size } ?: Heard(emptyMap(), "", false)

    private fun readOne(guess: String): Heard<K> {
        val words = guess.trim().split(Regex("[\\s:]+")).filter { it.isNotEmpty() }.toMutableList()
        val done = words.isNotEmpty() && plain(words.last()) in DONE
        if (done) {
            words.removeAt(words.lastIndex)
            while (words.isNotEmpty() && plain(words.last()) in BEFORE_DONE) words.removeAt(words.lastIndex)
        }

        val parts = ArrayList<Part<K>>()
        val unnamed = ArrayList<String>()
        var at = 0
        while (at < words.size) {
            val hit = phrases.firstOrNull { (_, p) -> at + p.size <= words.size && p.indices.all { plain(words[at + it]) == p[it] } }
            if (hit != null) {
                parts.add(Part(hit.first, words.subList(at, at + hit.second.size).toList()))
                at += hit.second.size
            } else (parts.lastOrNull()?.words ?: unnamed).add(words[at++])
        }

        // A one-word box name can also be part of an answer, as in "event RCQ main event location Corner Games".
        val kept = ArrayList<Part<K>>()
        for (part in parts) {
            val before = kept.lastOrNull()
            if (before != null && part.called.size == 1 && part.key == before.key) {
                before.words += part.called + part.words
            } else if (part.words.isNotEmpty()) kept.add(part)
        }

        val values = LinkedHashMap<K, String>()
        kept.forEachIndexed { i, part ->
            val value = part.words
            while (value.size > 1 && plain(value.first()) in LINKING) value.removeAt(0)
            if (i < kept.lastIndex) while (value.size > 1 && plain(value.last()) in JOINING) value.removeAt(value.lastIndex)
            val text = value.joinToString(" ").trim(',', '.', ' ')
            if (text.isNotEmpty()) values[part.key] = text
        }
        return Heard(values, unnamed.joinToString(" "), done)
    }

    private fun plain(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

    private companion object {
        val DONE = setOf("done", "finished")
        val BEFORE_DONE = setOf("im", "i", "am", "all", "and")
        val LINKING = setOf("is", "equals", "colon")
        val JOINING = setOf("and", "then", "my", "the", "comma")
    }
}

enum class FormBox { FIRST, LAST, PLAYER_ID, EVENT, LOCATION, DATE, DESIGNER, DECK }

enum class DeckBox { NAME, FORMAT, VISIBILITY }

object SpokenForms {
    val registration = SpokenForm(
        mapOf(
            FormBox.FIRST to listOf("first name"),
            FormBox.LAST to listOf("last name", "surname", "family name"),
            FormBox.PLAYER_ID to listOf("player id", "player i d", "player number"),
            FormBox.EVENT to listOf("event", "event name", "tournament name"),
            FormBox.LOCATION to listOf("location", "venue"),
            FormBox.DATE to listOf("date"),
            FormBox.DESIGNER to listOf("deck designer", "designer", "deck designers", "designed by"),
            FormBox.DECK to listOf("deck name", "name of deck")
        )
    )

    val deck = SpokenForm(
        mapOf(
            DeckBox.NAME to listOf("deck name", "name"),
            DeckBox.FORMAT to listOf("format", "deck format"),
            DeckBox.VISIBILITY to listOf("visibility", "privacy")
        )
    )

    fun format(said: String): PlayFormat? = closest(said, PlayFormat.entries.flatMap { f -> f.siteNames.map { it to f } })

    fun visibility(said: String): Visibility? = closest(said, Visibility.entries.map { it.label to it } + ("Not listed" to Visibility.UNLISTED))

    private fun <T> closest(said: String, choices: List<Pair<String, T>>): T? {
        val heard = NameIndex.compact(said)
        if (heard.isEmpty()) return null
        return choices.map { (name, value) ->
            val key = NameIndex.compact(name)
            value to 1.0 - NameIndex.distance(heard, key).toDouble() / maxOf(heard.length, key.length)
        }.maxByOrNull { it.second }?.takeIf { it.second >= 0.75 }?.first
    }
}
