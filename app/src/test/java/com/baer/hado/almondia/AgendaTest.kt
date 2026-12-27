package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaTest {
    private fun it(uid: String, due: String? = null, desc: String? = null, done: Boolean = false, title: String = uid) =
        Fixtures.item(uid, summary = title, due = due, description = desc, completed = done)

    private fun build(
        items: List<com.baer.hado.data.model.TodoItem>,
        filter: TaskFilter = TaskFilter(),
        me: String? = null
    ) = Agenda.build(listOf(ListInput("todo.personal", "Personal", items)), filter, me, Fixtures.CLOCK)

    private fun uids(sections: List<AgendaSection>, g: AgendaGroup) =
        sections.firstOrNull { it.group == g }?.tasks?.map { it.uid } ?: emptyList()

    // Test 4
    @Test
    fun groupsOnFixedClock() {
        val sections = build(
            listOf(
                it("overdue-date", "2026-12-08"),
                it("overdue-time", "2026-12-09T08:00:00-08:00"),
                it("today-date", "2026-12-09"),
                it("today-time", "2026-12-09T15:00:00-08:00"),
                it("tomorrow", "2026-12-10"),
                it("week-start", "2026-12-11"),
                it("week-end", "2026-12-15"),
                it("later", "2026-12-16"),
                it("none"),
                it("done", "2026-12-09", done = true)
            )
        )
        assertEquals(
            listOf(AgendaGroup.OVERDUE, AgendaGroup.TODAY, AgendaGroup.TOMORROW, AgendaGroup.THIS_WEEK, AgendaGroup.LATER, AgendaGroup.NO_DATE),
            sections.map { it.group }
        )
        assertEquals(listOf("overdue-date", "overdue-time"), uids(sections, AgendaGroup.OVERDUE))
        assertEquals(listOf("tomorrow"), uids(sections, AgendaGroup.TOMORROW))
        assertEquals(listOf("week-start", "week-end"), uids(sections, AgendaGroup.THIS_WEEK))
        assertEquals(listOf("later"), uids(sections, AgendaGroup.LATER))
        assertEquals(listOf("none"), uids(sections, AgendaGroup.NO_DATE))
        assertTrue(sections.flatMap { s -> s.tasks }.none { t -> t.uid == "done" })
    }

    @Test
    fun dateOnlySortsAsEndOfDayAfterDatetimeSameDay() {
        val sections = build(listOf(it("date", "2026-12-09"), it("evening", "2026-12-09T23:00:00-08:00"), it("noon", "2026-12-09T12:00:00-08:00")))
        assertEquals(listOf("noon", "evening", "date"), uids(sections, AgendaGroup.TODAY))
    }

    @Test
    fun overdueSortsOldestFirst() {
        val sections = build(listOf(it("newer", "2026-12-08"), it("older", "2026-12-01"), it("time", "2026-12-09T09:00:00-08:00")))
        assertEquals(listOf("older", "newer", "time"), uids(sections, AgendaGroup.OVERDUE))
    }

    @Test
    fun priorityTiesHighFirstThenMediumDefaultThenLow() {
        val sections = build(
            listOf(
                it("low", "2026-12-10", "Priority: Low"),
                it("none", "2026-12-10"),
                it("high", "2026-12-10", "Priority: High"),
                it("med", "2026-12-10", "Priority: Medium")
            )
        )
        assertEquals(listOf("high", "med", "none", "low"), uids(sections, AgendaGroup.TOMORROW))
    }

    @Test
    fun addedTiesEarliestFirstUnknownLastThenTitle() {
        val sections = build(
            listOf(
                it("b-late", "2026-12-10", "Added: 2026-12-05", title = "b"),
                it("a-none", "2026-12-10", null, title = "a"),
                it("c-early", "2026-12-10", "Added: 2026-12-01", title = "c"),
                it("z-early", "2026-12-10", "Added: 2026-12-01", title = "Z"),
                it("a-early", "2026-12-10", "Added: 2026-12-01", title = "a")
            )
        )
        assertEquals(listOf("a-early", "c-early", "z-early", "b-late", "a-none"), uids(sections, AgendaGroup.TOMORROW))
    }

    @Test
    fun undatedSortByPriorityThenAdded() {
        val sections = build(listOf(it("m", null, "Priority: Medium"), it("h", null, "Priority: High\nAdded: 2026-12-02"), it("h0", null, "Priority: High\nAdded: 2026-11-30")))
        assertEquals(listOf("h0", "h", "m"), uids(sections, AgendaGroup.NO_DATE))
    }

    @Test
    fun liveFixturesBuildWithoutLosingItems() {
        val live = Fixtures.live()
        val lists = live.groupBy { it.list }.map { (id, items) -> ListInput(id, id, items.map { it.item }) }
        val sections = Agenda.build(lists, TaskFilter(), null, Fixtures.CLOCK)
        val open = live.count { !it.item.isCompleted }
        assertEquals(open, sections.sumOf { it.tasks.size })
    }

    // Test 5
    @Test
    fun filtersMeAndPerson() {
        val items = listOf(
            it("amit", "2026-12-10", "Assigned: person.amit"),
            it("ophir", "2026-12-10", "Assigned: person.ophir"),
            it("claude", "2026-12-10", "Assigned: claude"),
            it("unassigned", "2026-12-10")
        )
        // Card "Mine" rule: created by me (no Created line = legacy creator person.amit), assigned to me, or For me.
        val me = build(items, TaskFilter(assigned = AssignedFilter.Me), me = "person.amit")
        assertEquals(listOf("amit", "claude", "ophir", "unassigned"), uids(me, AgendaGroup.TOMORROW).sorted())
        val ophirMe = build(items, TaskFilter(assigned = AssignedFilter.Me), me = "person.ophir")
        assertEquals(listOf("ophir"), uids(ophirMe, AgendaGroup.TOMORROW))
        val withCreated = listOf(
            it("sharonMade", "2026-12-10", "Created: person.sharon\nAssigned: person.ophir"),
            it("forAmit", "2026-12-10", "Created: person.sharon\nAssigned: person.ophir\nFor: person.amit"),
            it("amitMade", "2026-12-10", "Created: person.amit\nAssigned: person.ophir")
        )
        val mine = build(withCreated, TaskFilter(assigned = AssignedFilter.Me), me = "person.amit")
        assertEquals(listOf("amitMade", "forAmit"), uids(mine, AgendaGroup.TOMORROW).sorted())
        val sharon = build(withCreated, TaskFilter(assigned = AssignedFilter.Me), me = "person.sharon")
        assertEquals(listOf("forAmit", "sharonMade"), uids(sharon, AgendaGroup.TOMORROW).sorted())
        val strict = build(items, TaskFilter(assigned = AssignedFilter.Person("person.amit")), me = "person.amit")
        assertEquals(listOf("amit"), uids(strict, AgendaGroup.TOMORROW))
        val ophir = build(items, TaskFilter(assigned = AssignedFilter.Person("person.ophir")), me = "person.amit")
        assertEquals(listOf("ophir"), uids(ophir, AgendaGroup.TOMORROW))
        assertEquals(4, build(items, TaskFilter(), me = "person.amit").sumOf { it.tasks.size })
        // Unknown me must not hide everything.
        assertEquals(4, build(items, TaskFilter(assigned = AssignedFilter.Me), me = null).sumOf { it.tasks.size })
    }

    @Test
    fun meFilterShowsEveryItemOfASharedList() {
        val items = listOf(
            it("sharonMade", "2026-12-10", "Created: person.sharon"),
            it("ophirMade", "2026-12-10", "Created: person.ophir"),
            it("unnamed", "2026-12-10")
        )
        fun build(list: String, filter: TaskFilter, me: String?) =
            Agenda.build(listOf(ListInput(list, "List", items)), filter, me, Fixtures.CLOCK)
        val shared = setOf("todo.deliveries")
        val mine = TaskFilter(assigned = AssignedFilter.Me, sharedListIds = shared)
        // In a list that is not shared, only one's own.
        assertEquals(listOf("sharonMade"), uids(build("todo.shopping", mine, "person.sharon"), AgendaGroup.TOMORROW))
        // In a shared list, everyone's.
        assertEquals(3, build("todo.deliveries", mine, "person.sharon").sumOf { it.tasks.size })
        // A specific person stays strict, and Anyone is unchanged.
        val strict = TaskFilter(assigned = AssignedFilter.Person("person.sharon"), sharedListIds = shared)
        assertEquals(0, build("todo.deliveries", strict, "person.sharon").sumOf { it.tasks.size })
        assertEquals(3, build("todo.shopping", TaskFilter(sharedListIds = shared), "person.sharon").sumOf { it.tasks.size })
    }

    @Test
    fun filtersTypes() {
        val items = listOf(
            it("task", "2026-12-10", "Type: Task"),
            it("rem", "2026-12-10", "Type: Reminder"),
            it("alarm", "2026-12-10", "Type: Alarm"),
            it("inferred-rem", "2026-12-10T09:00:00-08:00"),
            it("inferred-task", "2026-12-10")
        )
        assertEquals(setOf("rem", "inferred-rem"), build(items, TaskFilter(types = setOf(TaskType.REMINDER))).flatMap { s -> s.tasks }.map { t -> t.uid }.toSet())
        assertEquals(setOf("task", "inferred-task"), build(items, TaskFilter(types = setOf(TaskType.TASK))).flatMap { s -> s.tasks }.map { t -> t.uid }.toSet())
        assertEquals(setOf("alarm", "rem"), build(items, TaskFilter(types = setOf(TaskType.ALARM, TaskType.REMINDER))).flatMap { s -> s.tasks }.map { t -> t.uid }.toSet() - "inferred-rem")
    }

    @Test
    fun listExclusionsAndSelection() {
        val lists = listOf(
            ListInput("todo.personal", "Personal", listOf(it("p"))),
            ListInput("todo.deliveries", "Deliveries", listOf(it("d"))),
            ListInput("todo.shopping", "Shopping", listOf(it("s"))),
            ListInput("todo.finance", "Finance", listOf(it("f")))
        )
        fun ids(filter: TaskFilter) = Agenda.build(lists, filter, null, Fixtures.CLOCK).flatMap { s -> s.tasks }.map { t -> t.uid }.toSet()
        assertEquals(setOf("p", "d", "s", "f"), ids(TaskFilter()))
        assertEquals(setOf("p", "f"), ids(TaskFilter(excludedListIds = Agenda.DEFAULT_EXCLUDED_LISTS)))
        assertEquals(setOf("f"), ids(TaskFilter(listIds = setOf("todo.finance", "todo.shopping"), excludedListIds = Agenda.DEFAULT_EXCLUDED_LISTS)))
        assertEquals(setOf("d"), ids(TaskFilter(listIds = setOf("todo.deliveries"))))
    }

    @Test
    fun defaultListSelectionDropsDeliveriesAndShopping() {
        val all = listOf("todo.deliveries", "todo.finance", "todo.home_lab", "todo.personal", "todo.shopping")
        assertEquals(setOf("todo.finance", "todo.home_lab", "todo.personal"), Agenda.defaultListSelection(all))
        // Nothing to exclude: empty means all lists.
        assertEquals(emptySet<String>(), Agenda.defaultListSelection(listOf("todo.finance")))
    }

    @Test
    fun assignedFilterSerialization() {
        assertEquals(AssignedFilter.Anyone, AssignedFilter.parse(null))
        assertEquals(AssignedFilter.Me, AssignedFilter.parse("ME"))
        assertEquals(AssignedFilter.Person("person.x"), AssignedFilter.parse("person.x"))
        assertEquals("person.x", AssignedFilter.Person("person.x").serialize())
        assertEquals("ME", AssignedFilter.Me.serialize())
    }

    @Test
    fun personsFromStatesAndMe() {
        val states = listOf(
            com.baer.hado.data.model.SimpleState("person.amit", mapOf("friendly_name" to "Amit Shaked", "user_id" to "abc")),
            com.baer.hado.data.model.SimpleState("person.ophir", mapOf("friendly_name" to "Ophir Joshua")),
            com.baer.hado.data.model.SimpleState("todo.x", null)
        )
        val persons = Persons.fromStates(states)
        assertEquals(2, persons.size)
        assertEquals("person.amit", Persons.me(persons, "abc")?.entityId)
        assertEquals(null, Persons.me(persons, "zzz"))
        assertEquals(null, Persons.me(persons, null))
    }
}
