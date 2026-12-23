package com.baer.hado.widget

import com.baer.hado.almondia.Agenda
import com.baer.hado.almondia.AgendaGroup
import com.baer.hado.almondia.AgendaSection
import com.baer.hado.almondia.Fixtures
import com.baer.hado.almondia.ListInput
import com.baer.hado.almondia.TaskFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RowBudgetTest {

    /** Fixtures.CLOCK is Wed 2026-12-09: [overdue] items due Dec 1, [today] today, [week] Dec 12, [later] from Dec 20 on, [none] undated. */
    private fun agenda(overdue: Int = 0, today: Int = 0, tomorrow: Int = 0, week: Int = 0, later: Int = 0, none: Int = 0): List<AgendaSection> {
        val items = (1..overdue).map { Fixtures.item("o$it", due = "2026-12-01") } +
            (1..today).map { Fixtures.item("t$it", due = "2026-12-09") } +
            (1..tomorrow).map { Fixtures.item("m$it", due = "2026-12-10") } +
            (1..week).map { Fixtures.item("w$it", due = "2026-12-12") } +
            (1..later).map { Fixtures.item("l%03d".format(it), due = "2026-12-20") } +
            (1..none).map { Fixtures.item("n$it") }
        return Agenda.build(listOf(ListInput("todo.home", "Home", items)), TaskFilter(), null, Fixtures.CLOCK)
    }

    private fun shown(limited: List<LimitedSection>, group: AgendaGroup) =
        limited.firstOrNull { it.section.group == group }?.section?.tasks?.size ?: 0

    private fun hidden(limited: List<LimitedSection>, group: AgendaGroup) =
        limited.firstOrNull { it.section.group == group }?.hidden ?: 0

    // How many items fit

    @Test
    fun itemLimitKeepsAnUpdateNearTheTarget() {
        // Measured: about 3 KB per row plus about 1.8 KB per tappable part.
        val checkboxOnly = RowBudget.maxItems(checkboxOnly = true, showDescription = false, byList = false, groups = 6)
        val rowToggles = RowBudget.maxItems(checkboxOnly = false, showDescription = false, byList = false, groups = 6)
        assertTrue("checkbox only: $checkboxOnly", checkboxOnly in 35..45)
        assertTrue("row toggles: $rowToggles", rowToggles in 50..60)
        assertTrue(checkboxOnly * (3_000 + 2 * 1_800) < RowBudget.TARGET_BYTES)
        assertTrue(rowToggles * (3_000 + 1_800) < RowBudget.TARGET_BYTES)
    }

    @Test
    fun notesAndManyListHeadersLeaveFewerItems() {
        val plain = RowBudget.maxItems(checkboxOnly = true, showDescription = false, byList = true, groups = 3)
        val withNotes = RowBudget.maxItems(checkboxOnly = true, showDescription = true, byList = true, groups = 3)
        val manyLists = RowBudget.maxItems(checkboxOnly = true, showDescription = false, byList = true, groups = 11)
        assertTrue(withNotes < plain)
        assertTrue(manyLists < plain)
    }

    @Test
    fun itemLimitStaysWithinItsBounds() {
        assertEquals(RowBudget.MIN_ITEMS, RowBudget.maxItems(true, true, true, groups = 500))
        assertEquals(RowBudget.MIN_ITEMS, RowBudget.maxItems(true, false, false, groups = 6, learnedLimit = 1))
        val model = RowBudget.maxItems(true, false, false, groups = 6)
        assertEquals(model, RowBudget.maxItems(true, false, false, groups = 6, learnedLimit = 999))
        assertEquals(20, RowBudget.maxItems(true, false, false, groups = 6, learnedLimit = 20))
    }

    // Redraw after a too-large update

    @Test
    fun tooLargeUpdateShrinksInProportion() {
        // 100 items took 900 KB: about a third fits the 300 KB target.
        assertEquals(33, RowBudget.shrunkLimit(shownItems = 100, bytes = 900_000))
        assertEquals(RowBudget.MIN_ITEMS, RowBudget.shrunkLimit(shownItems = 40, bytes = 5_000_000))
    }

    @Test
    fun nothingToShrinkWhenAlreadyAtTheMinimumOrNotMeasured() {
        assertNull(RowBudget.shrunkLimit(shownItems = RowBudget.MIN_ITEMS, bytes = 900_000))
        assertNull(RowBudget.shrunkLimit(shownItems = 50, bytes = 0))
        assertNull(RowBudget.shrunkLimit(shownItems = 50, bytes = 200_000))
    }

    // By list: fair shares

    @Test
    fun shortListsKeepEverythingAndLongOnesShareTheRest() {
        assertEquals(listOf(2, 19, 19), RowBudget.fairShare(listOf(2, 37, 28), 40))
        assertEquals(listOf(7, 21, 2, 8), RowBudget.fairShare(listOf(7, 21, 2, 8), 40))
        assertEquals(listOf(0, 5, 0), RowBudget.fairShare(listOf(0, 9, 0), 5))
    }

    @Test
    fun sharesNeverExceedTheBudgetOrAList() {
        val counts = listOf(7, 21, 2, 8, 2, 28, 37, 4, 0, 3, 5)
        for (budget in listOf(0, 1, 5, 11, 40, 55, 116, 117, 500)) {
            val shares = RowBudget.fairShare(counts, budget)
            assertEquals(counts.size, shares.size)
            assertEquals("budget $budget", minOf(budget, counts.sum()), shares.sum())
            shares.forEachIndexed { i, share -> assertTrue(share in 0..counts[i]) }
        }
    }

    @Test
    fun aSmallBudgetStillGivesTheFirstListsOneEach() {
        assertEquals(listOf(1, 1, 1, 0, 0), RowBudget.fairShare(listOf(5, 5, 5, 5, 5), 3))
    }

    // Agenda: soonest first, undated not forgotten

    @Test
    fun agendaWithinTheLimitIsUntouched() {
        val sections = agenda(overdue = 2, today = 3, later = 5, none = 4)
        val limited = RowBudget.limitAgenda(sections, 40)
        assertEquals(sections, limited.map { it.section })
        assertTrue(limited.all { it.hidden == 0 })
    }

    @Test
    fun longLaterGroupIsCutAndUndatedItemsKeepAShare() {
        // 115 items like a real household: 8 overdue, 4 today, 2 tomorrow, 6 this week, 80 later, 15 undated.
        val limited = RowBudget.limitAgenda(agenda(overdue = 8, today = 4, tomorrow = 2, week = 6, later = 80, none = 15), 40)
        assertEquals(8, shown(limited, AgendaGroup.OVERDUE))
        assertEquals(4, shown(limited, AgendaGroup.TODAY))
        assertEquals(2, shown(limited, AgendaGroup.TOMORROW))
        assertEquals(6, shown(limited, AgendaGroup.THIS_WEEK))
        // 20 left: a quarter (5) for No date, 15 for Later.
        assertEquals(5, shown(limited, AgendaGroup.NO_DATE))
        assertEquals(15, shown(limited, AgendaGroup.LATER))
        assertEquals(65, hidden(limited, AgendaGroup.LATER))
        assertEquals(10, hidden(limited, AgendaGroup.NO_DATE))
        assertEquals(40, limited.sumOf { it.section.tasks.size })
        assertEquals(115, limited.sumOf { it.section.tasks.size + it.hidden })
    }

    @Test
    fun laterKeepsItsSoonestItems() {
        val limited = RowBudget.limitAgenda(agenda(later = 30), 12)
        val later = limited.first { it.section.group == AgendaGroup.LATER }
        assertEquals((1..12).map { "l%03d".format(it) }, later.section.tasks.map { it.uid })
        assertEquals(18, later.hidden)
    }

    @Test
    fun whatLaterDoesNotNeedGoesBackToUndated() {
        val limited = RowBudget.limitAgenda(agenda(today = 2, later = 3, none = 30), 20)
        assertEquals(3, shown(limited, AgendaGroup.LATER))
        assertEquals(15, shown(limited, AgendaGroup.NO_DATE))
        assertEquals(15, hidden(limited, AgendaGroup.NO_DATE))
    }

    @Test
    fun veryLongOverdueGroupIsCutToo() {
        val limited = RowBudget.limitAgenda(agenda(overdue = 60, today = 5, none = 5), 40)
        assertEquals(40, shown(limited, AgendaGroup.OVERDUE))
        assertEquals(20, hidden(limited, AgendaGroup.OVERDUE))
        assertEquals(0, shown(limited, AgendaGroup.TODAY))
        assertEquals(5, hidden(limited, AgendaGroup.TODAY))
        assertEquals(5, hidden(limited, AgendaGroup.NO_DATE))
    }

    @Test
    fun groupOrderIsKept() {
        val sections = agenda(overdue = 1, today = 1, tomorrow = 1, week = 1, later = 50, none = 50)
        assertEquals(sections.map { it.group }, RowBudget.limitAgenda(sections, 12).map { it.section.group })
    }
}
