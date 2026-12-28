package com.baer.hado.almondia

import java.time.LocalDateTime

/** The counters in the ToDo widget's header, each of which shows only its own items when tapped. */
enum class QuickFilter {
    OVERDUE, TODAY, OPEN;

    fun keeps(group: AgendaGroup): Boolean = when (this) {
        OVERDUE -> group == AgendaGroup.OVERDUE
        TODAY -> group == AgendaGroup.TODAY
        OPEN -> true
    }

    fun keeps(task: ParsedTask, now: LocalDateTime): Boolean =
        !task.isCompleted && keeps(Agenda.groupOf(task, now, now.toLocalDate()))

    companion object {
        fun parse(name: String?): QuickFilter? = entries.firstOrNull { it.name == name }
    }
}

/**
 * What the person filtered one ToDo widget to by tapping its header: one counter at most, and any number of
 * categories (its lists). It narrows what the widget's settings already show and never adds to it.
 * [lists] empty means every category.
 */
data class WidgetFilter(val quick: QuickFilter? = null, val lists: Set<String> = emptySet()) {

    val isOn: Boolean get() = quick != null || lists.isNotEmpty()

    /** A counter was tapped: that filter alone, or none when it was the one that is on. */
    fun tapped(filter: QuickFilter): WidgetFilter = copy(quick = filter.takeIf { it != quick })

    /** A category was ticked or unticked among [all] the widget shows. */
    fun toggled(listId: String, all: Collection<String>): WidgetFilter {
        val picked = lists.filter { it in all }.toSet()
        return copy(lists = if (listId in picked) picked - listId else picked + listId).within(all)
    }

    /**
     * This filter for a widget that shows [all] categories. Ones it no longer shows don't count, so taking a
     * list off the widget never leaves it empty; every category picked is the same as none.
     */
    fun within(all: Collection<String>): WidgetFilter {
        val picked = lists.filter { it in all }.toSet()
        return copy(lists = if (picked.containsAll(all)) emptySet() else picked)
    }

    fun <T> categories(all: List<T>, id: (T) -> String): List<T> =
        if (lists.isEmpty()) all else all.filter { id(it) in lists }

    fun sections(all: List<AgendaSection>): List<AgendaSection> =
        if (quick == null) all else all.filter { quick.keeps(it.group) }
}
