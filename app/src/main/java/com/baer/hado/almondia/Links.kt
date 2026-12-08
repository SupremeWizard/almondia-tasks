package com.baer.hado.almondia

import java.time.LocalDate

object DeepLinks {
    const val COMPANION_PACKAGE = "io.homeassistant.companion.android"
    const val TITLE = "homeassistant://navigate/personal-reminders/reminders"

    /** Opens the item's edit panel in the Tasks & Reminders card. The uid is percent-encoded. */
    fun item(entityId: String, uid: String): String = "$TITLE#edit=$entityId:${encode(uid)}"

    /** Percent-encodes everything but unreserved characters, as UTF-8. */
    fun encode(value: String): String {
        val sb = StringBuilder()
        for (b in value.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                sb.append(ch)
            } else {
                sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
            }
        }
        return sb.toString()
    }
}

object QuickAddHeader {

    /**
     * Description for a quick-added item: header lines, then a blank line and the notes when there are any.
     * The Assigned line is left out when the user's person is unknown.
     */
    fun build(
        today: LocalDate,
        mePersonId: String?,
        notes: String? = null,
        priority: TaskPriority = TaskPriority.MEDIUM,
        type: TaskType = TaskType.TASK
    ): String {
        val headers = buildList {
            add("Priority" to priority.headerValue)
            add("Added" to today.toString())
            // Card order: Priority, Added, Created, Assigned, Session, Type, ...
            if (!mePersonId.isNullOrBlank()) add("Created" to mePersonId)
            if (!mePersonId.isNullOrBlank()) add("Assigned" to mePersonId)
            add("Type" to type.headerValue)
        }
        return AlmondiaMeta.compose(headers, notes?.trim().orEmpty())
    }
}
