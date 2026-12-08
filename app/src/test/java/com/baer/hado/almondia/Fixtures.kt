package com.baer.hado.almondia

import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.google.gson.JsonParser
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

object Fixtures {
    val ZONE: ZoneId = ZoneId.of("America/Los_Angeles")

    /** Wed 2026-12-09 10:00 in Los Angeles. */
    val CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-09T18:00:00Z"), ZONE)

    data class Live(val list: String, val item: TodoItem)

    fun live(): List<Live> {
        val text = checkNotNull(Fixtures::class.java.getResourceAsStream("/live_items_redacted.json")) {
            "fixture missing"
        }.bufferedReader().use { it.readText() }
        return JsonParser.parseString(text).asJsonArray.map {
            val o = it.asJsonObject
            Live(
                o["list"].asString,
                TodoItem(
                    uid = o["uid"].asString,
                    summary = o["summary"].asString,
                    status = if (o["status"].asString == "completed") TodoItemStatus.COMPLETED else TodoItemStatus.NEEDS_ACTION,
                    description = o.get("description")?.takeIf { d -> !d.isJsonNull }?.asString,
                    due = o.get("due")?.takeIf { d -> !d.isJsonNull }?.asString
                )
            )
        }
    }

    fun item(
        uid: String,
        summary: String = uid,
        due: String? = null,
        description: String? = null,
        completed: Boolean = false
    ) = TodoItem(
        uid = uid,
        summary = summary,
        status = if (completed) TodoItemStatus.COMPLETED else TodoItemStatus.NEEDS_ACTION,
        description = description,
        due = due
    )
}
