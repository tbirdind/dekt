package com.tbirdind.dekt.core

/** Drawing steps for a form page. Units are points on US Letter paper (612 x 792). */
sealed interface Mark {
    data class Text(val text: String, val x: Float, val y: Float, val size: Float, val bold: Boolean = false, val align: Align = Align.LEFT, val upward: Boolean = false) : Mark
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float = 0.6f) : Mark
    data class Box(val x: Float, val y: Float, val w: Float, val h: Float, val shaded: Boolean = false) : Mark
}

enum class Align { LEFT, CENTER, RIGHT }

fun interface TextMeasure { fun width(text: String, size: Float, bold: Boolean): Float }

class FormLayout(private val measure: TextMeasure) {

    /** With [official], the marks are only the answers, placed to land on the official 60-card sheet. */
    fun pages(deck: Deck, official: Boolean = false): List<List<Mark>> = when {
        deck.format == DeckFormat.COMMANDER -> commander(deck)
        official -> official(deck)
        else -> sixty(deck)
    }

    private fun official(deck: Deck): List<List<Mark>> {
        val leftRows = 31
        val rightRows = 11
        val sideRows = 15
        val (basics, spells) = deck.inSection(Section.MAIN).partition { Deck.isBasic(it.name) }
        // The sheet asks for basic lands in the right-hand column.
        val main: List<DeckCard?> = spells + List(maxOf(0, leftRows - spells.size)) { null } + basics
        val side = deck.inSection(Section.SIDEBOARD)
        val i = deck.info
        val pageCount = maxOf(1, pagesFor(main.size, leftRows + rightRows), pagesFor(side.size, sideRows))
        return (0 until pageCount).map { p ->
            Page().apply {
                fun rows(cards: List<DeckCard?>, x: Float, firstLine: Float) = cards.forEachIndexed { r, card ->
                    if (card == null) return@forEachIndexed
                    val base = firstLine + r * 17.99f - 3.5f
                    text(card.quantity.toString(), x + 21, base, 11f, bold = true, align = Align.CENTER)
                    fitted(card.name, x + 57, base, 174f, 11f)
                }
                val onPage = main.drop(p * (leftRows + rightRows)).take(leftRows + rightRows)
                rows(onPage.take(leftRows), 72f, 187.2f)
                rows(onPage.drop(leftRows), 343f, 187.2f)
                rows(side.drop(p * sideRows).take(sideRows), 343f, 421f)

                text(i.lastName.trim().take(1).uppercase(), 563.5f, 51f, 18f, bold = true, align = Align.CENTER)
                fitted(i.date, 181f, 72.5f, 170f, 11f)
                fitted(i.event, 413f, 72.5f, 158f, 11f)
                fitted(i.location, 181f, 97f, 170f, 11f)
                fitted(deck.name, 413f, 97f, 158f, 11f)
                fitted(i.designer, 413f, 121.5f, 158f, 11f)
                upward(i.firstName, 53f, 493f, 338f)
                upward(i.lastName, 53f, 704f, 156f)
                text(deck.count(Section.MAIN).toString(), 281f, 747.5f, 14f, bold = true, align = Align.CENTER)
                if (deck.count(Section.SIDEBOARD) > 0) {
                    text(deck.count(Section.SIDEBOARD).toString(), 551f, 694.5f, 14f, bold = true, align = Align.CENTER)
                }
            }.marks
        }
    }

