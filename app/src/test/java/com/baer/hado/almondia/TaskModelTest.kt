package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskModelTest {
    private fun parsed(due: String?, description: String?) =
        ParsedTask.from("todo.personal", "Personal", Fixtures.item("u", due = due, description = description), Fixtures.ZONE)

    // Test 3
    @Test
    fun missingTypeWithDueTimeIsReminder() {
        assertEquals(TaskType.REMINDER, parsed("2026-12-09T11:45:00-08:00", "Priority: High").type)
        assertEquals(TaskType.REMINDER, parsed("2026-12-09T11:45:00", null).type)
    }

    @Test
    fun missingTypeWithDateOnlyOrNoDueIsTask() {
        assertEquals(TaskType.TASK, parsed("2026-12-09", "Priority: High").type)
        assertEquals(TaskType.TASK, parsed(null, null).type)
    }

    @Test
    fun explicitTypeWinsOverInference() {
        assertEquals(TaskType.TASK, parsed("2026-12-09T11:45:00-08:00", "Type: Task").type)
        assertEquals(TaskType.ALARM, parsed(null, "Type: alarm").type)
    }

    @Test
    fun defaultsAndFields() {
        val t = parsed(null, "Assigned: claude\nRepeat: weekly\nColor: #C8102E\n\nFirst line\nsecond")
        assertEquals(TaskPriority.MEDIUM, t.priority)
        assertEquals("claude", t.assigned)
        assertEquals(true, t.repeat)
        assertEquals("#C8102E", t.color)
        assertEquals("First line", t.subtitle)
        assertNull(parsed(null, "Priority: Low").subtitle)
        assertEquals("plain note", parsed(null, "plain note").subtitle)
    }

    @Test
    fun offsetDueIsConvertedToZone() {
        val due = Due.parse("2026-12-10T03:00:00Z", Fixtures.ZONE)!!
        assertEquals("2026-12-09T19:00", due.dateTime.toString())
        assertEquals("2026-12-09", due.date.toString())
    }

    @Test
    fun colorsAndInitials() {
        assertEquals(0xFFC8102E.toInt(), HexColor.parse("#C8102E"))
        assertEquals(0xFFAABBCC.toInt(), HexColor.parse("#abc"))
        assertNull(HexColor.parse("red"))
        val map = CategoryColors.parse("""{"finance":"#43d68b","home_lab":"#a98bff","bad":"x"}""")
        assertEquals("#43d68b", CategoryColors.forList(map, "todo.finance"))
        assertNull(CategoryColors.forList(map, "todo.bad"))
        assertNull(CategoryColors.forList(map, "todo.unknown"))
        assertEquals(emptyMap<String, String>(), CategoryColors.parse("not json"))
        assertEquals(emptyMap<String, String>(), CategoryColors.parse(null))
        val persons = listOf(Person("person.ophir", "Ophir Joshua", "u1"))
        assertEquals("OJ", Persons.initials("person.ophir", persons))
        assertEquals("C", Persons.initials("claude", persons))
        assertEquals("A", Persons.initials("person.amit", persons))
    }
}
