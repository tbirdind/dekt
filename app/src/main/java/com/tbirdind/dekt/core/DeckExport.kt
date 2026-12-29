package com.tbirdind.dekt.core

/** A card as Magic Online knows it. [split] cards keep both halves in their name. */
data class MtgoCard(val id: Int, val split: Boolean)

object DeckExport {
    /** "1 Name" lines: commander on top, then the deck, then the sideboard under a header. */
    fun moxfield(deck: Deck): String {
        val blocks = ArrayList<String>()
        fun lines(s: Section) = deck.inSection(s).joinToString("\n") { "${it.quantity} ${it.name}" }
        if (deck.count(Section.COMMANDER) > 0) blocks.add(lines(Section.COMMANDER))
        if (deck.count(Section.MAIN) > 0) blocks.add(lines(Section.MAIN))
        if (deck.count(Section.SIDEBOARD) > 0) blocks.add("SIDEBOARD:\n" + lines(Section.SIDEBOARD))
        return blocks.joinToString("\n\n") + "\n"
    }

    /** "1x Name [Category]" lines; the category puts commander and sideboard cards in the right place. */
    fun archidekt(deck: Deck): String = Section.entries.flatMap { s ->
        val tag = when (s) { Section.COMMANDER -> " [Commander{top}]"; Section.SIDEBOARD -> " [Sideboard]"; Section.MAIN -> "" }
        deck.inSection(s).map { "${it.quantity}x ${it.name}$tag" }
    }.joinToString("\n") + "\n"

    /** Melee's headings, with only the front name of two-part cards, which its text editor accepts. */
    fun melee(deck: Deck): String = Section.entries.filter { deck.count(it) > 0 }.joinToString("\n\n") { s ->
        val heading = when (s) { Section.COMMANDER -> "Commander"; Section.MAIN -> "Main Deck"; Section.SIDEBOARD -> "Sideboard" }
        heading + "\n" + deck.inSection(s).joinToString("\n") { "${it.quantity} ${it.name.substringBefore(" // ")}" }
    } + "\n"

    /** Readable text with a heading over each part of the deck. */
    fun plainText(deck: Deck): String = Section.entries.filter { deck.count(it) > 0 }.joinToString("\n\n") { s ->
        val heading = when (s) { Section.COMMANDER -> "Commander"; Section.MAIN -> "Deck"; Section.SIDEBOARD -> "Sideboard" }
        heading + "\n" + deck.inSection(s).joinToString("\n") { "${it.quantity} ${it.name}" }
    } + "\n"

    /** Magic Online text: the main deck, a blank line, then the sideboard. Its commanders live in the sideboard. */
    fun mtgoText(deck: Deck, known: Map<String, MtgoCard>): String {
        fun lines(cards: List<DeckCard>) = cards.joinToString("\r\n") { "${it.quantity} ${mtgoName(it.name, known[it.name])}" }
        return listOf(deck.inSection(Section.MAIN), mtgoSide(deck)).filter { it.isNotEmpty() }.joinToString("\r\n\r\n") { lines(it) } + "\r\n"
    }

    /** Magic Online .dek file. Cards without a Magic Online number can't go in it; see [notOnMtgo]. */
    fun mtgoDek(deck: Deck, known: Map<String, MtgoCard>): String {
        val out = StringBuilder()
        fun line(text: String) { out.append(text).append("\r\n") }
        line("""<?xml version="1.0" encoding="utf-8"?>""")
        line("""<Deck xmlns:xsd="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""")
        line("  <NetDeckID>0</NetDeckID>")
        line("  <PreconstructedDeckID>0</PreconstructedDeckID>")
        for ((side, cards) in listOf(false to deck.inSection(Section.MAIN), true to mtgoSide(deck))) for (c in cards) {
            val card = known[c.name] ?: continue
            line("""  <Cards CatID="${card.id}" Quantity="${c.quantity}" Sideboard="$side" Name="${escape(mtgoName(c.name, card))}" Annotation="0" />""")
        }
        line("</Deck>")
        return out.toString()
    }

    fun notOnMtgo(deck: Deck, known: Map<String, MtgoCard>): List<String> =
        deck.cards.map { it.name }.distinct().filter { it !in known }.sorted()

    /** Scryfall searches that cover every name, each within its 1000-character limit. */
    fun mtgoSearches(names: Collection<String>): List<String> {
        val out = ArrayList<String>()
        var part = ""
        for (name in names.distinct()) {
            val term = "!\"" + name.replace("\"", "") + "\""
            if (part.isNotEmpty() && part.length + term.length > 900) { out.add("game:mtgo ($part)"); part = "" }
            part += if (part.isEmpty()) term else " or $term"
        }
        if (part.isNotEmpty()) out.add("game:mtgo ($part)")
        return out
    }

    private fun mtgoSide(deck: Deck) = deck.inSection(Section.COMMANDER) + deck.inSection(Section.SIDEBOARD)

    /** "Fire/Ice" for split cards, and just the front for every other two-part card. */
    private fun mtgoName(name: String, card: MtgoCard?): String = when {
        " // " !in name -> name
        card?.split == true -> name.replace(" // ", "/")
        else -> name.substringBefore(" // ")
    }

    private fun escape(text: String) =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    fun fileName(deck: Deck, suffix: String): String {
        val safe = deck.name.map { if (it.isLetterOrDigit() || it in " -_") it else ' ' }.joinToString("")
            .trim().replace(Regex("\\s+"), "-").ifEmpty { "deck" }
        return "$safe-$suffix"
    }
}
