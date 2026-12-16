package com.baer.hado.widget

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLogicTest {

    // openItemsIn one-time switch to the app's editor

    @Test
    fun neverSavedOpensInApp() {
        assertEquals(WidgetSettings.OpenItemsIn.APP, WidgetSettingsManager.openItemsInAfterMigration(null, alreadyMigrated = false))
        assertEquals(WidgetSettings.OpenItemsIn.APP, WidgetSettingsManager.openItemsInAfterMigration(null, alreadyMigrated = true))
    }

    @Test
    fun savedBeforeThisVersionSwitchesToApp() {
        assertEquals(
            WidgetSettings.OpenItemsIn.APP,
            WidgetSettingsManager.openItemsInAfterMigration(WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS, alreadyMigrated = false)
        )
        assertEquals(
            WidgetSettings.OpenItemsIn.APP,
            WidgetSettingsManager.openItemsInAfterMigration(WidgetSettings.OpenItemsIn.APP, alreadyMigrated = false)
        )
    }

    @Test
    fun choiceMadeAfterTheSwitchIsKept() {
        assertEquals(
            WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS,
            WidgetSettingsManager.openItemsInAfterMigration(WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS, alreadyMigrated = true)
        )
        assertEquals(
            WidgetSettings.OpenItemsIn.APP,
            WidgetSettingsManager.openItemsInAfterMigration(WidgetSettings.OpenItemsIn.APP, alreadyMigrated = true)
        )
    }

    // Defaults and the widget-state JSON

    @Test
    fun newWidgetDefaults() {
        val s = WidgetSettings()
        assertEquals(WidgetSettings.OpenItemsIn.APP, s.openItemsIn)
        assertFalse(s.showDescription)
        assertTrue(s.showListIcons)
    }

    @Test
    fun stateJsonWithoutKeysOpensInAppAndHidesDescription() {
        val s = WidgetSettingsManager.parseJson("""{"layout":"AGENDA","assignedFilter":"ME"}""")
        assertEquals(WidgetSettings.OpenItemsIn.APP, s.openItemsIn)
        assertFalse(s.showDescription)
    }

    @Test
    fun stateJsonKeepsExplicitValues() {
        val s = WidgetSettingsManager.parseJson("""{"openItemsIn":"TASKS_AND_REMINDERS","showDescription":true}""")
        assertEquals(WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS, s.openItemsIn)
        assertTrue(s.showDescription)
    }

    // Notes under the title

    @Test
    fun descriptionNotesSkipTheHeaderBlock() {
        assertEquals(
            "Call the plumber\nAsk about the valve",
            widgetDescriptionNotes("Priority: High\nAdded: 2026-12-01\nType: Task\n\nCall the plumber\nAsk about the valve")
        )
    }

    @Test
    fun descriptionWithoutHeaderIsAllNotes() {
        assertEquals("Just some notes", widgetDescriptionNotes("Just some notes"))
    }

    @Test
    fun descriptionNotesAreTrimmed() {
        assertEquals("Notes", widgetDescriptionNotes("Priority: Low\r\n\r\n  Notes  \r\n"))
    }

    @Test
    fun blankOrHeaderOnlyDescriptionShowsNothing() {
        assertNull(widgetDescriptionNotes(null))
        assertNull(widgetDescriptionNotes(""))
        assertNull(widgetDescriptionNotes("   \n "))
        assertNull(widgetDescriptionNotes("Priority: High\nAdded: 2026-12-01"))
        assertNull(widgetDescriptionNotes("Priority: High\n\n   \n"))
    }

    // Editor list picker payload

    @Test
    fun candidateListsUseTheEditorKeysInDisplayOrder() {
        val json = EditorListCandidate.toJson(
            listOf(
                WidgetListData("todo.home", "Home", emptyList(), supportedFeatures = 127),
                WidgetListData("todo.personal", "Personal", emptyList(), supportedFeatures = null)
            )
        )
        val array = JsonParser.parseString(json).asJsonArray
        assertEquals(2, array.size())
        val first = array[0].asJsonObject
        assertEquals("todo.home", first["entity_id"].asString)
        assertEquals("Home", first["name"].asString)
        assertEquals(127, first["supported_features"].asInt)
        val second = array[1].asJsonObject
        assertEquals("todo.personal", second["entity_id"].asString)
        assertEquals(0, second["supported_features"].asInt)
    }
}
