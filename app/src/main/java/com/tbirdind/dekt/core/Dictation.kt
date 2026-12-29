package com.tbirdind.dekt.core

/** Tidies up what the phone's voice typing heard. It offers several guesses, best first. */
object Dictation {
    private val DIGITS = mapOf(
        "zero" to "0", "oh" to "0", "one" to "1", "two" to "2", "to" to "2", "too" to "2", "three" to "3", "four" to "4", "for" to "4",
        "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "ate" to "8", "nine" to "9"
    )

    /** "sam rivera." becomes "Sam Rivera". Capitals inside a word, like McDonald, are kept. */
    fun title(heard: List<String>): String = first(heard).trimEnd('.', ',', '?', '!')
        .split(Regex("\\s+")).joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

    /** An ID read out in pieces, such as "one two 3 45", becomes "12345". */
    fun id(heard: List<String>): String {
        val words = first(heard).split(Regex("[\\s,.-]+")).filter { it.isNotEmpty() }
        return words.joinToString("") { DIGITS[it.lowercase()] ?: it.filter { c -> c.isLetterOrDigit() } }
    }

    /** The real card closest to any of the guesses, or the best guess as heard so it can be fixed by hand. */
    fun card(heard: List<String>, index: NameIndex?): String {
        val plain = heard.map { it.trim().trimEnd('.', ',', '?', '!') }.filter { it.isNotEmpty() }
        val match = index?.let { i -> plain.flatMap { listOf(it, spellNumbers(it)) }.mapNotNull { i.match(it) }.maxByOrNull { it.score } }
        return match?.name ?: plain.firstOrNull().orEmpty()
    }

    private fun spellNumbers(text: String) = text.split(" ").joinToString(" ") { if (it == "2") "to" else if (it == "4") "for" else it }

    private fun first(heard: List<String>) = heard.firstOrNull { it.isNotBlank() }.orEmpty().trim()
}
