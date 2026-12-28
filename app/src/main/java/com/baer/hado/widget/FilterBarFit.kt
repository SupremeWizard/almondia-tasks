package com.baer.hado.widget

/**
 * How much the filters in the ToDo widget's header show, from the fullest form to the smallest, so that the whole
 * row fits the widget's width and the clear button at its end is never cut off.
 */
internal enum class FilterBarFit(
    val icons: Boolean, val words: Boolean, val arrow: Boolean, val everyCounter: Boolean, val paddingDp: Int, val gapDp: Int
) {
    /** Icon, number and word. */
    FULL(icons = true, words = true, arrow = true, everyCounter = true, paddingDp = 9, gapDp = 6),
    /** Number and word. */
    WORDS(icons = false, words = true, arrow = true, everyCounter = true, paddingDp = 9, gapDp = 6),
    /** Icon and number. */
    NUMBERS(icons = true, words = false, arrow = true, everyCounter = true, paddingDp = 9, gapDp = 6),
    /** Icon and number, closer together. */
    TIGHT(icons = true, words = false, arrow = false, everyCounter = true, paddingDp = 6, gapDp = 4),
    /** The same with one counter less: there is no room for all three. */
    FEWER(icons = true, words = false, arrow = false, everyCounter = false, paddingDp = 6, gapDp = 4);

    /** A counter as it can be drawn: "3 today", or just "3". */
    class Label(val full: String, val number: String)

    /** Width of the whole row in this form. [text] is the width of a piece of the header's text. */
    fun widthDp(labels: List<Label>, categories: String?, clear: Boolean, pillHeightDp: Int, text: (String) -> Float): Float {
        val counters = if (everyCounter) labels else labels.dropLast(1)
        var width = 0f
        counters.forEachIndexed { index, label ->
            if (index > 0) width += gapDp
            width += 2 * paddingDp + (if (icons) ICON_DP + ICON_GAP_DP else 0) + text(if (words) label.full else label.number)
        }
        if (categories != null) {
            width += gapDp + 2 * paddingDp + ICON_DP
            if (categories.isNotEmpty()) width += ICON_GAP_DP + text(categories)
            if (arrow) width += ARROW_GAP_DP + ARROW_DP
        }
        if (clear) width += gapDp + pillHeightDp
        return width
    }

    companion object {
        const val ICON_DP = 13
        const val ICON_GAP_DP = 5
        const val ARROW_DP = 10
        const val ARROW_GAP_DP = 3

        /** Room some launchers keep around a widget although they count it in its width: 8 dp on each side. */
        const val AROUND_DP = 16

        /** When the launcher does not say how wide the widget is. */
        private const val UNKNOWN_WIDTH_DP = 240

        /**
         * The fullest form that fits [widthDp], 0 when unknown. [categories] is what the category button says:
         * null without that button, "" for only its icon, else the number picked. The last of [labels] is the one
         * that goes first when there is no room for all.
         */
        fun of(
            widthDp: Int, labels: List<Label>, categories: String?, clear: Boolean, pillHeightDp: Int, text: (String) -> Float
        ): FilterBarFit {
            val room = if (widthDp > 0) widthDp - AROUND_DP else UNKNOWN_WIDTH_DP - AROUND_DP
            return entries.firstOrNull { it.widthDp(labels, categories, clear, pillHeightDp, text) <= room } ?: FEWER
        }
    }
}
