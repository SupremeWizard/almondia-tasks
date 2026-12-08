package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlmondiaMetaTest {

    // Test 1
    @Test
    fun roundTripOnAllLiveItems() {
        val items = Fixtures.live()
        assertEquals(33, items.size)
        for ((_, item) in items) {
            val description = item.description
            if (description == null) continue
            assertEquals(item.uid, description, AlmondiaMeta.compose(AlmondiaMeta.parse(description)))
            assertEquals(item.uid, description, AlmondiaMeta.parse(description).toText())
        }
    }

    @Test
    fun liveItemsExposeHeadersAndNotes() {
        val first = Fixtures.live().first().item
        val meta = AlmondiaMeta.parse(first.description)
        assertEquals("Medium", meta["Priority"])
        assertEquals("person.ophir", meta["Assigned"])
        assertEquals("Alarm", meta["Type"])
        assertEquals("Lorem ipsum dolor sit amet, consectetur adipiscing elit.", meta.notes)
    }

    // Test 2
    @Test
    fun noHeaderDescriptionIsAllNotes() {
        val text = "Buy milk\nPriority: High\n\nmore"
        val meta = AlmondiaMeta.parse(text)
        assertFalse(meta.hasHeaders)
        assertEquals(text, meta.notes)
        assertEquals(text, meta.toText())
    }

    @Test
    fun headerWithoutNotes() {
        val text = "Priority: High\nType: Task"
        val meta = AlmondiaMeta.parse(text)
        assertEquals(listOf("Priority" to "High", "Type" to "Task"), meta.headers)
        assertEquals("", meta.notes)
        assertEquals(text, meta.toText())
        assertEquals(text + "\n", AlmondiaMeta.parse(text + "\n").toText())
    }

    @Test
    fun unknownKeysKeptVerbatimAndInOrder() {
        val text = "Zeta: 1\nPriority: Low\nX-Custom: a: b\nAdded: 2026-01-02\n\nnotes here\nline two"
        val meta = AlmondiaMeta.parse(text)
        assertEquals(listOf("Zeta", "Priority", "X-Custom", "Added"), meta.headers.map { it.first })
        assertEquals("a: b", meta["X-Custom"])
        assertEquals("notes here\nline two", meta.notes)
        assertEquals(text, meta.toText())
        val edited = meta.withNotes("changed")
        assertEquals("Zeta: 1\nPriority: Low\nX-Custom: a: b\nAdded: 2026-01-02\n\nchanged", edited)
    }

    @Test
    fun crlfInputRoundTripsAndKeepsLineEndings() {
        val text = "Priority: High\r\nType: Task\r\n\r\nfirst\r\nsecond"
        val meta = AlmondiaMeta.parse(text)
        assertEquals(listOf("Priority" to "High", "Type" to "Task"), meta.headers)
        assertEquals("first\r\nsecond", meta.notes)
        assertEquals(text, meta.toText())
        assertEquals("Priority: High\r\nType: Task\r\n\r\nnew", meta.withNotes("new"))
    }

    @Test
    fun headerRegexRequiresCapitalKeyAndSpaceAfterColon() {
        assertFalse(AlmondiaMeta.parse("priority: high\n\nx").hasHeaders)
        assertFalse(AlmondiaMeta.parse("Priority:high").hasHeaders)
        assertTrue(AlmondiaMeta.parse("Repeat: weekly").hasHeaders)
        assertTrue(AlmondiaMeta.parse("Some-Key: v").hasHeaders)
    }

    @Test
    fun emptyAndNull() {
        assertEquals("", AlmondiaMeta.parse(null).notes)
        assertEquals("", AlmondiaMeta.parse("").toText())
        assertEquals("only notes", AlmondiaMeta.parse(null).withNotes("only notes"))
    }

    @Test
    fun withNotesCanAddAndClearNotes() {
        val meta = AlmondiaMeta.parse("Priority: High")
        assertEquals("Priority: High\n\nhello", meta.withNotes("hello"))
        val cleared = AlmondiaMeta.parse("Priority: High\n\nhello").withNotes("")
        assertEquals("Priority: High", cleared)
    }

    @Test
    fun composeStandardForm() {
        assertEquals("A: 1\nB: 2\n\nn", AlmondiaMeta.compose(listOf("A" to "1", "B" to "2"), "n"))
        assertEquals("A: 1", AlmondiaMeta.compose(listOf("A" to "1"), ""))
        assertEquals("n", AlmondiaMeta.compose(emptyList(), "n"))
    }
}
