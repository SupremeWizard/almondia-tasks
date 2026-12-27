package com.baer.hado.widget

import com.baer.hado.almondia.AgendaGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class DueLabelsTest {

    private val today = LocalDate.of(2026, 12, 26)

    private val words = object : DueWords {
        override fun daysAgo(days: Long) = "${days}d ago"
        override val yesterday = "Yesterday"
        override val today = "Today"
        override val tomorrow = "Tomorrow"
        override fun todayAt(time: String) = "Today $time"
        override fun tomorrowAt(time: String) = "Tomorrow $time"
        override fun inDays(days: Long) = "In ${days}d"
    }

    private fun label(
        date: LocalDate? = null,
        time: LocalDateTime? = null,
        overdue: Boolean = false,
        section: AgendaGroup? = null
    ) = DueLabels.of(
        today, date, time, overdue, section,
        clock = { "%d:%02d".format(it.hour, it.minute) },
        shortDate = { "${it.monthValue}/${it.dayOfMonth}" },
        words = words
    )

    @Test
    fun `no due date says nothing`() {
        assertNull(label())
    }

    @Test
    fun `a late item is a red pill with how late it is`() {
        assertEquals(DueLabel(DueKind.LATE, "2d ago"), label(date = today.minusDays(2), overdue = true, section = AgendaGroup.OVERDUE))
        assertEquals(DueLabel(DueKind.LATE, "Yesterday"), label(date = today.minusDays(1), overdue = true))
    }

    @Test
    fun `a time earlier today that has passed keeps its day under Overdue`() {
        val at = today.atTime(9, 0)
        assertEquals(DueLabel(DueKind.LATE, "Today 9:00"), label(time = at, overdue = true, section = AgendaGroup.OVERDUE))
    }

    @Test
    fun `under Today a row does not repeat the day`() {
        assertNull(label(date = today, section = AgendaGroup.TODAY))
        assertEquals(DueLabel(DueKind.TIME, "15:30"), label(time = today.atTime(15, 30), section = AgendaGroup.TODAY))
    }

    @Test
    fun `under Tomorrow a row does not repeat the day`() {
        assertNull(label(date = today.plusDays(1), section = AgendaGroup.TOMORROW))
        assertEquals(DueLabel(DueKind.TIME, "8:05"), label(time = today.plusDays(1).atTime(8, 5), section = AgendaGroup.TOMORROW))
    }

    @Test
    fun `in a list a time today stands alone and other days are named`() {
        assertEquals(DueLabel(DueKind.TIME, "15:30"), label(time = today.atTime(15, 30)))
        assertEquals(DueLabel(DueKind.TIME, "Tomorrow 15:30"), label(time = today.plusDays(1).atTime(15, 30)))
        assertEquals(DueLabel(DueKind.PLAIN, "Today"), label(date = today))
        assertEquals(DueLabel(DueKind.PLAIN, "Tomorrow"), label(date = today.plusDays(1)))
    }

    @Test
    fun `later days are plain words`() {
        assertEquals(DueLabel(DueKind.PLAIN, "In 3d"), label(date = today.plusDays(3), section = AgendaGroup.THIS_WEEK))
        assertEquals(DueLabel(DueKind.PLAIN, "In 5d"), label(time = today.plusDays(5).atTime(10, 0)))
        assertEquals(DueLabel(DueKind.PLAIN, "1/15"), label(date = today.plusDays(20), section = AgendaGroup.LATER))
    }

    @Test
    fun `a group other than its own day names the day`() {
        // A row under This week that is due tomorrow with a time still says so.
        assertEquals(DueLabel(DueKind.TIME, "Tomorrow 9:00"), label(time = today.plusDays(1).atTime(9, 0), section = AgendaGroup.THIS_WEEK))
        assertEquals(DueLabel(DueKind.PLAIN, "Today"), label(date = today, section = AgendaGroup.NO_DATE))
    }
}
