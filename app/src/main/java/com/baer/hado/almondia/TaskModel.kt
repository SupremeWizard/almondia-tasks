package com.baer.hado.almondia

import com.baer.hado.data.model.TodoItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

enum class TaskType(val headerValue: String) {
    TASK("Task"), REMINDER("Reminder"), ALARM("Alarm");

    companion object {
        fun fromHeader(value: String?): TaskType? =
            entries.firstOrNull { it.headerValue.equals(value?.trim(), ignoreCase = true) }
    }
}

enum class TaskPriority(val headerValue: String, val rank: Int) {
    HIGH("High", 0), MEDIUM("Medium", 1), LOW("Low", 2);

    companion object {
        fun fromHeader(value: String?): TaskPriority? =
            entries.firstOrNull { it.headerValue.equals(value?.trim(), ignoreCase = true) }
    }
}

/** A due value resolved in a zone. [hasTime] false means a date-only due. */
data class Due(val date: LocalDate, val dateTime: LocalDateTime?) {
    val hasTime: Boolean get() = dateTime != null

    /** Date-only dues sort as the end of that day. */
    val sortKey: LocalDateTime get() = dateTime ?: date.atTime(LocalTime.MAX)

    companion object {
        /** Offset datetimes are converted to [zone]; naive datetimes and dates are taken as they are. */
        fun parse(raw: String?, zone: ZoneId): Due? {
            val s = raw?.trim().orEmpty()
            if (s.isEmpty()) return null
            val normalized = s.replace(' ', 'T')
            return try {
                if (!normalized.contains('T')) {
                    Due(LocalDate.parse(normalized), null)
                } else if (normalized.endsWith("Z") || Regex(".*[+-]\\d{2}:?\\d{2}$").matches(normalized)) {
                    val local = OffsetDateTime.parse(normalized).atZoneSameInstant(zone).toLocalDateTime()
                    Due(local.toLocalDate(), local)
                } else {
                    val local = LocalDateTime.parse(normalized)
                    Due(local.toLocalDate(), local)
                }
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }
}

/** A to-do item with its parsed Almondia header, as the widget and the filters see it. */
data class ParsedTask(
    val entityId: String,
    val listName: String,
    val item: TodoItem,
    val meta: AlmondiaMeta.ParsedMeta,
    val due: Due?,
    val type: TaskType,
    val priority: TaskPriority,
    val added: LocalDate?,
    /** Raw `Assigned` value such as `person.ophir` or `claude`, null when absent or blank. */
    val assigned: String?,
    /** `Created` header (who created the item), null when absent. */
    val created: String?,
    /** `For` header (the person an alarm or reminder is for, when not the assignee), null when absent. */
    val forPerson: String?,
    val repeat: Boolean,
    /** `Color` header as a hex string, null when absent. */
    val color: String?,
    val subtitle: String?
) {
    val uid: String get() = item.uid
    val title: String get() = item.summary
    val isCompleted: Boolean get() = item.isCompleted

    companion object {
        fun from(entityId: String, listName: String, item: TodoItem, zone: ZoneId): ParsedTask {
            val meta = AlmondiaMeta.parse(item.description)
            val due = Due.parse(item.due, zone)
            val explicitType = TaskType.fromHeader(meta["Type"])
            val type = explicitType ?: if (due?.hasTime == true) TaskType.REMINDER else TaskType.TASK
            return ParsedTask(
                entityId = entityId,
                listName = listName,
                item = item,
                meta = meta,
                due = due,
                type = type,
                priority = TaskPriority.fromHeader(meta["Priority"]) ?: TaskPriority.MEDIUM,
                added = meta["Added"]?.let { try { LocalDate.parse(it) } catch (_: DateTimeParseException) { null } },
                assigned = meta["Assigned"]?.takeIf { it.isNotEmpty() },
                created = meta["Created"]?.takeIf { it.isNotEmpty() },
                forPerson = meta["For"]?.takeIf { it.isNotEmpty() },
                repeat = !meta["Repeat"].isNullOrEmpty(),
                color = meta["Color"]?.takeIf { it.isNotEmpty() },
                subtitle = meta.notes.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            )
        }
    }
}
