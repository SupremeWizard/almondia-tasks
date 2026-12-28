package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class WidgetFilterTest {
    private val now = LocalDateTime.now(Fixtures.CLOCK)
    private val all = listOf("todo.home", "todo.groceries", "todo.lab")

    private val items = listOf(
        Fixtures.item("late", due = "2026-12-08"),
        Fixtures.item("late-today", due = "2026-12-09T08:00:00-08:00"),
        Fixtures.item("today", due = "2026-12-09"),
        Fixtures.item("tomorrow", due = "2026-12-10"),
        Fixtures.item("undated"),
        Fixtures.item("done", due = "2026-12-09", completed = true)
    )

    private fun sections() = Agenda.build(listOf(ListInput("todo.home", "Home", items)), TaskFilter(), null, Fixtures.CLOCK)

    private fun inSections(quick: QuickFilter?) =
        WidgetFilter(quick).sections(sections()).flatMap { it.tasks }.map { it.uid }.toSet()

    private fun inLists(quick: QuickFilter) =
        items.filter { quick.keeps(ParsedTask.from("todo.home", "Home", it, Fixtures.CLOCK.zone), now) }.map { it.uid }.toSet()

    @Test
    fun eachCounterShowsExactlyWhatItCounts() {
        val counts = HeaderCounts.from(sections())
        assertEquals(setOf("late", "late-today"), inSections(QuickFilter.OVERDUE))
        assertEquals(setOf("today"), inSections(QuickFilter.TODAY))
        assertEquals(setOf("late", "late-today", "today", "tomorrow", "undated"), inSections(QuickFilter.OPEN))
        assertEquals(counts.overdue, inSections(QuickFilter.OVERDUE).size)
        assertEquals(counts.today, inSections(QuickFilter.TODAY).size)
        assertEquals(counts.open, inSections(QuickFilter.OPEN).size)
    }

    @Test
    fun bothLayoutsKeepTheSameItems() {
        QuickFilter.entries.forEach { assertEquals(it.name, inSections(it), inLists(it)) }
    }

    @Test
    fun tappingTheSameCounterAgainTurnsItOff() {
        val overdue = WidgetFilter().tapped(QuickFilter.OVERDUE)
        assertEquals(QuickFilter.OVERDUE, overdue.quick)
        assertEquals(QuickFilter.TODAY, overdue.tapped(QuickFilter.TODAY).quick)
        assertNull(overdue.tapped(QuickFilter.OVERDUE).quick)
        assertFalse(overdue.tapped(QuickFilter.OVERDUE).isOn)
    }

    @Test
    fun aCounterLeavesTheCategoriesAndTheOtherWayRound() {
        val both = WidgetFilter().toggled("todo.lab", all).tapped(QuickFilter.TODAY)
        assertEquals(WidgetFilter(QuickFilter.TODAY, setOf("todo.lab")), both)
        assertEquals(setOf("todo.lab"), both.tapped(QuickFilter.TODAY).lists)
        assertEquals(QuickFilter.TODAY, both.toggled("todo.lab", all).quick)
    }

    @Test
    fun categoriesTickAndUntick() {
        val two = WidgetFilter().toggled("todo.home", all).toggled("todo.lab", all)
        assertEquals(setOf("todo.home", "todo.lab"), two.lists)
        assertEquals(listOf("todo.home", "todo.lab"), two.categories(all) { it })
        assertEquals(setOf("todo.lab"), two.toggled("todo.home", all).lists)
        assertEquals(all, WidgetFilter().categories(all) { it })
    }

    @Test
    fun everyCategoryIsTheSameAsNone() {
        val every = all.fold(WidgetFilter()) { filter, id -> filter.toggled(id, all) }
        assertFalse(every.isOn)
    }

    @Test
    fun aCategoryTheWidgetNoLongerShowsDoesNotEmptyIt() {
        assertFalse(WidgetFilter(lists = setOf("todo.gone")).within(all).isOn)
        assertEquals(setOf("todo.lab"), WidgetFilter(lists = setOf("todo.gone", "todo.lab")).within(all).lists)
        assertFalse(WidgetFilter(lists = setOf("todo.lab")).within(emptyList()).isOn)
    }

    @Test
    fun anUnknownSavedCounterIsNone() {
        assertNull(QuickFilter.parse(null))
        assertNull(QuickFilter.parse("LATER"))
        QuickFilter.entries.forEach { assertEquals(it, QuickFilter.parse(it.name)) }
        assertTrue(WidgetFilter(QuickFilter.OPEN).isOn)
    }
}
