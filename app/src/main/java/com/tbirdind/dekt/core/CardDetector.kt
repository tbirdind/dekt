package com.tbirdind.dekt.core

import kotlin.math.abs

data class TextWord(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * One line of text found in a photo, in photo pixels. [height] is the height of the letters, which is less than
 * the height of the box when the line is tilted. [pass] says which look at the photo it came from.
 */
data class TextLine(
    val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int,
    val height: Int = (bottom - top).coerceAtLeast(1), val words: List<TextWord> = emptyList(), val pass: Int = 0
) {
    val width: Int get() = right - left
    val centerY: Int get() = (top + bottom) / 2
    fun overlapsAcross(o: TextLine) = left < o.right && o.left < right

    /** Whether two boxes cover much the same stretch, not just touch at the ends. */
    fun sameStretch(o: TextLine) = minOf(right, o.right) - maxOf(left, o.left) > 0.3 * minOf(width, o.width)
}

data class Detection(val name: String, val score: Double, val line: TextLine) {
    val needsCheck: Boolean get() = score < 0.93
}

data class ScannedCard(val name: String, val quantity: Int, val needsCheck: Boolean, val section: Section = Section.MAIN)

/** The cards in a photo, plus the text that wasn't a card name. */
data class PhotoReading(val cards: List<Detection>, val otherText: List<TextLine>)

/** Picks card names out of all the text in a photo, skipping type lines, rules text and flavor text. */
class CardDetector(private val index: NameIndex) {
    private val remembered = HashMap<String, NameMatch?>()

    fun detect(lines: List<TextLine>): List<Detection> = read(lines).cards

    fun read(lines: List<TextLine>): PhotoReading {
        val pieces = lines.flatMap { splitAtGaps(it) }
        val typeLines = pieces.filter { isTypeLine(it.text) }
        val found = ArrayList<Detection>()
        val doubtful = ArrayList<Detection>()
        val unread = ArrayList<TextLine>()
        for (piece in pieces) {
            if (isTypeLine(piece.text)) continue
            if (isObviouslyNotAName(piece.text)) continue
            val inRulesBox = typeLines.any { t ->
                t.pass == piece.pass && piece.overlapsAcross(t) && piece.centerY > t.centerY && piece.centerY - t.centerY < t.height * RULES_BOX_HEIGHTS
            }
            val names = namesIn(piece, inRulesBox)
            if (names.isEmpty() && !inRulesBox) unread.add(piece)
            // Inside a rules box, a single word or a rough match is more likely to be rules text.
            for (d in names) if (inRulesBox && (d.score < 0.9 || ' ' !in d.name)) doubtful.add(d) else found.add(d)
        }
        val known = found.mapTo(HashSet()) { it.name }
        doubtful.filterTo(found) { it.name in known && it.score >= 0.9 && it.name !in KEYWORDS }
        found += recoverCopies(unread, found)

        val cards = dropRepeats(found).sortedWith(compareBy({ it.line.top / 40 }, { it.line.left }))
        return PhotoReading(cards, unread.filter { u -> cards.none { it.line == u } })
    }

    /** Neighboring cards are often read as one long line; a wide gap means a new card (or a mana cost). */
    private fun splitAtGaps(line: TextLine): List<TextLine> {
        if (line.words.size < 2) return listOf(line)
        val out = ArrayList<TextLine>()
        var from = 0
        for (i in 1..line.words.size) {
            if (i == line.words.size || line.words[i].left - line.words[i - 1].right > line.height * 1.2) {
                out.add(part(line, from, i))
                from = i
            }
        }
        return out
    }

    private fun part(line: TextLine, from: Int, to: Int): TextLine {
        if (from == 0 && to == line.words.size) return line
        val w = line.words.subList(from, to)
        return line.copy(
            text = w.joinToString(" ") { it.text }, left = w.minOf { it.left }, top = w.minOf { it.top },
            right = w.maxOf { it.right }, bottom = w.maxOf { it.bottom }, words = w
        )
    }

    private fun namesIn(line: TextLine, inRulesBox: Boolean): List<Detection> {
        val split = line.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (split.isEmpty()) return emptyList()
        val whole = if (line.words.size == split.size) line else line.copy(words = guessWords(line, split))
        fun text(from: Int, to: Int) = split.subList(from, to).joinToString(" ")

        var best = match(text(0, split.size))
        // Mana costs often show up as a stray character or two at the end of the name.
        var end = split.size
        while (end > 1 && split.size - end < 4 && looksLikeManaCost(split[end - 1])) {
            end--
            val m = match(text(0, end))
            if (m != null && m.score > (best?.score ?: 0.0)) best = m
        }
        if (best != null) return listOf(Detection(best.name, best.score, line))
        if (inRulesBox || split.size < 2) return emptyList()

        // Several cards in one line. Every real word has to belong to a name, or it's just a sentence.
        val out = ArrayList<Detection>()
        var at = 0
        while (at < split.size) {
            var hit: Pair<Int, NameMatch>? = null
            for (to in minOf(split.size, at + 8) downTo at + 1) {
                val m = match(text(at, to)) ?: continue
                if (m.score >= 0.9 && m.name.length >= 5 && m.score > (hit?.second?.score ?: 0.0)) hit = to to m
            }
            if (hit != null) {
                out.add(Detection(hit.second.name, hit.second.score, part(whole, at, hit.first)))
                at = hit.first
            } else if (looksLikeManaCost(split[at])) at++ else return emptyList()
        }
        return out
    }

    private fun guessWords(line: TextLine, split: List<String>): List<TextWord> {
        val perLetter = line.width.toDouble() / (split.sumOf { it.length } + split.size - 1)
        var x = line.left.toDouble()
        return split.map { w ->
            val right = x + w.length * perLetter
            TextWord(w, x.toInt(), line.top, right.toInt(), line.bottom).also { x = right + perLetter }
        }
    }

    /**
     * Decks hold several copies of most cards, so a title that is blurry or partly covered is
     * probably another copy of a card already seen in the same photo. These are marked for checking.
     */
    private fun recoverCopies(unread: List<TextLine>, found: List<Detection>): List<Detection> {
        if (found.isEmpty()) return emptyList()
        val usual = found.map { it.line.height }.sorted()[found.size / 2]
        val names = found.map { it.name }.distinct().map { it to NameIndex.compact(it.substringBefore(" // ")) }
        return unread.mapNotNull { line ->
            if (line.height < usual * 0.6 || line.height > usual * 1.6) return@mapNotNull null
            val seen = NameIndex.compact(NameIndex.fixDigits(line.text))
            if (seen.length < 5) return@mapNotNull null
            val scored = names.map { (name, key) -> name to resemblance(seen, key) }.sortedByDescending { it.second }
            val (name, score) = scored.first()
            val runnerUp = scored.getOrNull(1)?.second ?: 0.0
            if (score >= 0.66 && score - runnerUp >= 0.12) Detection(name, minOf(score, 0.8) - 0.1, line) else null
        }
    }

    private fun resemblance(seen: String, name: String): Double {
        fun alike(a: String, b: String) = 1.0 - NameIndex.distance(a, b).toDouble() / maxOf(a.length, b.length)
        var best = if (name.length >= 7) alike(seen, name) else 0.0
        // A card on top can hide either end of the title.
        if (seen.length >= 5 && seen.length < name.length) {
            val ends = maxOf(alike(seen, name.take(seen.length)), alike(seen, name.takeLast(seen.length)))
            if (ends >= 0.8) best = maxOf(best, ends)
        }
        return best
    }

    private fun match(text: String): NameMatch? = remembered.getOrPut(NameIndex.compact(text) + if (text.any { it.isDigit() }) "#" else "") { index.match(text) }

    private fun looksLikeManaCost(word: String) = word.length <= 2 || word.none { it.isLetter() }

    private fun isTypeLine(text: String) = TYPE_LINE.containsMatchIn(text.trim()) && index.exact(text) == null

    private fun isObviouslyNotAName(text: String): Boolean {
        val t = text.trim()
        if (t.count { it.isLetter() } < 3) return true
        if (index.exact(t) != null) return false
        return t.first() in "-—–\"“'‘(•" || t.endsWith(".") || t.endsWith(",") || t.first().isLowerCase()
    }

    /**
     * The photo is read whole and again in close-ups, so one title is usually seen more than once.
     * Two titles from the same look are always two cards, however tightly they're stacked.
     */
    private fun dropRepeats(all: List<Detection>): List<Detection> {
        val kept = ArrayList<Detection>()
        for (d in all.sortedByDescending { it.score + 0.01 * it.name.length }) {
            val seen = kept.any { k ->
                k.line.pass != d.line.pass && k.line.sameStretch(d.line) &&
                    abs(k.line.centerY - d.line.centerY) < 0.55 * maxOf(k.line.height, d.line.height)
            }
            if (!seen) kept.add(d)
        }
        return kept
    }

    companion object {
        private const val RULES_BOX_HEIGHTS = 9
        private val KEYWORDS = setOf("Vigilance", "Lifelink", "Flash", "Fear", "Haste", "Trample", "Flying", "Regeneration", "Shadow", "Hexproof")
        private val TYPE_LINE = Regex(
            "^(?:(?:legendary|basic|snow|world|token|tribal|kindred)\\s+)*" +
                "(?:artifact|creature|enchantment|instant|sorcery|land|planeswalker|battle|summon|interrupt)\\b",
            RegexOption.IGNORE_CASE
        )

        fun tally(found: List<Detection>, sideboard: Set<Detection> = emptySet()): List<ScannedCard> =
            found.groupBy { it.name to if (it in sideboard) Section.SIDEBOARD else Section.MAIN }
                .map { (key, hits) -> ScannedCard(key.first, hits.size, hits.any { it.needsCheck }, key.second) }
    }
}
