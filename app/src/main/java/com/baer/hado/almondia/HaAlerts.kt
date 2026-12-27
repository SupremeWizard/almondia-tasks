package com.baer.hado.almondia

import com.baer.hado.data.model.SimpleState

/**
 * What Home Assistant's own to-do reminders alert a person about, so the app can stay quiet about the same
 * item. [timed] is the reminder at an item's due time, sent to whoever it is assigned to (the first owner when
 * nobody is). [daily] is the morning list of everything due or overdue, sent to the first owner only.
 */
data class HaAlerts(val timed: Boolean = false, val daily: Boolean = false) {

    /** True when Home Assistant alerts [me] about [task]. False when unsure, so no reminder is ever lost. */
    fun covers(task: ParsedTask, me: String?): Boolean {
        val due = task.due ?: return false
        if (me == null) return false
        val atDueTime = timed && due.hasTime && task.entityId !in NOT_TIMED && assignee(task) == me
        val inMorningList = daily && me == LEGACY_CREATOR && task.entityId !in NOT_DAILY && task.type != TaskType.ALARM
        return atDueTime || inMorningList
    }

    private fun assignee(task: ParsedTask): String {
        val name = task.assigned?.trim()?.lowercase().orEmpty()
        return when {
            name.isEmpty() -> LEGACY_CREATOR
            name.startsWith("person.") -> name
            else -> "person.$name"
        }
    }

    companion object {
        private const val DISPATCH = "automation.tasks_dispatch_due_items"
        private const val NOTIFY = "automation.tasks_notify_due_items"
        private const val DAILY = "automation.reminders_daily_due_and_overdue_to_do_items"
        private val NOT_TIMED = setOf("todo.deliveries", "todo.shopping")
        private val NOT_DAILY = setOf("todo.deliveries")

        /** Read from the automations themselves: one that is off, or not there, alerts nobody. */
        fun fromStates(states: List<SimpleState>): HaAlerts {
            fun on(id: String) = states.any { it.entity_id == id && it.state == "on" }
            return HaAlerts(timed = on(DISPATCH) && on(NOTIFY), daily = on(DAILY))
        }
    }
}
