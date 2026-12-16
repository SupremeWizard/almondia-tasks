package com.baer.hado.almondia

import com.baer.hado.data.model.TodoItem
import java.time.LocalDate

/**
 * The fields the item editor edits, separated from how they are stored. A description keeps its
 * header lines (see [AlmondiaMeta]); [toDescription] only touches the header lines whose form
 * field the user changed, so unknown headers, header order and the notes' formatting survive.
 *
 * [due] is in the [TodoItem.due] format: `YYYY-MM-DD`, or `YYYY-MM-DDTHH:MM:SS` (optionally with an
 * offset) when the item has a time.
 */
data class ItemForm(
    val title: String,
    val notes: String,
    val due: String?,
    val type: TaskType,
    val priority: TaskPriority,
    /** Raw `Assigned` value (`person.<id>` or `claude`), null for nobody. */
    val assigned: String?,
    /** Raw `Repeat` value such as `weekly`, null when the item does not repeat. */
    val repeat: String?
) {

    /**
     * Description for [original] edited into this form. Headers whose field did not change keep
     * their exact line; changed fields replace their line, add it in the card's header order, or
     * remove it when cleared. Returns null for an empty description.
     */
    fun toDescription(original: TodoItem): String? {
        val meta = AlmondiaMeta.parse(original.description)
        val base = fromItem(original)
        val headers = meta.headers.toMutableList()

        if (priority != base.priority) setHeader(headers, KEY_PRIORITY, priority.headerValue)

        // Type is inferred from the due when the header is missing. Write it when the user picked
        // another type, or when the new due would make the inference disagree with what they saw.
        val explicitType = TaskType.fromHeader(meta[KEY_TYPE])
        if (type != base.type || (explicitType == null && inferType(null, due) != type)) {
            setHeader(headers, KEY_TYPE, type.headerValue)
        }

        val newAssigned = assigned?.trim()?.takeIf { it.isNotEmpty() }
        if (newAssigned != base.assigned) setHeader(headers, KEY_ASSIGNED, newAssigned)

        val newRepeat = repeat?.trim()?.takeIf { it.isNotEmpty() }
        if (newRepeat != base.repeat) setHeader(headers, KEY_REPEAT, newRepeat)

        return meta.withHeaders(headers, notes).ifEmpty { null }
    }

    /**
     * Description for a new item, in the same header order quick add writes: Priority, Added,
     * Created, Assigned, Type, then Repeat, a blank line and the notes.
     */
    fun newItemDescription(today: LocalDate, createdBy: String?): String {
        val headers = buildList {
            add(KEY_PRIORITY to priority.headerValue)
            add(KEY_ADDED to today.toString())
            if (!createdBy.isNullOrBlank()) add(KEY_CREATED to createdBy)
            assigned?.trim()?.takeIf { it.isNotEmpty() }?.let { add(KEY_ASSIGNED to it) }
            add(KEY_TYPE to type.headerValue)
            repeat?.trim()?.takeIf { it.isNotEmpty() }?.let { add(KEY_REPEAT to it) }
        }
        return AlmondiaMeta.compose(headers, notes.trim())
    }

    companion object {
        const val KEY_PRIORITY = "Priority"
        const val KEY_ADDED = "Added"
        const val KEY_CREATED = "Created"
        const val KEY_ASSIGNED = "Assigned"
        const val KEY_FOR = "For"
        const val KEY_TYPE = "Type"
        const val KEY_REPEAT = "Repeat"
        const val KEY_SESSION = "Session"

        /** Headers the form edits. Every other header is shown read-only and kept as it is. */
        val EDITED_KEYS: Set<String> = setOf(KEY_PRIORITY, KEY_TYPE, KEY_ASSIGNED, KEY_REPEAT)

        /** The card's header order, used to place a header the item did not have yet. Session stays last. */
        val HEADER_ORDER: List<String> = listOf(
            KEY_PRIORITY, KEY_ADDED, KEY_CREATED, KEY_ASSIGNED, KEY_FOR, KEY_TYPE, KEY_REPEAT,
            "Ring", "Color", "Icon", "Image", "Song", "Snoozed", KEY_SESSION
        )

        /** Common `Repeat` values offered by the editor; any other stored value is kept and shown as is. */
        val REPEAT_PRESETS: List<String> = listOf("daily", "weekly", "monthly", "yearly")

        fun fromItem(item: TodoItem): ItemForm {
            val meta = AlmondiaMeta.parse(item.description)
            return ItemForm(
                title = item.summary,
                notes = meta.notes,
                due = item.due?.takeIf { it.isNotBlank() },
                type = inferType(TaskType.fromHeader(meta[KEY_TYPE]), item.due),
                priority = TaskPriority.fromHeader(meta[KEY_PRIORITY]) ?: TaskPriority.MEDIUM,
                assigned = meta[KEY_ASSIGNED]?.takeIf { it.isNotEmpty() },
                repeat = meta[KEY_REPEAT]?.takeIf { it.isNotEmpty() }
            )
        }

        fun newItem(
            priority: TaskPriority = TaskPriority.MEDIUM,
            type: TaskType = TaskType.TASK,
            assigned: String? = null
        ): ItemForm = ItemForm(
            title = "",
            notes = "",
            due = null,
            type = type,
            priority = priority,
            assigned = assigned?.takeIf { it.isNotBlank() },
            repeat = null
        )

        /** Headers the form does not edit (Added, Created, For, Ring, Color, ...), in stored order. */
        fun otherHeaders(description: String?): List<Pair<String, String>> =
            AlmondiaMeta.parse(description).headers.filter { it.first !in EDITED_KEYS }

        /** Same rule as [ParsedTask]: missing Type is Reminder for a due with a time, else Task. */
        fun inferType(explicit: TaskType?, due: String?): TaskType =
            explicit ?: if (dueHasTime(due)) TaskType.REMINDER else TaskType.TASK

        fun dueHasTime(due: String?): Boolean {
            val s = due?.trim().orEmpty()
            return s.contains('T') || (s.contains(' ') && s.length > 10)
        }

        /**
         * Sets [key] to [value] in [headers]: replaces the first line with that key, or inserts a new
         * line after the last known header that comes before it in [HEADER_ORDER]. A null value
         * removes every line with that key.
         */
        internal fun setHeader(headers: MutableList<Pair<String, String>>, key: String, value: String?) {
            if (value == null) {
                headers.removeAll { it.first == key }
                return
            }
            val existing = headers.indexOfFirst { it.first == key }
            if (existing >= 0) {
                headers[existing] = key to value
                return
            }
            val rank = HEADER_ORDER.indexOf(key).let { if (it < 0) HEADER_ORDER.size else it }
            var insertAt = 0
            headers.forEachIndexed { i, (k, _) ->
                val r = HEADER_ORDER.indexOf(k)
                if (r in 0 until rank) insertAt = i + 1
            }
            headers.add(insertAt, key to value)
        }
    }
}
