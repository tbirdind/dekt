package com.tbirdind.dekt.core

import kotlin.math.hypot

/** Finds a sideboard laid out apart from the main deck in the same photo. */
object PileSplitter {
    private const val CARD_WIDTH = 19 // in title-letter heights
    private const val CARD_HEIGHT = 26

    private class Box(val left: Double, val top: Double, val right: Double, val bottom: Double, val card: Detection?)
    private class Link(val a: Int, val b: Int, val gap: Double)

    /** The smaller group, or nothing if there's no clear gap between a big group and a small one. */
    fun sideboard(reading: PhotoReading): Set<Detection> {
        val cards = reading.cards
        if (cards.size < 20) return emptySet()
        val letter = cards.map { it.line.height }.sorted()[cards.size / 2].toDouble()
        val cardWidth = letter * CARD_WIDTH
        val boxes = cards.map {
            val l = it.line
            Box(l.left.toDouble(), l.top.toDouble(), l.left + cardWidth, l.top + letter * CARD_HEIGHT, it)
        } + reading.otherText.filter { it.height in (letter * 0.4).toInt()..(letter * 2).toInt() }.map {
            // Text the app couldn't name still shows that a card is there, so a missed card doesn't look like a gap.
            val titleSized = it.height > letter * 0.7 && it.height < letter * 1.5
            val right = if (titleSized) maxOf(it.right.toDouble(), it.left + cardWidth) else it.right.toDouble()
            Box(it.left.toDouble(), it.top.toDouble(), right, it.bottom.toDouble(), null)
        }

        val links = shortestLinks(boxes).sortedByDescending { it.gap }
        for (cut in links.indices) {
            val gap = links[cut].gap
            if (gap < cardWidth * 0.3) return emptySet()
            val groups = groups(boxes, links.drop(cut + 1))
            if (groups.size < 2) continue // Only stray text was cut off.
            if (groups.size > 2) return emptySet()
            val next = links.getOrNull(cut + 1)?.gap ?: 0.0
            val (small, big) = groups.sortedBy { it.size }
            val clear = gap >= next * 1.4 && small.size in 2..15 && big.size >= 2 * small.size
            return if (clear) small.toSet() else emptySet()
        }
        return emptySet()
    }

    private fun distance(a: Box, b: Box): Double =
        hypot(maxOf(0.0, a.left - b.right, b.left - a.right), maxOf(0.0, a.top - b.bottom, b.top - a.bottom))

    /** Joins every box to the rest by the shortest hops. */
    private fun shortestLinks(boxes: List<Box>): List<Link> {
        val best = DoubleArray(boxes.size) { distance(boxes[0], boxes[it]) }
        val from = IntArray(boxes.size)
        val done = BooleanArray(boxes.size).also { it[0] = true }
        return (1 until boxes.size).map {
            var next = -1
            for (i in boxes.indices) if (!done[i] && (next < 0 || best[i] < best[next])) next = i
            done[next] = true
            val link = Link(from[next], next, best[next])
            for (i in boxes.indices) if (!done[i]) {
                val d = distance(boxes[next], boxes[i])
                if (d < best[i]) { best[i] = d; from[i] = next }
            }
            link
        }
    }

    private fun groups(boxes: List<Box>, links: List<Link>): List<List<Detection>> {
        val root = IntArray(boxes.size) { it }
        fun find(i: Int): Int { var r = i; while (root[r] != r) r = root[r]; return r }
        links.forEach { root[find(it.a)] = find(it.b) }
        return boxes.indices.groupBy { find(it) }.values.map { g -> g.mapNotNull { boxes[it].card } }.filter { it.isNotEmpty() }
    }
}
