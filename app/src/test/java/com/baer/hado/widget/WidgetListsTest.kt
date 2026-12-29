package com.baer.hado.widget

import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetListsTest {

    private fun item(uid: String, summary: String = "Item $uid", notes: String = "") =
        TodoItem(uid, summary, TodoItemStatus.NEEDS_ACTION, description = "Priority: High\n\n$notes", due = "2026-12-24")

    private val home = WidgetListData("todo.home", "Home", listOf(item("a"), item("b")), supportedFeatures = 127)
    private val lab = WidgetListData("todo.home_lab", "Home Lab", listOf(item("c")), supportedFeatures = 95)
    private val shopping = WidgetListData("todo.shopping", "Shopping", emptyList(), supportedFeatures = null)
    private val all = listOf(home, lab, shopping)

    // State JSON

    @Test
    fun listsRoundTripThroughTheStateJson() {
        assertEquals(all, WidgetLists.parse(Gson().toJson(all)))
    }

    @Test
    fun missingOrBrokenStateGivesNoLists() {
        assertEquals(emptyList<WidgetListData>(), WidgetLists.parse(null))
        assertEquals(emptyList<WidgetListData>(), WidgetLists.parse(""))
        assertEquals(emptyList<WidgetListData>(), WidgetLists.parse("not json"))
        assertEquals(emptyList<WidgetListData>(), WidgetLists.parse("null"))
    }

    // Which lists a widget shows

    @Test
    fun noSelectionShowsEveryListInStateOrder() {
        assertEquals(all, WidgetLists.shown(all, WidgetSettings()))
    }

    @Test
    fun selectionAndOrderAreApplied() {
        val settings = WidgetSettings(
            selectedListIds = setOf("todo.home", "todo.home_lab"),
            listOrder = listOf("todo.home_lab", "todo.home")
        )
        assertEquals(listOf(lab, home), WidgetLists.shown(all, settings))
    }

    @Test
    fun listsMissingFromTheOrderGoLast() {
        val settings = WidgetSettings(listOrder = listOf("todo.shopping"))
        assertEquals(listOf(shopping, home, lab), WidgetLists.shown(all, settings))
    }

    // Checklists and templates are never shown as tasks

    private val packing = WidgetListData("todo.packing", "Packing", listOf(item("p")), supportedFeatures = 127, kind = "checklist")
    private val basics = WidgetListData("todo.packing_basics", "Packing basics", listOf(item("t")), kind = "template")
    private val withLists = listOf(home, packing, lab, basics, shopping)

    @Test
    fun noSelectionShowsTaskListsOnly() {
        assertEquals(all, WidgetLists.shown(withLists, WidgetSettings()))
    }

    @Test
    fun aSelectionThatNamesAListStillLeavesItOut() {
        val settings = WidgetSettings(selectedListIds = setOf("todo.home", "todo.packing", "todo.packing_basics"))
        assertEquals(listOf(home), WidgetLists.shown(withLists, settings))
    }

    @Test
    fun theKindSurvivesTheStateJsonAndOlderStateReadsAsTasks() {
        assertEquals(withLists, WidgetLists.parse(Gson().toJson(withLists)))
        val older = WidgetLists.parse("[{\"entityId\":\"todo.home\",\"name\":\"Home\",\"items\":[]}]")
        assertTrue(older.single().isTaskList)
    }

    // Finding the tapped item

    @Test
    fun tappedItemIsFoundWithItsList() {
        val found = WidgetLists.find(all, "todo.home", "b")
        assertEquals(home, found?.first)
        assertEquals("b", found?.second?.uid)
    }

    @Test
    fun itemThatLeftTheStateIsNotFound() {
        assertNull(WidgetLists.find(all, "todo.home", "zzz"))
        assertNull(WidgetLists.find(all, "todo.gone", "a"))
        assertNull(WidgetLists.find(emptyList(), "todo.home", "a"))
    }

    // What a row carries for a tap

    @Test
    fun rowCarriesOnlyIdsHoweverLongTheItemIs() {
        val params = viewItemParameters("todo.home_lab", "c0ffee00-fbc6-11f1-b9c5-2ccf67bb3bd7", "42").asMap()
        assertEquals(
            setOf("view_entity_id", "view_item_uid", "view_widget_id"),
            params.keys.map { it.name }.toSet()
        )
        val carried = params.entries.sumOf { it.key.name.length + it.value.toString().length }
        assertTrue("row tap payload is $carried characters", carried < 150)
    }
}
