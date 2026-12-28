package com.tbirdind.dekt.core

import java.text.Normalizer

data class NameMatch(val name: String, val score: Double)

/** Looks up Magic card names, tolerating the mistakes text recognition makes. */
class NameIndex(names: List<String>) {
    private val official: Array<String>
    private val keys: Array<String>
    private val exact = HashMap<String, Int>()
    private val grams = HashMap<Int, IntArray>()

    val size: Int get() = exact.size

    init {
        val officialList = ArrayList<String>()
        val keyList = ArrayList<String>()
        fun add(alias: String, name: String) {
            val key = compact(alias)
            if (key.isEmpty() || exact.containsKey(key)) return
            exact[key] = keyList.size
            keyList.add(key)
            officialList.add(name)
        }
        // Whole names first, so a real card always beats one half of a split card.
        names.forEach { add(it, it) }
        names.filter { " // " in it }.forEach { full -> full.split(" // ").forEach { add(it, full) } }
        official = officialList.toTypedArray()
        keys = keyList.toTypedArray()

        val building = HashMap<Int, ArrayList<Int>>()
        keys.forEachIndexed { i, key -> gramsOf(key).forEach { building.getOrPut(it) { ArrayList() }.add(i) } }
        building.forEach { (gram, ids) -> grams[gram] = ids.toIntArray() }
    }

    fun exact(text: String): String? = exact[compact(text)]?.let { official[it] }

    fun match(text: String): NameMatch? {
        exact(text)?.let { return NameMatch(it, 1.0) }
        val query = compact(fixDigits(text))
        exact[query]?.let { return NameMatch(official[it], 0.97) }
        if (query.length < 5) return null

        // Count shared letter groups per name, then compare only the closest few in full.
        val shared = ShortArray(keys.size)
        val touched = ArrayList<IntArray>()
        gramsOf(query).forEach { g -> grams[g]?.let { ids -> touched.add(ids); for (id in ids) shared[id]++ } }
        val top = IntArray(CANDIDATES) { -1 }
        val topScore = DoubleArray(CANDIDATES)
        for (ids in touched) for (id in ids) {
            val count = shared[id].toInt()
            if (count == 0) continue
            shared[id] = 0
            val rank = count * 2.0 / (keys[id].length + query.length)
            if (rank <= topScore[CANDIDATES - 1]) continue
            var at = CANDIDATES - 1
            while (at > 0 && topScore[at - 1] < rank) { topScore[at] = topScore[at - 1]; top[at] = top[at - 1]; at-- }
            topScore[at] = rank
            top[at] = id
        }
        val floor = if (query.length < 8) 0.85 else 0.80
        var best = -1
        var bestScore = 0.0
        for (id in top) {
            if (id < 0) break
            val score = 1.0 - distance(query, keys[id]).toDouble() / maxOf(keys[id].length, query.length)
            if (score > bestScore) { bestScore = score; best = id }
        }
        return if (best >= 0 && bestScore >= floor) NameMatch(official[best], bestScore) else null
    }

    fun suggest(typed: String, limit: Int = 8): List<String> {
        val q = compact(typed)
        if (q.length < 2) return emptyList()
        val starts = LinkedHashSet<String>()
        val contains = LinkedHashSet<String>()
        keys.forEachIndexed { i, key ->
            if (key.startsWith(q)) starts.add(official[i]) else if (q in key) contains.add(official[i])
        }
        val out = LinkedHashSet<String>()
        out.addAll(starts.sortedBy { it.length })
        out.addAll(contains.sortedBy { it.length })
        if (out.isEmpty()) match(typed)?.let { out.add(it.name) }
        return out.take(limit)
    }

    companion object {
        private const val CANDIDATES = 30

        fun compact(text: String): String {
            val plain = Normalizer.normalize(
                text.replace("Æ", "Ae").replace("æ", "ae").replace("ø", "o").replace("ß", "ss"),
                Normalizer.Form.NFD
            )
            val out = StringBuilder(plain.length)
            for (c in plain) if (c.isLetterOrDigit()) out.append(c.lowercaseChar())
            return out.toString()
        }

        /** Turns digits stuck inside a word back into the letters they usually are. */
        internal fun fixDigits(text: String): String = text.split(" ").joinToString(" ") { word ->
            if (word.none { it.isLetter() }) word else word.map {
                when (it) { '0' -> 'o'; '1', '|' -> 'l'; '5' -> 's'; '8' -> 'b'; else -> it }
            }.joinToString("")
        }

        private fun gramsOf(key: String): Set<Int> {
            val padded = "^$key$"
            val out = HashSet<Int>()
            for (i in 0..padded.length - 3) {
                out.add((padded[i].code * 31 + padded[i + 1].code) * 1009 + padded[i + 2].code)
            }
            return out
        }

        internal fun distance(a: String, b: String): Int {
            var prev = IntArray(b.length + 1) { it }
            var cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    val sub = prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                    cur[j] = minOf(sub, prev[j] + 1, cur[j - 1] + 1)
                }
                val swap = prev; prev = cur; cur = swap
            }
            return prev[b.length]
        }
    }
}
