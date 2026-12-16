package com.baer.hado.almondia

/** Counts shown in the widget header, taken from the same filtered agenda the rows come from. */
data class HeaderCounts(val overdue: Int, val today: Int, val open: Int) {
    companion object {
        val EMPTY = HeaderCounts(0, 0, 0)

        fun from(sections: List<AgendaSection>): HeaderCounts = HeaderCounts(
            overdue = sections.filter { it.group == AgendaGroup.OVERDUE }.sumOf { it.tasks.size },
            today = sections.filter { it.group == AgendaGroup.TODAY }.sumOf { it.tasks.size },
            open = sections.sumOf { it.tasks.size }
        )
    }
}