    private fun sixty(deck: Deck): List<List<Mark>> {
        val main = rows(deck.inSection(Section.MAIN))
        val side = rows(deck.inSection(Section.SIDEBOARD))
        val leftRows = 32
        val rightRows = 13
        val sideRows = 15
        val perPage = leftRows + rightRows
        val pageCount = maxOf(1, pagesFor(main.size, perPage), pagesFor(side.size, sideRows))
        return (0 until pageCount).map { p ->
            Page().apply {
                var y = header(deck, p, pageCount)
                val gap = 18f
                val colW = (RIGHT - LEFT - gap) / 2
                val rightX = LEFT + colW + gap
                val onPage = main.drop(p * perPage).take(perPage)
                y += 6
                bar("MAIN DECK", LEFT, y, colW)
                bar("MAIN DECK CONTINUED", rightX, y, colW)
                table(onPage.take(leftRows), leftRows, LEFT, y + BAR, colW, ROW, 10f)
                table(onPage.drop(leftRows), rightRows, rightX, y + BAR, colW, ROW, 10f)
                total("Main deck total", deck.count(Section.MAIN), LEFT, y + BAR + leftRows * ROW + 6, colW)
                val sy = y + BAR + rightRows * ROW + 12
                bar("SIDEBOARD", rightX, sy, colW)
                table(side.drop(p * sideRows).take(sideRows), sideRows, rightX, sy + BAR, colW, ROW, 10f)
                total("Sideboard total", deck.count(Section.SIDEBOARD), rightX, y + BAR + leftRows * ROW + 6, colW)
                judgeBox()
            }.marks
        }
    }

    private fun commander(deck: Deck): List<List<Mark>> {
        val main = rows(deck.inSection(Section.MAIN))
        val leaders = rows(deck.inSection(Section.COMMANDER))
        val perCol = 33
        val rowH = 14.6f
        val perPage = perCol * 3
        val pageCount = maxOf(1, pagesFor(main.size, perPage))
        return (0 until pageCount).map { p ->
            Page().apply {
                var y = header(deck, p, pageCount) + 6
                bar("COMMANDER (AND PARTNER OR BACKGROUND)", LEFT, y, RIGHT - LEFT)
                val half = (RIGHT - LEFT - 14) / 2
                table(leaders.take(1), 1, LEFT, y + BAR, half, 18f, 11f)
                table(leaders.drop(1).take(1), 1, LEFT + half + 14, y + BAR, half, 18f, 11f)
                y += BAR + 24
                bar("DECK", LEFT, y, RIGHT - LEFT)
                val gap = 12f
                val colW = (RIGHT - LEFT - gap * 2) / 3
                val onPage = main.drop(p * perPage).take(perPage)
                for (c in 0..2) table(onPage.drop(c * perCol).take(perCol), perCol, LEFT + c * (colW + gap), y + BAR, colW, rowH, 9f)
                total("Total cards, including commander", deck.count(Section.MAIN) + deck.count(Section.COMMANDER), LEFT, y + BAR + perCol * rowH + 5, RIGHT - LEFT)
                judgeBox()
            }.marks
        }
    }

    private fun pagesFor(rows: Int, perPage: Int) = (rows + perPage - 1) / perPage

    /** Basic lands go last, the way most players write them. */
    private fun rows(cards: List<DeckCard>) = cards.sortedBy { if (Deck.isBasic(it.name)) 1 else 0 }

