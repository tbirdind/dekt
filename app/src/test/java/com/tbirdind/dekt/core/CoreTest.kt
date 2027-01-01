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
            "Serra Angel", "Sol Ring", "Snapcaster Mage", "Island Sanctuary", "Hallowed Fountain", "Path to Exile", "Brainstorm", "Circle of Protection: Red"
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
        assertEquals(listOf("Island Sanctuary"), names(line("Island Sanctuary", 0, 100), line("Island", 2, 103).copy(pass = 1)))

    @Test fun sideBySideCardsReadAsOneLine() =
        assertEquals(setOf("Lightning Bolt", "Counterspell"), names(line("Lightning Bolt Counterspell", 0, 0)).toSet())

    @Test fun nextBinderRowIsNotMistakenForRulesText() =
        assertEquals(listOf("Sol Ring", "Brainstorm"), names(line("Sol Ring", 0, 0), line("Artifact", 0, 450), line("Brainstorm", 0, 830)))

    @Test fun tightTiltedStackKeepsEveryCopy() {
        // Tilted lines have boxes far taller than their letters, so neighboring boxes overlap.
        fun copy(i: Int, pass: Int) = TextLine("Path to Exile", 0, i * 34 + pass * 3, 300, i * 34 + 60 + pass * 3, height = 25, pass = pass)
        val found = detector.detect((0..3).map { copy(it, 0) } + (0..3).map { copy(it, 1) } + (1..2).map { copy(it, 2) })
        assertEquals(listOf(ScannedCard("Path to Exile", 4, false)), CardDetector.tally(found))
    }

    @Test fun wholeRowReadAsOneLine() {
        assertEquals(
            listOf("Path to Exile", "Hallowed Fountain", "Hallowed Fountain", "Path to Exile"),
            names(line("Path to Exile W Hallowed Fountain Hallowed Fountain Path to Exile @", 0, 0))
        )
        assertTrue(names(line("Path to Exile targets the creature", 0, 0)).isEmpty())
    }

    @Test fun rowReadTogetherAndApartIsCountedOnce() {
        val whole = line("Path to Exile Hallowed Fountain", 0, 0)
        val apart = listOf(TextLine("Path to Exile", 0, 1, 190, 31, pass = 1), TextLine("Hallowed Fountain", 212, 1, 465, 31, pass = 1))
        assertEquals(2, detector.detect(listOf(whole) + apart).size)
        assertEquals(2, detector.detect(listOf(whole, apart[0])).size)
    }

    @Test fun wideGapsSeparateCards() {
        val words = listOf(TextWord("Sol", 0, 0, 40, 30), TextWord("Ring", 50, 0, 100, 30), TextWord("Opt", 400, 0, 440, 30))
        assertEquals(listOf("Sol Ring", "Opt"), names(TextLine("Sol Ring Opt", 0, 0, 440, 30, words = words)))
    }

    @Test fun partlyHiddenCopiesAreRecoveredButFlagged() {
        val cards = CardDetector.tally(detector.detect(listOf(line("Hallowed Fountain", 0, 0), line("Hallowed Fou", 0, 60), line("Hollcwed Fcuntoin", 0, 120), line("Draw two cards", 0, 200))))
        assertEquals(listOf(ScannedCard("Hallowed Fountain", 3, true)), cards)
    }

    private fun pile(names: List<String>, x: Int, y: Int, columns: Int, stack: Int = 4) =
        names.mapIndexed { i, n -> line(n, x + (i / stack % columns) * 640, y + (i / stack / columns) * 1100 + (i % stack) * 60) }

    @Test fun sideboardSetApartIsRecognized() {
        val main = List(60) { listOf("Path to Exile", "Hallowed Fountain", "Counterspell")[it / 4 % 3] }
        val side = List(15) { "Sol Ring" }
        val below = detector.read(pile(main, 0, 0, 5) + pile(side, 0, 4000, 5))
        assertEquals(75, below.cards.size)
        assertEquals(15, PileSplitter.sideboard(below).size)
        val beside = detector.read(pile(main, 0, 0, 5) + pile(side, 3900, 0, 2))
        val cards = CardDetector.tally(beside.cards, PileSplitter.sideboard(beside))
        assertEquals(15, cards.filter { it.section == Section.SIDEBOARD }.sumOf { it.quantity })
        assertTrue(PileSplitter.sideboard(detector.read(pile(main + side, 0, 0, 5))).isEmpty())
        // A pile whose titles couldn't be named isn't an empty space.
        val missed = pile(main, 0, 0, 5) + (0..3).map { line("Xqzzv Bwkkt", 3200, it * 1100) } + pile(side, 3840, 0, 1)
        assertTrue(PileSplitter.sideboard(detector.read(missed)).isEmpty())
    }

    @Test fun liveScanAddsEachCardOnce() {
        val live = LiveScan()
        var t = 0L
        fun show(name: String?, frames: Int) = (1..frames).mapNotNull { t += 200; live.see(name, t) }
        assertEquals(listOf("Opt"), show("Opt", 20))
        assertEquals(listOf("Sol Ring"), show("Sol Ring", 5))
        assertEquals(listOf("Opt"), show("Opt", 5))
        show(null, 6)
        assertEquals(listOf("Opt"), show("Opt", 5))
        assertTrue(show("Island", 2).isEmpty())
    }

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

    @Test fun meleeExport() {
        assertEquals("Main Deck\n56 Island\n4 Lightning Bolt\n\nSideboard\n2 Counterspell\n", DeckExport.melee(sixty))
        val duel = Deck("8", "Duel", DeckFormat.COMMANDER).add("Fire // Ice", 1, Section.MAIN).add("Krenko, Mob Boss", 1, Section.COMMANDER)
        assertEquals("Commander\n1 Krenko, Mob Boss\n\nMain Deck\n1 Fire\n", DeckExport.melee(duel))
    }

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

    @Test fun formatNamesAreUnambiguous() {
        val names = PlayFormat.entries.flatMap { f -> f.siteNames.map { it.lowercase() } }
        assertEquals(names.size, names.toSet().size)
        assertEquals(DeckFormat.COMMANDER, PlayFormat.DUEL.shape)
    }

    @Test fun savedDetailsFillOnlyBlanks() {
        val me = PlayerInfo("Sam", "Rivera", "123", "FNM", "Corner Games", "Dec 28", "Sam Rivera")
        assertEquals(PlayerInfo("Sam", "Rivera", "123", designer = "Sam Rivera"), PlayerInfo().filledFrom(me))
        assertEquals("Kai", PlayerInfo(designer = "Kai", event = "RCQ").filledFrom(me).designer)
        assertEquals("RCQ", PlayerInfo(event = "RCQ").filledFrom(me).event)
        assertEquals("", me.reusable().location)
    }

    @Test fun dictation() {
        assertEquals("Sam McDonald", Dictation.title(listOf("sam McDonald.", "Sam Mac")))
        assertEquals("", Dictation.title(listOf(" ", "")))
        assertEquals("1240589", Dictation.id(listOf("one two 4 0 five 89")))
        assertEquals("Path to Exile", Dictation.card(listOf("path 2 exile"), index))
        assertEquals("Hallowed Fountain", Dictation.card(listOf("hollow mountain", "hallowed fountain"), index))
        assertEquals("Krenko, Mob Boss", Dictation.card(listOf("crank omar boss", "krenko mob boss"), index))
        assertEquals("something else", Dictation.card(listOf("something else"), index))
        assertEquals("sol ring", Dictation.card(listOf("sol ring"), null))
    }

    private fun spoken(vararg guesses: String) = SpokenForms.registration.read(guesses.toList())

    @Test fun oneMicFillsTheWholeForm() {
        val all = spoken("my first name is sam and my last name is rivera player ID one two three event friday night magic location corner games date december 28th deck designer sam rivera done")
        assertEquals(
            mapOf(
                FormBox.FIRST to "sam", FormBox.LAST to "rivera", FormBox.PLAYER_ID to "one two three", FormBox.EVENT to "friday night magic",
                FormBox.LOCATION to "corner games", FormBox.DATE to "december 28th", FormBox.DESIGNER to "sam rivera"
            ), all.values
        )
        assertTrue(all.done)
        assertEquals(mapOf(FormBox.FIRST to "Sam", FormBox.LAST to "Rivera"), spoken("First name: Sam, Last name: Rivera.").values)
    }

    @Test fun boxNamesInsideAnswers() {
        assertEquals(mapOf(FormBox.EVENT to "RCQ main event", FormBox.LOCATION to "Vegas"), spoken("event RCQ main event location Vegas").values)
        assertEquals(mapOf(FormBox.EVENT to "Store Championship"), spoken("event name Store Championship").values)
        assertEquals(mapOf(FormBox.LAST to "Rivera"), spoken("first name last name Rivera").values)
        assertEquals(mapOf(FormBox.FIRST to "Sam", FormBox.LOCATION to "Vegas"), spoken("first name Sam event location Vegas").values)
        assertEquals("Samuel", spoken("first name Sam first name Samuel").values[FormBox.FIRST])
        assertEquals(mapOf(FormBox.LOCATION to "The Game Den"), spoken("location The Game Den").values)
    }

    @Test fun speechWithoutABox() {
        assertEquals(Heard<FormBox>(emptyMap(), "Rivera", false), spoken("Rivera"))
        assertEquals(Heard<FormBox>(emptyMap(), "", true), spoken("I'm done"))
        assertEquals(Heard<FormBox>(emptyMap(), "", false), spoken())
        assertEquals(mapOf(FormBox.LAST to "Rivera"), spoken("lost name Rivera", "last name Rivera").values)
    }

    @Test fun spokenDeckDetails() {
        val heard = SpokenForms.deck.read(listOf("name izzet tempo format duel commander visibility on listed"))
        assertEquals("izzet tempo", heard.values[DeckBox.NAME])
        assertEquals(PlayFormat.DUEL, SpokenForms.format(heard.values.getValue(DeckBox.FORMAT)))
        assertEquals(Visibility.UNLISTED, SpokenForms.visibility(heard.values.getValue(DeckBox.VISIBILITY)))
        assertEquals(PlayFormat.PREMODERN, SpokenForms.format("pre modern"))
        assertEquals(PlayFormat.MODERN, SpokenForms.format("modern"))
        assertNull(SpokenForms.format("banana"))
    }

    @Test fun weeklyCheck() {
        val day = 24 * 60 * 60 * 1000L
        val now = 1_800_000_000_000L
        assertTrue(AppVersion.checkIsDue(0, now))
        assertTrue(AppVersion.checkIsDue(now - 7 * day, now))
        assertTrue(!AppVersion.checkIsDue(now - 6 * day, now))
        assertTrue(!AppVersion.checkIsDue(now, now))
        assertTrue(AppVersion.checkIsDue(now + day, now))
    }

    @Test fun newerVersions() {
        assertTrue(AppVersion.isNewer("v1.0.17", "1.0.16"))
        assertTrue(AppVersion.isNewer("v1.0.10", "1.0.9"))
        assertTrue(AppVersion.isNewer("v1.1", "1.0.99"))
        for (old in listOf("v1.0.16", "v1.0.9", "v1.0", "beta", "")) assertTrue(!AppVersion.isNewer(old, "1.0.16"))
        assertTrue(!AppVersion.isNewer("v1.0.17", ""))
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
