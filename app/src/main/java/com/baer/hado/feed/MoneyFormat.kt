package com.baer.hado.feed

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/** Amounts as the Money widget writes them: whole dollars, always with a sign on changes. */
object MoneyFormat {
    const val HIDDEN = "$ \u2022\u2022\u2022\u2022\u2022"

    fun amount(cents: Long, hidden: Boolean = false): String {
        if (hidden) return HIDDEN
        val dollars = Math.round(abs(cents) / 100.0)
        val text = "$" + NumberFormat.getIntegerInstance(Locale.US).format(dollars)
        return if (cents < 0 && dollars != 0L) "-$text" else text
    }

    fun change(cents: Long, hidden: Boolean = false): String {
        if (hidden) return HIDDEN
        return (if (cents > 0 && Math.round(cents / 100.0) != 0L) "+" else "") + amount(cents)
    }

    /**
     * A row of the Cards view. A charge is the amount itself, and so is a payment, which Money sends with a
     * minus like a charge; money coming back to the card carries a plus.
     */
    fun cardRow(cents: Long, charge: Boolean, hidden: Boolean = false): String =
        if (!charge && cents > 0) change(cents, hidden) else amount(abs(cents), hidden)

    /** [fraction] 0.0123 as "+1.2%". */
    fun percent(fraction: Double): String {
        val text = String.format(Locale.US, "%.1f%%", abs(fraction) * 100)
        return when {
            text == "0.0%" -> text
            fraction > 0 -> "+$text"
            else -> "-$text"
        }
    }
}
