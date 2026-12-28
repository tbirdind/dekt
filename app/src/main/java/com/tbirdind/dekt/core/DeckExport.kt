package com.tbirdind.dekt.core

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

    fun fileName(deck: Deck, suffix: String): String {
        val safe = deck.name.map { if (it.isLetterOrDigit() || it in " -_") it else ' ' }.joinToString("")
            .trim().replace(Regex("\\s+"), "-").ifEmpty { "deck" }
        return "$safe-$suffix"
    }
}
