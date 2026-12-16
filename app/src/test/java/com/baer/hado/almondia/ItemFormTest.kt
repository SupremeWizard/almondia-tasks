package com.baer.hado.almondia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ItemFormTest {

    private val today: LocalDate = LocalDate.now(Fixtures.CLOCK)

    @Test
    fun roundTripUnchangedIsByteIdenticalOnAllLiveItems() {
        for ((_, item) in Fixtures.live()) {
            val form = ItemForm.fromItem(item)
            assertEquals(item.uid, item.description, form.toDescription(item))
        }
    }

    @Test
    fun roundTripUnchangedKeepsCrlfTrailingNewlineAndUnknownKeys() {
        val texts = listOf(
            "Priority: High\r\nX-Custom: a: b\r\nAdded: 2026-01-02\r\n\r\nnotes\r\nline two\r\n",
            "Priority: Low\n",
            "Priority: Low",
            "Zeta: 1\nRepeat: every 2 weeks\nAssigned:  person.amit \n\n\n  indented notes",
            "just notes\nPriority: High",
            ""
        )
        for (text in texts) {
            val item = Fixtures.item("u", description = text, due = "2026-12-10T09:00:00")
            val expected = text.ifEmpty { null }
            assertEquals(text, expected, ItemForm.fromItem(item).toDescription(item))
        }
        val none = Fixtures.item("n")
        assertNull(ItemForm.fromItem(none).toDescription(none))
    }

    @Test
    fun changingPriorityOnlyChangesThatLine() {
        val text = "Priority: Medium\nAdded: 2026-12-02\nAssigned: person.ophir\nType: Alarm\nRing: office\n" +
            "Color: #C8102E\nIcon: mdi:alarm\nSong: Example Song - Example Artist\n\nLorem ipsum\n\n- a list"
        val item = Fixtures.item("u", description = text)
        val edited = ItemForm.fromItem(item).copy(priority = TaskPriority.HIGH).toDescription(item)
        assertEquals(text.replace("Priority: Medium", "Priority: High"), edited)
    }

    @Test
    fun changingPriorityKeepsCrlfAndSeparator() {
        val text = "Priority: Low\r\nZeta: x\r\n\r\nnotes\r\n"
        val item = Fixtures.item("u", description = text)
        val edited = ItemForm.fromItem(item).copy(priority = TaskPriority.HIGH).toDescription(item)
        assertEquals("Priority: High\r\nZeta: x\r\n\r\nnotes\r\n", edited)
    }

    @Test
    fun newHeaderGoesInCardOrderAndSessionStaysLast() {
        val text = "Priority: Medium\nAdded: 2026-12-02\nAssigned: person.amit\nSession: https://example.invalid/s\n\nnotes"
        val item = Fixtures.item("u", description = text)
        val form = ItemForm.fromItem(item)
        assertEquals(
            "Priority: Medium\nAdded: 2026-12-02\nAssigned: person.amit\nType: Reminder\nSession: https://example.invalid/s\n\nnotes",
            form.copy(type = TaskType.REMINDER).toDescription(item)
        )
        assertEquals(
            "Priority: Medium\nAdded: 2026-12-02\nAssigned: person.amit\nRepeat: weekly\nSession: https://example.invalid/s\n\nnotes",
            form.copy(repeat = "weekly").toDescription(item)
        )
    }

    @Test
    fun clearingAssignedAndRepeatRemovesTheirLines() {
        val text = "Priority: Low\nAssigned: person.amit\nRepeat: weekly\nColor: #fff\n\nn"
        val item = Fixtures.item("u", description = text)
        val edited = ItemForm.fromItem(item).copy(assigned = null, repeat = "  ").toDescription(item)
        assertEquals("Priority: Low\nColor: #fff\n\nn", edited)
    }

    @Test
    fun changingAssignedReplacesInPlace() {
        val text = "Priority: Low\nAssigned: person.amit\nType: Task"
        val item = Fixtures.item("u", description = text)
        assertEquals(
            "Priority: Low\nAssigned: claude\nType: Task",
            ItemForm.fromItem(item).copy(assigned = "claude").toDescription(item)
        )
    }

    @Test
    fun addNotesToHeaderlessItem() {
        val item = Fixtures.item("u", description = null)
        assertEquals("Buy milk", ItemForm.fromItem(item).copy(notes = "Buy milk").toDescription(item))

        val plain = Fixtures.item("p", description = "old notes")
        assertEquals("old notes\nmore", ItemForm.fromItem(plain).copy(notes = "old notes\nmore").toDescription(plain))
    }

    @Test
    fun addNotesToItemWithHeadersButNoNotes() {
        val item = Fixtures.item("u", description = "Priority: High\nType: Task")
        assertEquals(
            "Priority: High\nType: Task\n\nnew notes",
            ItemForm.fromItem(item).copy(notes = "new notes").toDescription(item)
        )
    }

    @Test
    fun headerlessItemGetsOnlyTheChangedHeader() {
        val item = Fixtures.item("u", description = "some notes")
        assertEquals(
            "Priority: High\n\nsome notes",
            ItemForm.fromItem(item).copy(priority = TaskPriority.HIGH).toDescription(item)
        )
    }

    @Test
    fun typeIsWrittenWhenNewDueWouldChangeTheInference() {
        // No Type line, due with a time: shown as Reminder. Dropping the time keeps Reminder explicitly.
        val item = Fixtures.item("u", due = "2026-12-10T09:00:00", description = "Priority: High")
        val form = ItemForm.fromItem(item)
        assertEquals(TaskType.REMINDER, form.type)
        assertEquals("Priority: High\nType: Reminder", form.copy(due = "2026-12-10").toDescription(item))
        // Same due: nothing changes.
        assertEquals("Priority: High", form.copy(due = "2026-12-10T10:00:00").toDescription(item))
    }

    @Test
    fun formReadsHeaders() {
        val item = Fixtures.item(
            "u",
            due = "2026-12-10",
            description = "Priority: low\nAssigned: claude\nRepeat: weekly\nType: alarm\nRing: office\n\nfirst\nsecond"
        )
        val form = ItemForm.fromItem(item)
        assertEquals(TaskPriority.LOW, form.priority)
        assertEquals(TaskType.ALARM, form.type)
        assertEquals("claude", form.assigned)
        assertEquals("weekly", form.repeat)
        assertEquals("first\nsecond", form.notes)
        assertEquals("2026-12-10", form.due)
        assertEquals(listOf("Ring" to "office"), ItemForm.otherHeaders(item.description))
    }

    @Test
    fun newItemDefaultsMatchQuickAdd() {
        val form = ItemForm.newItem(TaskPriority.MEDIUM, TaskType.TASK, "person.amit")
        assertEquals(QuickAddHeader.build(today, "person.amit"), form.newItemDescription(today, "person.amit"))
        assertEquals(
            QuickAddHeader.build(today, "person.amit", "bring the form", TaskPriority.HIGH, TaskType.REMINDER),
            form.copy(priority = TaskPriority.HIGH, type = TaskType.REMINDER, notes = " bring the form\n")
                .newItemDescription(today, "person.amit")
        )
        assertEquals(
            "Priority: Medium\nAdded: 2026-12-09\nType: Task",
            ItemForm.newItem().newItemDescription(today, null)
        )
        assertEquals(
            "Priority: Low\nAdded: 2026-12-09\nCreated: person.amit\nAssigned: person.ophir\nType: Alarm\nRepeat: daily\n\nn",
            ItemForm.newItem(TaskPriority.LOW, TaskType.ALARM, "person.ophir").copy(repeat = "daily", notes = "n")
                .newItemDescription(today, "person.amit")
        )
    }
}
