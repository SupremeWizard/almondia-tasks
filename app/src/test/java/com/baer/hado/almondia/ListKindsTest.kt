package com.baer.hado.almondia

import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListKindsTest {

    /** What Almondia's Home Assistant renders for [ListKinds.TEMPLATE] (read on 2026-12-29). */
    private val rendered = """
        {"checklist": ["todo.packing", "todo.yard_looks"],
         "template": ["todo.grocery_staples", "todo.packing_basics", "todo.packing_ski_trip", "todo.packing_international"],
         "mealie": ["todo.mealie_groceries"]}
    """.trimIndent()

    private val sets = ListKinds.parse(rendered)!!

    @Test
    fun parsesTheThreeSets() {
        assertEquals(setOf("todo.packing", "todo.yard_looks"), sets.checklists)
        assertEquals(4, sets.templates.size)
        assertEquals(setOf("todo.mealie_groceries"), sets.mealie)
    }

    @Test
    fun classifiesEachKind() {
        assertEquals(ListKind.CHECKLIST, ListKinds.kindOf("todo.packing", sets))
        assertEquals(ListKind.TEMPLATE, ListKinds.kindOf("todo.packing_basics", sets))
        assertEquals(ListKind.CHECKLIST, ListKinds.kindOf("todo.mealie_groceries", sets))
        assertEquals(ListKind.TASKS, ListKinds.kindOf("todo.home_lab", sets))
        assertEquals(ListKind.TASKS, ListKinds.kindOf("todo.shopping", sets))
    }

    @Test
    fun aTemplateLabelWinsOverAChecklistLabel() {
        val both = ListKindSets(checklists = setOf("todo.x"), templates = setOf("todo.x"))
        assertEquals(ListKind.TEMPLATE, ListKinds.kindOf("todo.x", both))
    }

    @Test
    fun mealieListsStayOutEvenBeforeTheLabelsAreKnown() {
        assertEquals(ListKind.CHECKLIST, ListKinds.kindOf("todo.mealie_groceries", null))
        assertEquals(ListKind.CHECKLIST, ListKinds.kindOf("todo.mealie_hardware", ListKindSets()))
        assertTrue(ListKinds.isTaskList("todo.packing", null))
    }

    @Test
    fun emptyOrUnexpectedAnswersAreNotSets() {
        assertNull(ListKinds.parse(null))
        assertNull(ListKinds.parse(""))
        assertNull(ListKinds.parse("not json"))
        assertNull(ListKinds.parse("[]"))
        assertNull(ListKinds.parse("{\"message\": \"401: Unauthorized\"}"))
    }

    @Test
    fun missingSetsAndNonTodoEntriesAreDropped() {
        val parsed = ListKinds.parse("{\"checklist\": [\"todo.packing\", \"sensor.x\", 3], \"template\": null}")!!
        assertEquals(setOf("todo.packing"), parsed.checklists)
        assertEquals(emptySet<String>(), parsed.templates)
        assertEquals(emptySet<String>(), parsed.mealie)
    }

    @Test
    fun storedKindRoundTrips() {
        ListKind.values().forEach { assertEquals(it, ListKinds.fromStored(ListKinds.storedName(it))) }
        assertNull(ListKinds.storedName(ListKind.TASKS))
        assertEquals(ListKind.TASKS, ListKinds.fromStored("something new"))
    }

    @Test
    fun requestBodyCarriesTheTemplate() {
        val body = JsonParser.parseString(ListKinds.requestBody(Gson())).asJsonObject
        val template = body.get("template").asString
        assertTrue(template.contains("label_entities('checklist')"))
        assertTrue(template.contains("label_entities('checklist_template')"))
        assertTrue(template.contains("integration_entities('mealie')"))
        assertTrue(template.contains("'^todo\\\\.'"))
        assertFalse(template.contains("\n"))
    }

    @Test
    fun newWidgetsNeverSelectListsOrTemplates() {
        val all = listOf(
            "todo.deliveries", "todo.finance", "todo.home_lab", "todo.shopping",
            "todo.packing", "todo.packing_basics", "todo.mealie_groceries"
        )
        assertEquals(setOf("todo.finance", "todo.home_lab"), Agenda.defaultListSelection(all, sets))
        // Before the labels are known the Mealie list is still left out.
        assertEquals(
            setOf("todo.finance", "todo.home_lab", "todo.packing", "todo.packing_basics"),
            Agenda.defaultListSelection(all, null)
        )
        // Only task lists and nothing excluded: empty, which means all task lists.
        assertEquals(emptySet<String>(), Agenda.defaultListSelection(listOf("todo.finance", "todo.packing"), sets))
    }
}
