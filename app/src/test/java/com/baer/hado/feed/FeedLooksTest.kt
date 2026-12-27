package com.baer.hado.feed

import com.baer.hado.widget.MoneyView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The People and Money widgets' own settings: they leave out and reorder, and never undo what Money keeps back. */
class FeedLooksTest {

    private fun person(id: String, asks: List<AskLine> = emptyList(), know: List<String> = emptyList(), private: Int = 0) =
        TodayPerson(id = id, name = "Person $id", at = null, event = null, know = know, ask = asks, privateCount = private)

    private val busy = person(
        "1",
        asks = listOf(AskLine(AskKind.ASK, "ask one"), AskLine(AskKind.OWE, "owe one"), AskLine(AskKind.REPLY, "reply one")),
        know = listOf("know one", "know two"),
        private = 2
    )

    @Test
    fun `with nothing chosen People shows everything`() {
        val look = PeopleLook()
        val lines = look.lines(busy)
        assertEquals(busy.ask, lines.ask)
        assertEquals(busy.know, lines.know)
        assertEquals(2, lines.privateCount)
        assertEquals(0, lines.more)
        val all = listOf(busy, person("2"), person("3"))
        assertEquals(all to 0, look.people(all))
    }

    @Test
    fun `a kind of line that is switched off is left out`() {
        val lines = PeopleLook(owe = false, know = false, privateCount = false).lines(busy)
        assertEquals(listOf(AskKind.ASK, AskKind.REPLY), lines.ask.map { it.kind })
        assertTrue(lines.know.isEmpty())
        assertEquals(0, lines.privateCount)
        // Lines of a kind that is off are not counted as "more": the person chose not to see them.
        assertEquals(0, lines.more)
        assertTrue(PeopleLook(ask = false, owe = false, reply = false, know = false, privateCount = false).lines(busy).isEmpty)
    }

    @Test
    fun `lines per person keeps what to ask first and counts the rest`() {
        val two = PeopleLook(maxLines = 2).lines(busy)
        assertEquals(listOf("ask one", "owe one"), two.ask.map { it.text })
        assertTrue(two.know.isEmpty())
        assertEquals(3, two.more)
        assertFalse(two.isEmpty)

        val four = PeopleLook(maxLines = 4).lines(busy)
        assertEquals(3, four.ask.size)
        assertEquals(listOf("know one"), four.know)
        assertEquals(1, four.more)

        // A limit above what there is cuts nothing.
        assertEquals(0, PeopleLook(maxLines = 5).lines(busy).more)
        // The private count is one line of its own and is never cut by the limit.
        assertEquals(2, PeopleLook(maxLines = 1).lines(busy).privateCount)
    }

    @Test
    fun `people shown keeps the first ones and counts the rest`() {
        val all = (1..6).map { person("$it") }
        val (shown, more) = PeopleLook(maxPeople = 3).people(all)
        assertEquals(listOf("1", "2", "3"), shown.map { it.id })
        assertEquals(3, more)
        assertEquals(all to 0, PeopleLook(maxPeople = 6).people(all))
        assertEquals(all to 0, PeopleLook(maxPeople = 8).people(all))
    }

    @Test
    fun `Money's tabs follow the person's order and switches`() {
        val look = MoneyLook(order = listOf(MoneyPart.CARDS, MoneyPart.HOME), off = setOf(MoneyPart.PORTFOLIO))
        // Parts the saved order does not name come after it, in their usual order.
        assertEquals(listOf(MoneyPart.CARDS, MoneyPart.HOME, MoneyPart.WORTH, MoneyPart.PORTFOLIO), look.fullOrder)
        assertEquals(listOf(MoneyPart.CARDS, MoneyPart.HOME, MoneyPart.WORTH), look.tabs(emptySet()))
        assertEquals(listOf(MoneyView.CARDS, MoneyView.HOME, MoneyView.NET_WORTH), MoneyView.shown(emptySet(), look))
        // With nothing chosen the tabs are the usual four.
        assertEquals(MoneyPart.entries.toList(), MoneyLook().tabs(emptySet()))
    }

