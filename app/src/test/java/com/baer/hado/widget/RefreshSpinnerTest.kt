package com.baer.hado.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshSpinnerTest {
    private val start = 1_800_000_000_000L
    private val until = start + RefreshSpinner.SHOWN_MS

    @Test
    fun `it turns only inside its time`() {
        assertFalse(RefreshSpinner.isOn(null, start))
        assertTrue(RefreshSpinner.isOn(until, start))
        assertTrue(RefreshSpinner.isOn(until, until - 1))
        // Time is up: a read that never came back stops showing.
        assertFalse(RefreshSpinner.isOn(until, until))
        assertFalse(RefreshSpinner.isOn(until, until + 60_000))
        // A clock that was set back can't keep it turning for hours.
        assertFalse(RefreshSpinner.isOn(until, start - 3_600_000))
    }

    @Test
    fun `a quick read still shows it for a moment`() {
        assertEquals(RefreshSpinner.MIN_MS, RefreshSpinner.waitLeft(until, start))
        assertEquals(RefreshSpinner.MIN_MS - 200, RefreshSpinner.waitLeft(until, start + 200))
        assertEquals(0L, RefreshSpinner.waitLeft(until, start + RefreshSpinner.MIN_MS))
        assertEquals(0L, RefreshSpinner.waitLeft(until, start + 5_000))
        assertEquals(0L, RefreshSpinner.waitLeft(until, until + 1))
        assertEquals(0L, RefreshSpinner.waitLeft(null, start))
    }
}
