package com.tbirdind.dekt.core

import kotlin.math.abs

/** One line of text found in a photo, in photo pixels. */
data class TextLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerY: Int get() = (top + bottom) / 2
    fun overlapsAcross(o: TextLine) = left < o.right && o.left < right
}

data class Detection(val name: String, val score: Double, val line: TextLine) {
    val needsCheck: Boolean get() = score < 0.93
}

data class ScannedCard(val name: String, val quantity: Int, val needsCheck: Boolean)

/** Picks card names out of all the text in a photo, skipping type lines, rules text and flavor text. */
class CardDetector(private val index: NameIndex) {

    fun detect(lines: List<TextLine>): List<Detection> {
        val typeLines = lines.filter { isTypeLine(it.text) }
        val found = ArrayList<Detection>()
        for (line in lines) {
            if (isTypeLine(line.text) || isObviouslyNotAName(line.text)) continue
            val inRulesBox = typeLines.any { t ->
                line.overlapsAcross(t) && line.centerY > t.centerY && line.centerY - t.centerY < t.height * RULES_BOX_HEIGHTS
            }
            for (m in read(line.text)) {
                // Inside a rules box only a complete, multi-word name is believable.
                if (inRulesBox && (m.score < 1.0 || ' ' !in m.name)) continue
                found.add(Detection(m.name, m.score, line))
            }
        }
        return dropRepeats(found).sortedWith(compareBy({ it.line.top / 40 }, { it.line.left }))
    }

    private fun read(raw: String): List<NameMatch> {
        val words = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        var best = index.match(words.joinToString(" "))
        // Mana costs often show up as a stray character or two at the end of the name.
        var end = words.size
        while (end > 1 && words.size - end < 4 && looksLikeManaCost(words[end - 1])) {
            end--
            val m = index.match(words.subList(0, end).joinToString(" "))
            if (m != null && m.score > (best?.score ?: 0.0)) best = m
        }
        if (best != null) return listOf(best)
        // Two cards side by side can be read as a single line.
        for (cut in 1 until end) {
            val a = index.match(words.subList(0, cut).joinToString(" ")) ?: continue
            val b = index.match(words.subList(cut, end).joinToString(" ")) ?: continue
            if (a.score >= 0.95 && b.score >= 0.95 && a.name.length >= 5 && b.name.length >= 5) return listOf(a, b)
        }
        return emptyList()
    }

    private fun looksLikeManaCost(word: String) = word.length <= 2 || word.none { it.isLetter() }

    private fun isTypeLine(text: String) = TYPE_LINE.containsMatchIn(text.trim()) && index.exact(text) == null

    private fun isObviouslyNotAName(text: String): Boolean {
        val t = text.trim()
        if (t.count { it.isLetter() } < 3) return true
        if (index.exact(t) != null) return false
        return t.first() in "-—–\"“'‘(•" || t.endsWith(".") || t.endsWith(",") || t.first().isLowerCase()
    }

    /** The photo is read whole and again in close-up tiles, so the same title is often seen twice. */
    private fun dropRepeats(all: List<Detection>): List<Detection> {
        val kept = ArrayList<Detection>()
        for (d in all.sortedByDescending { it.score + 0.01 * it.name.length }) {
            val seen = kept.any { k ->
                k.line !== d.line && k.line.overlapsAcross(d.line) &&
                    abs(k.line.centerY - d.line.centerY) < 0.8 * maxOf(k.line.height, d.line.height)
            }
            if (!seen) kept.add(d)
        }
        return kept
    }

    companion object {
        private const val RULES_BOX_HEIGHTS = 9
        private val TYPE_LINE = Regex(
            "^(?:(?:legendary|basic|snow|world|token|tribal|kindred)\\s+)*" +
                "(?:artifact|creature|enchantment|instant|sorcery|land|planeswalker|battle|summon|interrupt)\\b",
            RegexOption.IGNORE_CASE
        )

        fun tally(found: List<Detection>): List<ScannedCard> = found.groupBy { it.name }
            .map { (name, hits) -> ScannedCard(name, hits.size, hits.any { it.needsCheck }) }
    }
}