    @Test
    fun `no setting brings back a tab that Money keeps from a person`() {
        val viewer = setOf(MoneyPart.WORTH, MoneyPart.PORTFOLIO)
        val look = MoneyLook(order = listOf(MoneyPart.PORTFOLIO, MoneyPart.WORTH, MoneyPart.CARDS, MoneyPart.HOME), first = MoneyPart.PORTFOLIO)
        assertEquals(listOf(MoneyPart.CARDS, MoneyPart.HOME), look.tabs(viewer))
        assertEquals(MoneyView.CARDS, MoneyView.pick(null, hasHome = true, hidden = viewer, look = look))
        assertEquals(MoneyView.CARDS, MoneyView.pick("PORTFOLIO", hasHome = true, hidden = viewer, look = look))
        assertNull(MoneyView.pick(null, hasHome = true, hidden = MoneyPart.entries.toSet(), look = look))
    }

    @Test
    fun `switching every tab off shows them all, never an empty widget`() {
        val look = MoneyLook(off = MoneyPart.entries.toSet())
        assertEquals(MoneyPart.entries.toList(), look.tabs(emptySet()))
        assertEquals(listOf(MoneyPart.HOME, MoneyPart.CARDS), look.tabs(setOf(MoneyPart.WORTH, MoneyPart.PORTFOLIO)))
    }

    @Test
    fun `the first tab is the tapped one, then the chosen one, then the first in the list`() {
        val none = emptySet<MoneyPart>()
        val chosen = MoneyLook(first = MoneyPart.PORTFOLIO)
        assertEquals(MoneyView.PORTFOLIO, MoneyView.pick(null, hasHome = true, hidden = none, look = chosen))
        // A tap wins over the setting until the setting is changed again.
        assertEquals(MoneyView.CARDS, MoneyView.pick("CARDS", hasHome = true, hidden = none, look = chosen))
        // A first tab that is switched off is passed over.
        val offFirst = chosen.copy(off = setOf(MoneyPart.PORTFOLIO))
        assertEquals(MoneyView.HOME, MoneyView.pick(null, hasHome = true, hidden = none, look = offFirst))
        // A tap on a tab that was switched off since does not bring it back.
        assertEquals(MoneyView.HOME, MoneyView.pick("PORTFOLIO", hasHome = true, hidden = none, look = offFirst))
        // An own order: its first tab, whatever Money sends.
        val cardsFirst = MoneyLook(order = listOf(MoneyPart.CARDS, MoneyPart.HOME, MoneyPart.WORTH, MoneyPart.PORTFOLIO))
        assertEquals(MoneyView.CARDS, MoneyView.pick(null, hasHome = true, hidden = none, look = cardsFirst))
        // Nothing chosen: as before, Home once Money sends it, else Net worth.
        assertEquals(MoneyView.HOME, MoneyView.pick(null, hasHome = true, hidden = none, look = MoneyLook()))
        assertEquals(MoneyView.NET_WORTH, MoneyView.pick(null, hasHome = false, hidden = none, look = MoneyLook()))
    }

    @Test
    fun `moving a tab changes its place and stops at the ends`() {
        val look = MoneyLook()
        assertEquals(
            listOf(MoneyPart.HOME, MoneyPart.WORTH, MoneyPart.CARDS, MoneyPart.PORTFOLIO),
            look.moved(MoneyPart.CARDS, -1).fullOrder
        )
        assertEquals(look, look.moved(MoneyPart.HOME, -1))
        assertEquals(look, look.moved(MoneyPart.CARDS, 1))
        assertEquals(MoneyPart.WORTH, look.moved(MoneyPart.HOME, 1).fullOrder.first())
    }

    @Test
    fun `Coming up looks only as far ahead as chosen`() {
        val today = LocalDate.of(2026, 12, 26)
        fun row(days: Long) = HomeRow(on = today.plusDays(days), label = "Sample $days", amount = -100, balance = null, transfer = false, estimate = false)
        val rows = listOf(row(0), row(3), row(7), row(8), row(40))
        assertEquals(rows, MoneyLook().coming(rows, today))
        assertEquals(listOf("Sample 0", "Sample 3", "Sample 7"), MoneyLook(comingDays = 7).coming(rows, today).map { it.label })
        assertEquals(4, MoneyLook(comingDays = 14).coming(rows, today).size)
    }
}
