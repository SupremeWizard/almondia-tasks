package com.baer.hado.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class FilterBarFitTest {
    private val labels = listOf("1 overdue", "3 today", "8 open")

    private fun fit(width: Int, labels: List<String> = this.labels, picked: String? = "", clear: Boolean = false, text: Float = 12f) =
        FilterBarFit.of(width, labels, picked, clear, pillHeightDp = 26, textDp = text)

    @Test
    fun aWideWidgetShowsIconAndWord() {
        assertEquals(FilterBarFit.FULL, fit(332))
        assertEquals(FilterBarFit.FULL, fit(600, picked = "12", clear = true))
    }

    @Test
    fun theIconGoesFirstThenTheWord() {
        assertEquals(FilterBarFit.WORDS, fit(332, picked = "2", clear = true))
        assertEquals(FilterBarFit.NUMBERS, fit(240, picked = "2", clear = true))
    }

    @Test
    fun longNumbersAndLargeTextNeedMoreRoom() {
        assertEquals(FilterBarFit.WORDS, fit(332, labels = listOf("12 overdue", "14 today", "118 open")))
        assertEquals(FilterBarFit.NUMBERS, fit(332, text = 20f))
    }

    @Test
    fun withoutTheCategoryButtonThereIsRoomForMore() {
        assertEquals(FilterBarFit.WORDS, fit(270))
        assertEquals(FilterBarFit.FULL, fit(270, picked = null))
    }

    @Test
    fun anUnknownWidthCountsAsNarrow() {
        assertEquals(FilterBarFit.WORDS, fit(0))
        assertEquals(FilterBarFit.NUMBERS, fit(0, picked = "2", clear = true))
    }
}
