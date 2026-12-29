package com.tbirdind.dekt.core

enum class Section(val label: String) { COMMANDER("Commander"), MAIN("Main deck"), SIDEBOARD("Sideboard") }

enum class DeckFormat(val label: String) { SIXTY("60-card + sideboard"), COMMANDER("Commander") }

/** The format a deck is played in. [siteNames] are the ways deck sites may write it. */
enum class PlayFormat(val label: String, val shape: DeckFormat, vararg otherNames: String) {
    STANDARD("Standard", DeckFormat.SIXTY),
    PIONEER("Pioneer", DeckFormat.SIXTY),
    MODERN("Modern", DeckFormat.SIXTY),
    LEGACY("Legacy", DeckFormat.SIXTY),
    VINTAGE("Vintage", DeckFormat.SIXTY),
    PAUPER("Pauper", DeckFormat.SIXTY),
    PREMODERN("Premodern", DeckFormat.SIXTY, "Pre-modern"),
    HISTORIC("Historic", DeckFormat.SIXTY),
    TIMELESS("Timeless", DeckFormat.SIXTY),
    PENNY("Penny Dreadful", DeckFormat.SIXTY, "Penny"),
    COMMANDER("Commander", DeckFormat.COMMANDER, "Commander / EDH", "EDH", "EDH / Commander"),
    DUEL("Duel Commander", DeckFormat.COMMANDER, "Duel"),
    PAUPER_COMMANDER("Pauper Commander", DeckFormat.COMMANDER, "Pauper EDH", "PDH"),
    OTHER("Other 60-card", DeckFormat.SIXTY, "Custom", "Other", "None");

    val siteNames: List<String> = listOf(label) + otherNames
}

enum class Visibility(val label: String) { PUBLIC("Public"), UNLISTED("Unlisted"), PRIVATE("Private") }

data class DeckCard(val name: String, val quantity: Int, val section: Section)

data class PlayerInfo(
    val firstName: String = "",
    val lastName: String = "",
    val playerId: String = "",
    val event: String = "",
    val location: String = "",
    val date: String = "",
    val designer: String = ""
) {
    /** The details that are the same at every event. Event, location and date are always typed fresh. */
    fun reusable() = PlayerInfo(firstName = firstName, lastName = lastName, playerId = playerId, designer = designer)

    /** Fills blanks from [saved], leaving anything already written for this deck alone. */
    fun filledFrom(saved: PlayerInfo) = copy(
        firstName = firstName.ifBlank { saved.firstName }, lastName = lastName.ifBlank { saved.lastName },
        playerId = playerId.ifBlank { saved.playerId }, designer = designer.ifBlank { saved.designer }
    )
}

data class Deck(
    val id: String,
    val name: String,
    val format: DeckFormat,
    val cards: List<DeckCard> = emptyList(),
    val info: PlayerInfo = PlayerInfo(),
    /** Unknown until asked for decks made before version 1.0.7. */
    val play: PlayFormat? = null,
    val visibility: Visibility? = null
) {
    fun inSection(s: Section) = cards.filter { it.section == s }.sortedBy { it.name.lowercase() }
    fun count(s: Section) = cards.filter { it.section == s }.sumOf { it.quantity }

    fun add(name: String, quantity: Int, section: Section): Deck {
        val at = cards.indexOfFirst { it.name == name && it.section == section }
        if (at < 0) return copy(cards = cards + DeckCard(name, quantity, section))
        return copy(cards = cards.toMutableList().also { it[at] = it[at].copy(quantity = it[at].quantity + quantity) })
    }

    fun setQuantity(card: DeckCard, quantity: Int): Deck = copy(
        cards = cards.mapNotNull {
            if (it.name == card.name && it.section == card.section) (if (quantity > 0) it.copy(quantity = quantity) else null) else it
        }
    )

    fun move(card: DeckCard, to: Section): Deck =
        if (card.section == to) this else setQuantity(card, 0).add(card.name, card.quantity, to)

    fun rename(card: DeckCard, newName: String): Deck =
        if (card.name == newName) this else setQuantity(card, 0).add(newName, card.quantity, card.section)

    /** Deck size and copy-count problems worth fixing before handing in a form. */
    fun problems(): List<String> {
        val out = ArrayList<String>()
        val main = count(Section.MAIN)
        val side = count(Section.SIDEBOARD)
        val limit = if (format == DeckFormat.COMMANDER) 1 else 4
        if (format == DeckFormat.SIXTY) {
            if (main < 60) out.add("Main deck has $main cards; it needs at least 60.")
            if (side > 15) out.add("Sideboard has $side cards; the limit is 15.")
            if (count(Section.COMMANDER) > 0) out.add("This is a 60-card deck but a card is marked as commander.")
        } else {
            val commanders = count(Section.COMMANDER)
            if (commanders == 0) out.add("No commander chosen.")
            if (commanders > 2) out.add("$commanders commanders chosen; the most you can have is 2.")
            if (main + commanders != 100) out.add("Deck has ${main + commanders} cards including the commander; it needs exactly 100.")
        }
        cards.groupBy { it.name }.forEach { (name, copies) ->
            val total = copies.sumOf { it.quantity }
            val allowed = if (isUnlimited(name)) Int.MAX_VALUE else SPECIAL_LIMITS[name] ?: limit
            if (total > allowed) out.add("$total copies of $name; the limit is $allowed.")
        }
        return out
    }

    companion object {
        val BASICS = setOf("Plains", "Island", "Swamp", "Mountain", "Forest", "Wastes")
        private val ANY_NUMBER = setOf(
            "Relentless Rats", "Shadowborn Apostle", "Rat Colony", "Persistent Petitioners", "Dragon's Approach",
            "Slime Against Humanity", "Templar Knight", "Hare Apparent", "Tempest Hawk", "Cid, Timeless Artificer"
        )
        private val SPECIAL_LIMITS = mapOf("Seven Dwarves" to 7, "Nazgûl" to 9)
        fun isBasic(name: String) = name in BASICS || (name.startsWith("Snow-Covered ") && name.removePrefix("Snow-Covered ") in BASICS)
        fun isUnlimited(name: String) = isBasic(name) || name in ANY_NUMBER
    }
}
