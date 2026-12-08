package com.baer.hado.almondia

import com.baer.hado.data.model.TodoItem
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class AgendaGroup { OVERDUE, TODAY, TOMORROW, THIS_WEEK, LATER, NO_DATE }

data class AgendaSection(val group: AgendaGroup, val tasks: List<ParsedTask>)

/** One to-do list as fetched from Home Assistant. */
data class ListInput(val entityId: String, val name: String, val items: List<TodoItem>)

/** Who to show: everyone, only the signed-in user's person, or one person entity. */
sealed class AssignedFilter {
    object Anyone : AssignedFilter()
    object Me : AssignedFilter()
    data class Person(val entityId: String) : AssignedFilter()

    fun serialize(): String = when (this) {
        Anyone -> "ANYONE"
        Me -> "ME"
        is Person -> entityId
    }

    companion object {
        fun parse(value: String?): AssignedFilter = when {
            value.isNullOrBlank() || value == "ANYONE" -> Anyone
            value == "ME" -> Me
            else -> Person(value)
        }
    }
}

data class TaskFilter(
    val assigned: AssignedFilter = AssignedFilter.Anyone,
    val types: Set<TaskType> = TaskType.entries.toSet(),
    /** Selected list entity ids; empty means all lists. */
    val listIds: Set<String> = emptySet(),
    /** Lists never shown, applied after [listIds]. */
    val excludedListIds: Set<String> = emptySet()
) {
    fun acceptsList(entityId: String): Boolean =
        entityId !in excludedListIds && (listIds.isEmpty() || entityId in listIds)

    /**
     * [me] is the signed-in user's person entity id. Me also accepts items with no Assigned header (unassigned
     * items belong to the owner); a specific person stays strict. When [me] is unknown, the Me filter shows
     * everything rather than hiding the whole widget.
     */
    fun accepts(task: ParsedTask, me: String?): Boolean {
        if (!acceptsList(task.entityId)) return false
        if (task.type !in types) return false
        return when (assigned) {
            AssignedFilter.Anyone -> true
            AssignedFilter.Me -> me == null || isMine(task, me)
            is AssignedFilter.Person -> task.assigned == assigned.entityId
        }
    }
}

/**
 * Same rule as the Tasks & Reminders card's "Mine" view: items I created, or that are assigned to me or are For me.
 * Items without a Created line count as created by [LEGACY_CREATOR] (the card's legacy_creator default).
 */
fun isMine(task: ParsedTask, me: String): Boolean =
    (task.created ?: LEGACY_CREATOR) == me || task.assigned == me || task.forPerson == me

const val LEGACY_CREATOR = "person.amit"

object Agenda {

    /** Lists the agenda leaves out unless the user picks them. */
    val DEFAULT_EXCLUDED_LISTS: Set<String> = setOf("todo.deliveries", "todo.shopping")

    /** Selection for a new widget: every list except the defaults. Empty (= all) when nothing would remain. */
    fun defaultListSelection(allListIds: Collection<String>): Set<String> {
        val selection = allListIds.filter { it !in DEFAULT_EXCLUDED_LISTS }.toSet()
        return if (selection.size == allListIds.size) emptySet() else selection
    }

    /** Open items from the accepted lists, grouped and sorted. Empty groups are left out. */
    fun build(
        lists: List<ListInput>,
        filter: TaskFilter,
        me: String?,
        clock: Clock,
        zone: ZoneId = clock.zone
    ): List<AgendaSection> {
        val now = LocalDateTime.now(clock.withZone(zone))
        val today = now.toLocalDate()
        val tasks = lists.asSequence()
            .filter { filter.acceptsList(it.entityId) }
            .flatMap { list -> list.items.asSequence().map { ParsedTask.from(list.entityId, list.name, it, zone) } }
            .filter { !it.isCompleted && filter.accepts(it, me) }
            .toList()
        return tasks.sortedWith(COMPARATOR)
            .groupBy { groupOf(it, now, today) }
            .map { (group, items) -> AgendaSection(group, items) }
            .sortedBy { it.group.ordinal }
    }

    fun groupOf(task: ParsedTask, now: LocalDateTime, today: LocalDate): AgendaGroup {
        val due = task.due ?: return AgendaGroup.NO_DATE
        val dateTime = due.dateTime
        if (dateTime != null && dateTime.isBefore(now)) return AgendaGroup.OVERDUE
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, due.date)
        return when {
            days < 0 -> AgendaGroup.OVERDUE
            days == 0L -> AgendaGroup.TODAY
            days == 1L -> AgendaGroup.TOMORROW
            days <= 6L -> AgendaGroup.THIS_WEEK
            else -> AgendaGroup.LATER
        }
    }

    /** Due ascending (undated last), then priority High first, then Added ascending (unknown last), then title. */
    val COMPARATOR: Comparator<ParsedTask> =
        compareBy<ParsedTask, LocalDateTime?>(nullsLast()) { it.due?.sortKey }
            .thenBy { it.priority.rank }
            .thenBy(nullsLast()) { it.added }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            .thenBy { it.title }
            .thenBy { it.uid }
}
