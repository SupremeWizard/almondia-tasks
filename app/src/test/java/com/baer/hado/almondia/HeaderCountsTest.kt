package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderCountsTest {
    private fun it(uid: String, due: String? = null, desc: String? = null, done: Boolean = false) =
        Fixtures.item(uid, summary = uid, due = due, description = desc, completed = done)

    private fun counts(items: List<com.baer.hado.data.model.TodoItem>, filter: TaskFilter = TaskFilter(), me: String? = null) =
        HeaderCounts.from(Agenda.build(listOf(ListInput("todo.personal", "Personal", items)), filter, me, Fixtures.CLOCK))

    @Test
    fun countsOverdueTodayAndOpenOnFixedClock() {
        val c = counts(
            listOf(
                it("overdue-date", "2026-12-08"),
                it("overdue-time", "2026-12-09T08:00:00-08:00"),
                it("today-date", "2026-12-09"),
                it("today-time", "2026-12-09T15:00:00-08:00"),
                it("tomorrow", "2026-12-10"),
                it("none"),
                it("done", "2026-12-09", done = true)
            )
        )
        assertEquals(HeaderCounts(overdue = 2, today = 2, open = 6), c)
    }

    @Test
    fun followsTheWidgetFilter() {
        val mine = "Created: person.amit\n\nnotes"
        val theirs = "Created: person.sharon\n\nnotes"
        val c = counts(
            listOf(it("a", "2026-12-09", mine), it("b", "2026-12-09", theirs), it("c", null, theirs)),
            TaskFilter(assigned = AssignedFilter.Me),
            me = "person.amit"
        )
        assertEquals(HeaderCounts(overdue = 0, today = 1, open = 1), c)
    }

    @Test
    fun emptyIsZero() {
        assertEquals(HeaderCounts.EMPTY, HeaderCounts.from(emptyList()))
    }
}
