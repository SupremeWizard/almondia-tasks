package com.baer.hado.almondia

import com.baer.hado.data.model.SimpleState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which items Home Assistant alerts a person about, so the app does not alert them again. */
class HaAlertsTest {
    private val owner = LEGACY_CREATOR
    private val robin = "person.robin"
    private val both = HaAlerts(timed = true, daily = true)
    private val timed = "2026-12-09T09:00:00-08:00"
    private val allDay = "2026-12-08"

    private fun task(due: String?, description: String = "", list: String = "todo.home") =
        ParsedTask.from(list, "List", Fixtures.item("a", due = due, description = description), Fixtures.ZONE)

    @Test
    fun `an item at its due time is alerted to whoever it is assigned to`() {
        val onlyTimed = HaAlerts(timed = true)
        assertTrue(onlyTimed.covers(task(timed), owner))
        assertFalse(onlyTimed.covers(task(timed), robin))
        assertTrue(onlyTimed.covers(task(timed, "Assigned: person.robin"), robin))
        assertTrue(onlyTimed.covers(task(timed, "Assigned: Robin"), robin))
        assertFalse(onlyTimed.covers(task(timed, "Assigned: person.robin"), owner))
        assertFalse(onlyTimed.covers(task(timed, "Assigned: claude"), owner))
    }

    @Test
    fun `an item without a time is only in the first owner's morning list`() {
        assertTrue(both.covers(task(allDay), owner))
        assertFalse(both.covers(task(allDay, "Assigned: person.robin"), robin))
        assertFalse(HaAlerts(timed = true).covers(task(allDay), owner))
    }

    @Test
    fun `lists and alarms Home Assistant leaves out stay with the app`() {
        assertFalse(both.covers(task(timed, list = "todo.deliveries"), owner))
        assertFalse(both.covers(task(allDay, list = "todo.deliveries"), owner))
        assertTrue("in the morning list", both.covers(task(timed, list = "todo.shopping"), owner))
        assertFalse(HaAlerts(timed = true).covers(task(timed, list = "todo.shopping"), owner))
        assertFalse(HaAlerts(daily = true).covers(task(timed, "Type: Alarm"), owner))
        assertTrue("it rings", both.covers(task(timed, "Type: Alarm"), owner))
    }

    @Test
    fun `nothing is left to Home Assistant when unsure`() {
        assertFalse(both.covers(task(timed), null))
        assertFalse(both.covers(task(null), owner))
        assertFalse(HaAlerts().covers(task(timed), owner))
    }

    @Test
    fun `automations that are off or missing alert nobody`() {
        fun state(id: String, value: String) = SimpleState("automation.$id", emptyMap(), value)
        val dispatch = "tasks_dispatch_due_items"
        val notify = "tasks_notify_due_items"
        val daily = "reminders_daily_due_and_overdue_to_do_items"
        assertEquals(both, HaAlerts.fromStates(listOf(state(dispatch, "on"), state(notify, "on"), state(daily, "on"))))
        assertEquals(HaAlerts(daily = true), HaAlerts.fromStates(listOf(state(dispatch, "off"), state(notify, "on"), state(daily, "on"))))
        assertEquals(HaAlerts(), HaAlerts.fromStates(listOf(state(notify, "on"), state(daily, "unavailable"))))
        assertEquals(HaAlerts(), HaAlerts.fromStates(emptyList()))
    }
}
