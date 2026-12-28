package com.tbirdind.dekt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val index = NameIndex(
        listOf(
            "Lightning Bolt", "Lightning Strike", "Counterspell", "Island", "Forest", "Mountain", "Opt", "Vigilance",
            "Fire // Ice", "Jötun Grunt", "Æther Vial", "Krenko, Mob Boss", "Llanowar Elves", "Land Tax", "Creature Bond",
            "Serra Angel", "Sol Ring", "Snapcaster Mage", "Island Sanctuary", "Brainstorm", "Circle of Protection: Red"
        )
    )
    private val detector = CardDetector(index)
    private fun line(t: String, x: Int, y: Int, h: Int = 30, w: Int = t.length * 15) = TextLine(t, x, y, x + w, y + h)
    private fun names(vararg l: TextLine) = detector.detect(l.toList()).map { it.name }

    @Test fun matchesNamesDespiteMisreads() {
        assertEquals("Lightning Bolt", index.match("Lightnlng Bo1t")?.name)
        assertEquals("Counterspell", index.match("C0unterspell")?.name)
        assertEquals("Jötun Grunt", index.match("Jotun Grunt")?.name)
        assertEquals("Æther Vial", index.match("Aether Vial")?.name)
        assertEquals("Fire // Ice", index.match("Fire")?.name)
        assertEquals("Krenko, Mob Boss", index.match("Krenko Mob Boss")?.name)
        assertNull(index.match("Opf"))
        assertNull(index.match("Wizards of the Coast"))
    }

    @Test fun readsOneFullCard() {
        assertEquals(
            listOf("Serra Angel"),
            names(
                line("Serra Angel 3", 100, 100), line("Creature — Angel", 100, 600), line("Flying", 100, 680),
                line("Vigilance", 100, 720), line("Born with wings of light.", 100, 790), line("—Serra", 100, 820), line("4/4", 500, 860)
            )
        )
    }

    @Test fun basicLandCountsOnce() = assertEquals(listOf("Forest"), names(line("Forest", 100, 100), line("Basic Land — Forest", 100, 600)))

    @Test fun cardsThatStartWithATypeWordStillCount() =
        assertEquals(listOf("Land Tax", "Creature Bond"), names(line("Land Tax", 0, 0), line("Creature Bond", 0, 400)))

    @Test fun overlappingCopiesAreCountedSeparately() {
        val found = detector.detect(listOf(line("Lightning Bolt R", 0, 0), line("Lightning Bolt R", 5, 70), line("Lightning Bolt", 2, 140), line("Island", 0, 210)))
        assertEquals(listOf(ScannedCard("Lightning Bolt", 3, false), ScannedCard("Island", 1, false)), CardDetector.tally(found))
    }

    @Test fun sameTitleSeenInTwoTilesCountsOnce() =
        assertEquals(listOf("Island Sanctuary"), names(line("Island Sanctuary", 0, 100), line("Island", 2, 103)))

    @Test fun sideBySideCardsReadAsOneLine() =
        assertEquals(setOf("Lightning Bolt", "Counterspell"), names(line("Lightning Bolt Counterspell", 0, 0)).toSet())

    @Test fun nextBinderRowIsNotMistakenForRulesText() =
        assertEquals(listOf("Sol Ring", "Brainstorm"), names(line("Sol Ring", 0, 0), line("Artifact", 0, 450), line("Brainstorm", 0, 830)))

    @Test fun suggestions() {
        assertEquals("Lightning Bolt", index.suggest("light")[0])
        assertTrue(index.suggest("x").isEmpty())
    }

    private val sixty = Deck("1", "Izzet/Burn", DeckFormat.SIXTY)
        .add("Lightning Bolt", 4, Section.MAIN).add("Island", 56, Section.MAIN).add("Counterspell", 2, Section.SIDEBOARD)

    @Test fun exports() {
        assertEquals("56 Island\n4 Lightning Bolt\n\nSIDEBOARD:\n2 Counterspell\n", DeckExport.moxfield(sixty))
        assertEquals("56x Island\n4x Lightning Bolt\n2x Counterspell [Sideboard]\n", DeckExport.archidekt(sixty))
        val edh = Deck("2", "Goblins", DeckFormat.COMMANDER).add("Mountain", 99, Section.MAIN).add("Krenko, Mob Boss", 1, Section.COMMANDER)
        assertEquals("1 Krenko, Mob Boss\n\n99 Mountain\n", DeckExport.moxfield(edh))
        assertEquals("1x Krenko, Mob Boss [Commander{top}]\n99x Mountain\n", DeckExport.archidekt(edh))
        assertTrue(edh.problems().isEmpty())
        assertEquals("Izzet-Burn-moxfield.txt", DeckExport.fileName(sixty, "moxfield.txt"))
    }

    @Test fun plainTextExport() = assertEquals("Deck\n56 Island\n4 Lightning Bolt\n\nSideboard\n2 Counterspell\n", DeckExport.plainText(sixty))

    @Test fun mtgoExports() {
        val deck = Deck("9", "Odds & Ends", DeckFormat.COMMANDER)
            .add("Fire // Ice", 1, Section.MAIN).add("Bonecrusher Giant // Stomp", 1, Section.MAIN)
            .add("Dragon's Approach", 2, Section.MAIN).add("Paper Only", 1, Section.MAIN).add("Krenko, Mob Boss", 1, Section.COMMANDER)
        val known = mapOf(
            "Fire // Ice" to MtgoCard(11, true), "Bonecrusher Giant // Stomp" to MtgoCard(12, false),
            "Dragon's Approach" to MtgoCard(13, false), "Krenko, Mob Boss" to MtgoCard(14, false)
        )
        assertEquals(
            "1 Bonecrusher Giant\r\n2 Dragon's Approach\r\n1 Fire/Ice\r\n1 Paper Only\r\n\r\n1 Krenko, Mob Boss\r\n",
            DeckExport.mtgoText(deck, known)
        )
        val dek = DeckExport.mtgoDek(deck, known)
        assertTrue("""<Cards CatID="11" Quantity="1" Sideboard="false" Name="Fire/Ice" Annotation="0" />""" in dek)
        assertTrue("""<Cards CatID="14" Quantity="1" Sideboard="true" Name="Krenko, Mob Boss" Annotation="0" />""" in dek)
        assertEquals(listOf("Paper Only"), DeckExport.notOnMtgo(deck, known))
        val xml = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(dek.byteInputStream())
        val cards = xml.getElementsByTagName("Cards")
        assertEquals(4, cards.length)
        assertEquals("Dragon's Approach", cards.item(1).attributes.getNamedItem("Name").nodeValue)
    }

    @Test fun mtgoSearchesStayUnderTheLimit() {
        val names = (1..100).map { "A Fairly Long Card Name Number $it" }
        val searches = DeckExport.mtgoSearches(names)
        assertTrue(searches.size > 1 && searches.all { it.length <= 1000 })
        names.forEach { n -> assertEquals(1, searches.count { "!\"$n\"" in it }) }
        assertTrue(DeckExport.mtgoSearches(emptyList()).isEmpty())
    }

    @Test fun deckRules() {
        assertTrue(sixty.problems().isEmpty())
        assertEquals(1, sixty.add("Lightning Bolt", 1, Section.SIDEBOARD).problems().size)
        assertEquals(1, sixty.setQuantity(sixty.cards[1], 10).problems().size)
    }

    @Test fun editing() {
        val moved = sixty.move(sixty.cards[0], Section.SIDEBOARD)
        assertEquals(4 + 2, moved.count(Section.SIDEBOARD))
        val merged = sixty.rename(sixty.cards[0], "Island")
        assertEquals(60, merged.cards.first { it.name == "Island" }.quantity)
        assertEquals(sixty, sixty.rename(sixty.cards[0], "Lightning Bolt"))
    }

    @Test fun officialSheetHoldsEveryCardWithBasicsOnTheRight() {
        val layout = FormLayout { t, s, _ -> t.length * s * 0.5f }
        var deck = Deck("5", "Big", DeckFormat.SIXTY).add("Forest", 20, Section.MAIN)
        for (i in 1..45) deck = deck.add("Card $i", 1, Section.MAIN)
        for (i in 1..15) deck = deck.add("Side $i", 1, Section.SIDEBOARD)
        val pages = layout.pages(deck, official = true)
        assertEquals(2, pages.size)
        val texts = pages.flatten().filterIsInstance<Mark.Text>()
        deck.cards.forEach { c -> assertEquals(1, texts.count { it.text == c.name }) }
        val small = layout.pages(sixty, official = true).single().filterIsInstance<Mark.Text>()
        assertTrue(small.first { it.text == "Island" }.x > 343f)
        assertTrue(small.first { it.text == "Lightning Bolt" }.x < 343f)
    }

    @Test fun formsHoldEveryCard() {
        val layout = FormLayout { t, s, _ -> t.length * s * 0.5f }
        var big = Deck("3", "Big", DeckFormat.SIXTY)
        for (i in 1..60) big = big.add("Card $i", 1, Section.MAIN)
        val pages = layout.pages(big)
        assertEquals(2, pages.size)
        val printed = pages.flatten().filterIsInstance<Mark.Text>().map { it.text }
        for (i in 1..60) assertEquals(1, printed.count { it == "Card $i" })
        pages.flatten().forEach { m ->
            if (m is Mark.Text) assertTrue(m.y in 0f..770f && m.x in 0f..612f)
            if (m is Mark.Line) assertTrue(m.y1 < 770f && m.x2 <= 572.5f)
        }
        assertNotNull(layout.pages(Deck("4", "", DeckFormat.COMMANDER)).single())
    }
}
