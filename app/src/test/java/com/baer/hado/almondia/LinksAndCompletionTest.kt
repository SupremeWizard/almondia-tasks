package com.baer.hado.almondia

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LinksAndCompletionTest {

    // Test 6
    @Test
    fun quickAddHeaderForToday() {
        val today = LocalDate.now(Fixtures.CLOCK)
        assertEquals("2026-12-09", today.toString())
        assertEquals(
            "Priority: Medium\nAdded: 2026-12-09\nCreated: person.amit\nAssigned: person.amit\nType: Task",
            QuickAddHeader.build(today, "person.amit")
        )
        assertEquals(
            "Priority: Medium\nAdded: 2026-12-09\nType: Task",
            QuickAddHeader.build(today, null)
        )
        assertEquals(
            "Priority: High\nAdded: 2026-12-09\nCreated: person.amit\nAssigned: person.amit\nType: Reminder\n\nbring the form",
            QuickAddHeader.build(today, "person.amit", "bring the form", TaskPriority.HIGH, TaskType.REMINDER)
        )
        val parsed = AlmondiaMeta.parse(QuickAddHeader.build(today, "person.amit", "n"))
        assertEquals("n", parsed.notes)
        assertEquals("person.amit", parsed["Assigned"])
    }

    @Test
    fun deepLinkEscapesUid() {
        assertEquals(
            "homeassistant://navigate/personal-reminders/reminders#edit=todo.personal:abc-123",
            DeepLinks.item("todo.personal", "abc-123")
        )
        assertEquals(
            "homeassistant://navigate/personal-reminders/reminders#edit=todo.personal:a%20b%23c%3Ad%2Fe%26f%3Dg",
            DeepLinks.item("todo.personal", "a b#c:d/e&f=g")
        )
        assertEquals("%C3%A9", DeepLinks.encode("é"))
        assertEquals("homeassistant://navigate/personal-reminders/reminders", DeepLinks.TITLE)
    }

    private class FakeApi(
        private val taskActionCode: Int?,
        private val updateCode: Int? = 200
    ) : CompletionApi {
        val calls = mutableListOf<String>()
        override suspend fun taskAction(entityId: String, uid: String, action: String): Int? {
            calls += "task_action:$entityId:$uid:$action"
            return taskActionCode
        }
        override suspend fun todoUpdateStatus(entityId: String, uid: String, status: String): Int? {
            calls += "update_item:$entityId:$uid:$status"
            return updateCode
        }
    }

    // Test 7
    @Test
    fun usesTaskActionWhenServiceExists() = runBlocking {
        val api = FakeApi(200)
        assertTrue(TaskCompletion.complete(api, "todo.personal", "u1"))
        assertEquals(listOf("task_action:todo.personal:u1:done"), api.calls)
    }

    @Test
    fun fallsBackWhenServiceMissing() = runBlocking {
        for (code in listOf(400, 404)) {
            val api = FakeApi(code)
            assertTrue(TaskCompletion.complete(api, "todo.personal", "u1"))
            assertEquals(listOf("task_action:todo.personal:u1:done", "update_item:todo.personal:u1:completed"), api.calls)
        }
    }

    @Test
    fun fallbackFailureAndOtherErrorsDoNotComplete() = runBlocking {
        assertFalse(TaskCompletion.complete(FakeApi(404, 500), "todo.p", "u"))
        assertFalse(TaskCompletion.complete(FakeApi(404, null), "todo.p", "u"))
        val serverError = FakeApi(500)
        assertFalse(TaskCompletion.complete(serverError, "todo.p", "u"))
        assertEquals(1, serverError.calls.size)
        val offline = FakeApi(null)
        assertFalse(TaskCompletion.complete(offline, "todo.p", "u"))
        assertEquals(1, offline.calls.size)
    }

    @Test
    fun reopenUsesUpstreamPath() = runBlocking {
        val api = FakeApi(200)
        assertTrue(TaskCompletion.setCompleted(api, "todo.p", "u", completed = false))
        assertEquals(listOf("update_item:todo.p:u:needs_action"), api.calls)
    }
}