    private inner class Page {
        val marks = ArrayList<Mark>()

        fun header(deck: Deck, page: Int, pageCount: Int): Float {
            val i = deck.info
            text("DECK REGISTRATION SHEET", LEFT, 50f, 17f, bold = true)
            val kind = if (deck.format == DeckFormat.COMMANDER) "Commander" else "Constructed"
            text(if (pageCount > 1) "$kind, page ${page + 1} of $pageCount" else kind, LEFT, 64f, 9.5f)
            // Judges sort sheets by the first letter of the last name.
            marks.add(Mark.Box(RIGHT - 34, 32f, 34f, 34f))
            text(i.lastName.trim().take(1).uppercase(), RIGHT - 17, 57f, 22f, bold = true, align = Align.CENTER)
            text("First letter of", RIGHT - 40, 46f, 7.5f, align = Align.RIGHT)
            text("last name", RIGHT - 40, 55f, 7.5f, align = Align.RIGHT)
            val w = RIGHT - LEFT
            field("Last name", i.lastName, LEFT, 90f, w * 0.36f)
            field("First name", i.firstName, LEFT + w * 0.38f, 90f, w * 0.30f)
            field("Player ID", i.playerId, LEFT + w * 0.70f, 90f, w * 0.30f)
            field("Event", i.event, LEFT, 116f, w * 0.42f)
            field("Location", i.location, LEFT + w * 0.44f, 116f, w * 0.34f)
            field("Date", i.date, LEFT + w * 0.80f, 116f, w * 0.20f)
            field("Deck name", deck.name, LEFT, 142f, w * 0.52f)
            field("Deck designer", i.designer, LEFT + w * 0.54f, 142f, w * 0.46f)
            return 150f
        }

        fun field(label: String, value: String, x: Float, baseline: Float, w: Float) {
            fitted(value, x + 2, baseline - 2.5f, w - 4, 11f)
            marks.add(Mark.Line(x, baseline, x + w, baseline))
            text(label, x, baseline + 7.5f, 6.5f)
        }

        fun bar(title: String, x: Float, y: Float, w: Float) {
            marks.add(Mark.Box(x, y, w, BAR - 2, shaded = true))
            text(title, x + 4, y + 10f, 8f, bold = true)
        }

        fun table(cards: List<DeckCard>, rows: Int, x: Float, y: Float, w: Float, rowH: Float, size: Float) {
            for (r in 0 until rows) {
                val base = y + (r + 1) * rowH
                marks.add(Mark.Line(x, base, x + QTY, base))
                marks.add(Mark.Line(x + QTY + 5, base, x + w, base))
                cards.getOrNull(r)?.let {
                    text(it.quantity.toString(), x + QTY / 2, base - 3.2f, size, bold = true, align = Align.CENTER)
                    fitted(it.name, x + QTY + 7, base - 3.2f, w - QTY - 8, size)
                }
            }
        }

        fun total(label: String, n: Int, x: Float, y: Float, w: Float) {
            marks.add(Mark.Box(x + w - 34, y, 34f, 17f))
            text(n.toString(), x + w - 17, y + 12.5f, 11f, bold = true, align = Align.CENTER)
            text(label, x + w - 40, y + 11.5f, 8.5f, bold = true, align = Align.RIGHT)
        }

        fun judgeBox() {
            val y = 730f
            marks.add(Mark.Box(LEFT, y, RIGHT - LEFT, 30f))
            text("FOR JUDGE USE ONLY", LEFT + 5, y + 10, 6.5f, bold = true)
            var x = LEFT + 5
            for ((label, w) in listOf("Deck check round" to 125f, "Status" to 125f, "Judge" to 140f, "Main / side" to 130f)) {
                text(label, x, y + 24, 7.5f)
                marks.add(Mark.Line(x + measure.width(label, 7.5f, false) + 4, y + 25, x + w - 8, y + 25))
                x += w
            }
        }

        fun text(t: String, x: Float, y: Float, size: Float, bold: Boolean = false, align: Align = Align.LEFT) {
            if (t.isNotEmpty()) marks.add(Mark.Text(t, x, y, size, bold, align))
        }

        /** Text reading from bottom to top, for the name strip on the official sheet. */
        fun upward(t: String, x: Float, y: Float, length: Float) {
            var s = 14f
            while (s > 6f && measure.width(t, s, false) > length) s -= 0.25f
            if (t.isNotEmpty()) marks.add(Mark.Text(t, x, y, s, upward = true))
        }

        /** Shrinks long text to fit, then trims it as a last resort. */
        fun fitted(t: String, x: Float, y: Float, w: Float, size: Float) {
            var s = size
            while (s > 6f && measure.width(t, s, false) > w) s -= 0.25f
            var out = t
            while (out.length > 1 && measure.width(out, s, false) > w) out = out.dropLast(2) + "…"
            text(out, x, y, s)
        }
    }

    companion object {
        const val PAGE_W = 612
        const val PAGE_H = 792
        private const val LEFT = 40f
        private const val RIGHT = 572f
        private const val BAR = 16f
        private const val ROW = 16.4f
        private const val QTY = 24f
    }
}
