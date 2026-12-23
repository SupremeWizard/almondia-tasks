package com.baer.hado.widget

import com.baer.hado.widget.WidgetSettings.RowElement

/** Which elements an item row draws, in which order, and the spacing between them. No Android types, so it is unit tested. */
internal object RowLayout {

    /**
     * The elements to draw for one item, in the user's order. The checkbox and the title are always there;
     * the category icon, the High label and the due date only when the item has them.
     */
    fun visible(order: List<RowElement>, hasIcon: Boolean, showHigh: Boolean, hasDue: Boolean): List<RowElement> =
        RowElement.normalize(order).filter { element ->
            when (element) {
                RowElement.CHECKBOX, RowElement.TITLE -> true
                RowElement.CATEGORY_ICON -> hasIcon
                RowElement.HIGH_LABEL -> showHigh
                RowElement.DUE -> hasDue
            }
        }

    /**
     * Space in dp between two neighbours. The checkbox carries its own padding (a touch target larger than
     * the circle), so it needs little; the due date gets a little more air.
     */
    fun gapDp(previous: RowElement, next: RowElement): Int = when {
        previous == RowElement.CHECKBOX && next == RowElement.TITLE -> 6
        previous == RowElement.CHECKBOX || next == RowElement.CHECKBOX -> 2
        previous == RowElement.DUE || next == RowElement.DUE -> 8
        else -> 6
    }

    /** Row padding in dp before the first element: none for the checkbox, whose own padding is enough. */
    fun edgePaddingDp(edge: RowElement?): Int = if (edge == RowElement.CHECKBOX) 0 else 6
}
