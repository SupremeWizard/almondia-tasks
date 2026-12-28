package com.baer.hado.widget

import com.baer.hado.almondia.AgendaGroup
import com.baer.hado.almondia.AgendaSection

/** One agenda group cut to its share of the row budget; [hidden] items are only in the app. */
internal data class LimitedSection(val section: AgendaSection, val hidden: Int)

/**
 * Keeps one widget update small enough to reach the launcher.
 *
 * Every row of the list travels in a single message. Android refuses the app's message above about 1 MB
 * (the widget then shows "Can't show content"), and the system's one-way message to the launcher has half
 * of that. Sizes measured on API 34 at 360x480 dp: about 3 KB for a row and about 1.8 KB for each tappable
 * part of it, almost independent of the text. So the widget shows as many items as fit in [TARGET_BYTES]
 * and ends a cut group with a "+N more" row.
 */
internal object RowBudget {

    /** What one update should take. */
    const val TARGET_BYTES = 300_000
    /** Above this a drawn update is redrawn with fewer rows before it is sent (see TodoWidget.publish). */
    const val SHRINK_ABOVE_BYTES = 400_000

    const val MIN_ITEMS = 10
    const val MAX_ITEMS = 150

    /** Text beyond what a row can show is not sent at all. */
    const val TITLE_CHARS = 120
    const val NOTES_CHARS = 160

    /** The header with its title, buttons and up to five filters to tap. */
    private const val SHELL_BYTES = 22_000
    private const val ITEM_BYTES = 3_100
    private const val TAP_BYTES = 1_850
    private const val NOTES_BYTES = 600
    private const val LIST_HEADER_BYTES = 3_200
    private const val SECTION_HEADER_BYTES = 700
    private const val MORE_ROW_BYTES = 2_600

    /** Only for tests: replaces the size model's answer, to exercise the redraw in TodoWidget.publish. */
    @Volatile
    var modelItemsForTests: Int? = null

    /**
     * How many items one widget may draw. [groups] is the number of list or agenda headers, each of which may
     * also get a "+N more" row. [learnedLimit] is the lower limit a too-large update left behind, if any.
     */
    fun maxItems(
        checkboxOnly: Boolean,
        showDescription: Boolean,
        byList: Boolean,
        groups: Int,
        learnedLimit: Int? = null
    ): Int {
        val perItem = ITEM_BYTES + (if (checkboxOnly) 2 else 1) * TAP_BYTES + (if (showDescription) NOTES_BYTES else 0)
        val perGroup = (if (byList) LIST_HEADER_BYTES else SECTION_HEADER_BYTES) + MORE_ROW_BYTES
        val model = modelItemsForTests
            ?: ((TARGET_BYTES - SHELL_BYTES - groups.coerceAtLeast(0) * perGroup) / perItem).coerceIn(MIN_ITEMS, MAX_ITEMS)
        return if (learnedLimit != null) minOf(model, learnedLimit.coerceAtLeast(MIN_ITEMS)) else model
    }

    /** The limit to remember after an update of [bytes] that drew [shownItems] items; null when it cannot go lower. */
    fun shrunkLimit(shownItems: Int, bytes: Int): Int? {
        if (bytes <= 0 || shownItems <= MIN_ITEMS) return null
        val fitted = (shownItems.toLong() * TARGET_BYTES / bytes).toInt().coerceAtLeast(MIN_ITEMS)
        return fitted.takeIf { it < shownItems }
    }

    /**
     * Splits [budget] rows between lists of [counts] items: every list gets the same share, and what a short
     * list does not need goes to the longer ones.
     */
    fun fairShare(counts: List<Int>, budget: Int): List<Int> {
        val shares = IntArray(counts.size)
        var left = budget.coerceAtLeast(0)
        var open = counts.indices.filter { counts[it] > 0 }
        while (left > 0 && open.isNotEmpty()) {
            val each = maxOf(1, left / open.size)
            val stillOpen = mutableListOf<Int>()
            for (i in open) {
                val give = minOf(each, counts[i] - shares[i], left)
                shares[i] += give
                left -= give
                if (shares[i] < counts[i]) stillOpen += i
            }
            open = stillOpen
        }
        return shares.toList()
    }

    /**
     * Cuts an agenda to [maxItems]. What is due soonest comes first: Overdue, Today, Tomorrow and This week are
     * filled in that order. Of the rest, No date keeps up to a quarter (at least 3) so undated items do not
     * vanish behind a long Later group; Later takes what remains, and anything still free goes back to No date.
     */
    fun limitAgenda(sections: List<AgendaSection>, maxItems: Int): List<LimitedSection> {
        var left = maxItems.coerceAtLeast(0)
        val share = mutableMapOf<AgendaGroup, Int>()
        fun size(group: AgendaGroup) = sections.firstOrNull { it.group == group }?.tasks?.size ?: 0
        fun give(group: AgendaGroup, most: Int) {
            val given = minOf(size(group) - (share[group] ?: 0), most, left).coerceAtLeast(0)
            share[group] = (share[group] ?: 0) + given
            left -= given
        }
        for (group in listOf(AgendaGroup.OVERDUE, AgendaGroup.TODAY, AgendaGroup.TOMORROW, AgendaGroup.THIS_WEEK)) {
            give(group, Int.MAX_VALUE)
        }
        give(AgendaGroup.NO_DATE, maxOf(3, left / 4))
        give(AgendaGroup.LATER, Int.MAX_VALUE)
        give(AgendaGroup.NO_DATE, Int.MAX_VALUE)
        return sections.map { section ->
            val shown = share[section.group] ?: 0
            LimitedSection(section.copy(tasks = section.tasks.take(shown)), section.tasks.size - shown)
        }
    }
}
