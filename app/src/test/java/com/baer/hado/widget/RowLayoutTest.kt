package com.baer.hado.widget

import com.baer.hado.widget.WidgetSettings.RowElement
import com.baer.hado.widget.WidgetSettings.RowElement.CATEGORY_ICON
import com.baer.hado.widget.WidgetSettings.RowElement.CHECKBOX
import com.baer.hado.widget.WidgetSettings.RowElement.DUE
import com.baer.hado.widget.WidgetSettings.RowElement.HIGH_LABEL
import com.baer.hado.widget.WidgetSettings.RowElement.TITLE
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RowLayoutTest {

    // Default order: checkbox, category icon, High label, title, due date

    @Test
    fun defaultOrderPutsTheCheckboxFirstAndHighAfterTheIcon() {
        assertEquals(listOf(CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE, DUE), RowElement.DEFAULT_ORDER)
        assertEquals(RowElement.DEFAULT_ORDER, WidgetSettings().rowOrder)
        assertEquals(RowElement.entries.toSet(), RowElement.DEFAULT_ORDER.toSet())
    }

    // Saved orders

    @Test
    fun nothingSavedGivesTheDefaultOrder() {
        assertEquals(RowElement.DEFAULT_ORDER, RowElement.parse(null))
        assertEquals(RowElement.DEFAULT_ORDER, RowElement.parse(""))
        assertEquals(RowElement.DEFAULT_ORDER, RowElement.normalize(null))
        assertEquals(RowElement.DEFAULT_ORDER, RowElement.normalize(emptyList()))
    }

    @Test
    fun savedOrderRoundTrips() {
        val order = listOf(DUE, TITLE, HIGH_LABEL, CATEGORY_ICON, CHECKBOX)
        assertEquals("DUE,TITLE,HIGH_LABEL,CATEGORY_ICON,CHECKBOX", RowElement.format(order))
        assertEquals(order, RowElement.parse(RowElement.format(order)))
    }

    @Test
    fun unknownRepeatedAndMissingEntriesAreRepaired() {
        // Unknown names and repeats are dropped; missing elements go to the end in default order.
        assertEquals(
            listOf(TITLE, CHECKBOX, CATEGORY_ICON, HIGH_LABEL, DUE),
            RowElement.parse("TITLE, BOGUS,CHECKBOX,TITLE")
        )
        assertEquals(
            listOf(DUE, CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE),
            RowElement.normalize(listOf(DUE, null, DUE))
        )
    }

    @Test
    fun everyOrderKeepsAllFiveElementsOnce() {
        val orders = listOf("", "DUE", "X,Y", "TITLE,TITLE", "HIGH_LABEL,DUE,CHECKBOX,TITLE,CATEGORY_ICON")
        for (saved in orders) {
            val parsed = RowElement.parse(saved)
            assertEquals(saved, RowElement.entries.size, parsed.size)
            assertEquals(saved, RowElement.entries.toSet(), parsed.toSet())
        }
    }

    // Widget-state JSON

    @Test
    fun stateJsonWithoutRowOrderGetsTheDefault() {
        val s = WidgetSettingsManager.parseJson("""{"layout":"AGENDA","assignedFilter":"ME"}""")
        assertEquals(RowElement.DEFAULT_ORDER, s.rowOrder)
    }

    @Test
    fun stateJsonKeepsACustomRowOrder() {
        val custom = listOf(CATEGORY_ICON, TITLE, HIGH_LABEL, DUE, CHECKBOX)
        val json = Gson().toJson(WidgetSettings(rowOrder = custom))
        assertEquals(custom, WidgetSettingsManager.parseJson(json).rowOrder)
    }

    @Test
    fun stateJsonWithBrokenRowOrderIsRepaired() {
        assertEquals(
            RowElement.DEFAULT_ORDER,
            WidgetSettingsManager.parseJson("""{"rowOrder":null}""").rowOrder
        )
        assertEquals(
            listOf(DUE, CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE),
            WidgetSettingsManager.parseJson("""{"rowOrder":["DUE","NOT_AN_ELEMENT","DUE"]}""").rowOrder
        )
    }

    // Moving an element

    @Test
    fun moveShiftsTheElementsBetween() {
        val order = RowElement.DEFAULT_ORDER
        assertEquals(listOf(CATEGORY_ICON, CHECKBOX, HIGH_LABEL, TITLE, DUE), RowElement.move(order, 0, 1))
        assertEquals(listOf(DUE, CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE), RowElement.move(order, 4, 0))
        assertEquals(listOf(CATEGORY_ICON, HIGH_LABEL, TITLE, DUE, CHECKBOX), RowElement.move(order, 0, 4))
    }

    @Test
    fun moveOutOfRangeChangesNothing() {
        val order = RowElement.DEFAULT_ORDER
        assertSame(order, RowElement.move(order, 0, -1))
        assertSame(order, RowElement.move(order, 4, 5))
        assertSame(order, RowElement.move(order, 2, 2))
    }

    // What one row draws

    @Test
    fun highPriorityItemWithIconAndDueDrawsEverythingInOrder() {
        assertEquals(
            listOf(CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE, DUE),
            RowLayout.visible(RowElement.DEFAULT_ORDER, hasIcon = true, showHigh = true, hasDue = true)
        )
    }

    @Test
    fun plainItemDrawsOnlyCheckboxAndTitle() {
        assertEquals(
            listOf(CHECKBOX, TITLE),
            RowLayout.visible(RowElement.DEFAULT_ORDER, hasIcon = false, showHigh = false, hasDue = false)
        )
    }

    @Test
    fun highLabelFollowsTheIconWhenBothShow() {
        val row = RowLayout.visible(RowElement.DEFAULT_ORDER, hasIcon = true, showHigh = true, hasDue = false)
        assertEquals(row.indexOf(CATEGORY_ICON) + 1, row.indexOf(HIGH_LABEL))
        assertEquals(0, row.indexOf(CHECKBOX))
    }

    @Test
    fun customOrderIsFollowed() {
        val custom = listOf(DUE, HIGH_LABEL, TITLE, CATEGORY_ICON, CHECKBOX)
        assertEquals(custom, RowLayout.visible(custom, hasIcon = true, showHigh = true, hasDue = true))
        assertEquals(
            listOf(TITLE, CATEGORY_ICON, CHECKBOX),
            RowLayout.visible(custom, hasIcon = true, showHigh = false, hasDue = false)
        )
    }

    @Test
    fun aRowNeverNeedsMoreThanTenGlanceChildren() {
        // Elements plus the spacers between them; a Glance Row holds 10 children.
        val row = RowLayout.visible(RowElement.DEFAULT_ORDER, hasIcon = true, showHigh = true, hasDue = true)
        assertEquals(9, row.size * 2 - 1)
    }

    // Spacing

    @Test
    fun spacingAroundTheCheckboxIsTight() {
        assertEquals(2, RowLayout.gapDp(CHECKBOX, CATEGORY_ICON))
        assertEquals(2, RowLayout.gapDp(CATEGORY_ICON, CHECKBOX))
        assertEquals(6, RowLayout.gapDp(CHECKBOX, TITLE))
        assertEquals(6, RowLayout.gapDp(CATEGORY_ICON, HIGH_LABEL))
        assertEquals(6, RowLayout.gapDp(HIGH_LABEL, TITLE))
        assertEquals(8, RowLayout.gapDp(TITLE, DUE))
        assertEquals(8, RowLayout.gapDp(DUE, TITLE))
    }

    @Test
    fun edgePaddingIsZeroOnlyForTheCheckbox() {
        assertEquals(0, RowLayout.edgePaddingDp(CHECKBOX))
        assertEquals(6, RowLayout.edgePaddingDp(TITLE))
        assertEquals(6, RowLayout.edgePaddingDp(DUE))
        assertEquals(6, RowLayout.edgePaddingDp(null))
    }
}
