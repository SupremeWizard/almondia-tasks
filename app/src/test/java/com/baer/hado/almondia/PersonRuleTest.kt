package com.baer.hado.almondia

import com.baer.hado.data.model.TodoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whose items a person sees: their own, and everything in a shared list. Made-up people throughout. */
class PersonRuleTest {
    private val dana = "person.dana"
    private val robin = "person.robin"

    private val items = listOf(
        Fixtures.item("danaMade", description = "Created: person.dana"),
        Fixtures.item("robinMade", description = "Created: person.robin"),
        Fixtures.item("robinForDana", description = "Created: person.robin\nFor: person.dana"),
        Fixtures.item("robinAssignedDana", description = "Created: person.robin\nAssigned: person.dana"),
        Fixtures.item("noName"),
        Fixtures.item("robinDone", description = "Created: person.robin", completed = true)
    )

    private fun shown(rule: PersonRule, list: String, always: Set<String> = emptySet()) =
        rule.split(list, items, always, TodoItem::uid) { ParsedTask.from(list, "List", it, Fixtures.ZONE) }

    @Test
    fun `a person sees what they added and what is for them`() {
        val result = shown(PersonRule(me = dana), "todo.shopping")
        assertEquals(listOf("danaMade", "robinForDana", "robinAssignedDana"), result.items.map { it.uid })
        assertEquals(3, result.hidden)
    }

    @Test
    fun `an item with no name on it counts as the first owner's`() {
        // The card's rule, kept here: an item with no Created line belongs to LEGACY_CREATOR.
        val owner = shown(PersonRule(me = LEGACY_CREATOR), "todo.shopping")
        assertTrue("noName" in owner.items.map { it.uid })
        assertFalse("noName" in shown(PersonRule(me = robin), "todo.shopping").items.map { it.uid })
    }

    @Test
    fun `a shared list shows everyone's items, and Deliveries is shared from the start`() {
        val result = shown(PersonRule(me = dana), "todo.deliveries")
        assertEquals(items.size, result.items.size)
        assertEquals(0, result.hidden)
        assertEquals(setOf("todo.deliveries"), PersonRule.DEFAULT_SHARED_LISTS)
        val picked = shown(PersonRule(me = dana, sharedListIds = setOf("todo.shopping")), "todo.shopping")
        assertEquals(0, picked.hidden)
        // Once the person picks other lists, Deliveries follows the pick too.
        assertEquals(3, shown(PersonRule(me = dana, sharedListIds = setOf("todo.shopping")), "todo.deliveries").hidden)
    }

    @Test
    fun `switched off, or with nobody known, everything shows`() {
        assertEquals(0, shown(PersonRule(onlyMine = false, me = dana), "todo.shopping").hidden)
        assertEquals(0, shown(PersonRule(me = null), "todo.shopping").hidden)
        assertFalse(PersonRule(me = null).filters("todo.shopping"))
        assertFalse(PersonRule(onlyMine = false, me = dana).filters("todo.shopping"))
        assertFalse(PersonRule(me = dana).filters("todo.deliveries"))
        assertTrue(PersonRule(me = dana).filters("todo.shopping"))
    }

    @Test
    fun `a row the person just added shows before the server has named it`() {
        val result = shown(PersonRule(me = dana), "todo.shopping", always = setOf("robinMade"))
        assertTrue("robinMade" in result.items.map { it.uid })
        assertEquals(2, result.hidden)
    }

    @Test
    fun `a list that can't hold notes shows whole`() {
        val rule = PersonRule(me = dana)
        assertEquals(0, rule.splitList("todo.simple", "Simple", holdsNotes = false, items = items).hidden)
        assertEquals(3, rule.splitList("todo.simple", "Simple", holdsNotes = true, items = items).hidden)
    }

    @Test
    fun `the order of the list is kept`() {
        val result = shown(PersonRule(me = robin), "todo.shopping")
        assertEquals(listOf("robinMade", "robinForDana", "robinAssignedDana", "robinDone"), result.items.map { it.uid })
    }

    @Test
    fun `shows answers for one item the same way`() {
        val rule = PersonRule(me = dana)
        fun task(list: String, uid: String) = ParsedTask.from(list, "List", items.first { it.uid == uid }, Fixtures.ZONE)
        assertTrue(rule.shows(task("todo.shopping", "danaMade")))
        assertFalse(rule.shows(task("todo.shopping", "robinMade")))
        assertTrue(rule.shows(task("todo.deliveries", "robinMade")))
    }
}
