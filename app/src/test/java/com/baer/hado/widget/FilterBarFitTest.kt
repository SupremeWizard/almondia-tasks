package com.baer.hado.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterBarFitTest {
    private fun labels(overdue: Int = 1, today: Int = 3, open: Int = 8) = listOf(
        FilterBarFit.Label("$overdue overdue", "$overdue"),
        FilterBarFit.Label("$today today", "$today"),
        FilterBarFit.Label("$open open", "$open")
    )

    private fun fit(
        width: Int, labels: List<FilterBarFit.Label> = labels(), picked: String? = "", clear: Boolean = false, char: Float = 6f
    ) = FilterBarFit.of(width, labels, picked, clear, pillHeightDp = 26) { it.length * char }

    @Test
    fun aWideWidgetShowsIconAndWord() {
        assertEquals(FilterBarFit.FULL, fit(332))
        assertEquals(FilterBarFit.FULL, fit(600, picked = "12", clear = true))
    }

    @Test
    fun narrowerWidgetsShowLessAndLess() {
        val order = (600 downTo 150).map { fit(it, picked = "2", clear = true) }
        assertEquals(FilterBarFit.entries, order.distinct())
    }

    @Test
    fun theRowNeverNeedsMoreThanThereIs() {
        for (width in 170..600) for (picked in listOf(null, "", "2", "11")) for (clear in listOf(true, false)) {
            val form = fit(width, labels(3, 8, 24), picked, clear)
            val needs = form.widthDp(labels(3, 8, 24), picked, clear, 26) { it.length * 6f }
            assertTrue("$width dp, picked $picked, clear $clear: $form needs $needs", needs <= width - FilterBarFit.AROUND_DP)
        }
    }

    @Test
    fun longNumbersAndLargeTextNeedMoreRoom() {
        assertEquals(FilterBarFit.WORDS, fit(340, picked = "2", clear = true))
        assertEquals(FilterBarFit.NUMBERS, fit(340, labels(112, 114, 1180), picked = "2", clear = true))
        assertEquals(FilterBarFit.NUMBERS, fit(340, picked = "2", clear = true, char = 9f))
    }

    @Test
    fun withoutTheCategoryButtonThereIsRoomForMore() {
        assertEquals(FilterBarFit.WORDS, fit(290))
        assertEquals(FilterBarFit.FULL, fit(290, picked = null))
    }
}
