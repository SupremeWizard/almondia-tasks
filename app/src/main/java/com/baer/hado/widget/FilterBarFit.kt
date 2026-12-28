package com.baer.hado.widget

/** How much each counter of the ToDo widget's header shows, so that the whole row of filters fits its width. */
internal enum class FilterBarFit {
    /** Icon, number and word. */
    FULL,
    /** Number and word. */
    WORDS,
    /** Icon and number. */
    NUMBERS;

    companion object {
        const val PILL_PADDING_DP = 9
        const val ICON_DP = 13
        const val ICON_GAP_DP = 5
        const val GAP_DP = 6
        const val ARROW_DP = 10
        const val ARROW_GAP_DP = 3

        /** Average width of a character of the header's text, as a part of its size. A little wide, to be safe. */
        private const val CHAR = 0.53f

        /** When the launcher does not say how wide the widget is. */
        private const val UNKNOWN_WIDTH_DP = 280

        /**
         * The fullest form that fits [widthDp]. [labels] are the counters as "3 today"; [categories] is what the
         * category button says: null without that button, "" for only its icon, else the number picked.
         */
        fun of(
            widthDp: Int, labels: List<String>, categories: String?, clear: Boolean, pillHeightDp: Int, textDp: Float
        ): FilterBarFit {
            val room = (if (widthDp > 0) widthDp else UNKNOWN_WIDTH_DP).toFloat()
            fun text(value: String) = value.length * CHAR * textDp
            val icon = ICON_DP + ICON_GAP_DP
            val rest = (if (categories == null) 0f else {
                GAP_DP + 2f * PILL_PADDING_DP + ICON_DP + ARROW_GAP_DP + ARROW_DP +
                    if (categories.isEmpty()) 0f else ICON_GAP_DP + text(categories)
            }) + if (clear) GAP_DP + pillHeightDp else 0
            val gaps = GAP_DP * (labels.size - 1).coerceAtLeast(0) + 2f * PILL_PADDING_DP * labels.size
            val words = labels.sumOf { text(it).toDouble() }.toFloat()
            return when {
                rest + gaps + words + icon * labels.size <= room -> FULL
                rest + gaps + words <= room -> WORDS
                else -> NUMBERS
            }
        }
    }
}
