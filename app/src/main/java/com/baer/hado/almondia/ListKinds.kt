package com.baer.hado.almondia

import com.google.gson.Gson
import com.google.gson.JsonObject

/**
 * What a to-do entity is used for. Tasks & Reminders keeps three kinds side by side: task lists (the
 * agenda), live checklists (Packing, the Mealie grocery list) and checklist templates. Only task lists
 * belong in the agenda, the By list layout, the task list picker and the overdue notifications.
 */
enum class ListKind { TASKS, CHECKLIST, TEMPLATE }

/**
 * The entity sets Home Assistant reports for the two labels and the Mealie integration. The REST states
 * API carries neither labels nor the platform, so they come from one `POST /api/template` call.
 */
data class ListKindSets(
    val checklists: Set<String> = emptySet(),
    val templates: Set<String> = emptySet(),
    val mealie: Set<String> = emptySet()
)

object ListKinds {

    const val CHECKLIST_LABEL = "checklist"
    const val TEMPLATE_LABEL = "checklist_template"

    /** Mealie names its shopping-list entities `todo.mealie_<list>`; used when the sets are not known. */
    private const val MEALIE_PREFIX = "todo.mealie_"

    /** Body for `POST /api/template`. The answer is one JSON object with the three sets. */
    val TEMPLATE: String =
        "{{ {'checklist': label_entities('$CHECKLIST_LABEL') | select('match', '^todo\\\\.') | list," +
            " 'template': label_entities('$TEMPLATE_LABEL') | select('match', '^todo\\\\.') | list," +
            " 'mealie': integration_entities('mealie') | select('match', '^todo\\\\.') | list} | to_json }}"

    fun requestBody(gson: Gson = Gson()): String = gson.toJson(mapOf("template" to TEMPLATE))

    /** The sets from the rendered template, or null when the text is not the expected object. */
    fun parse(rendered: String?, gson: Gson = Gson()): ListKindSets? {
        if (rendered.isNullOrBlank()) return null
        return try {
            val root = gson.fromJson(rendered.trim(), JsonObject::class.java) ?: return null
            if (!root.has("checklist") && !root.has("template") && !root.has("mealie")) return null
            fun set(name: String): Set<String> {
                val array = root.get(name)?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptySet()
                return array.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }
                    .filter { it.startsWith("todo.") }
                    .toSet()
            }
            ListKindSets(set("checklist"), set("template"), set("mealie"))
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The kind of [entityId]. A template label wins over a checklist label (a template is never a live
     * list). With no sets known yet, only the Mealie naming rule applies, so a Mealie list never reaches
     * the agenda on a first refresh or for a user who can't render templates.
     */
    fun kindOf(entityId: String, sets: ListKindSets?): ListKind = when {
        sets != null && entityId in sets.templates -> ListKind.TEMPLATE
        sets != null && (entityId in sets.checklists || entityId in sets.mealie) -> ListKind.CHECKLIST
        entityId.startsWith(MEALIE_PREFIX) -> ListKind.CHECKLIST
        else -> ListKind.TASKS
    }

    fun isTaskList(entityId: String, sets: ListKindSets?): Boolean = kindOf(entityId, sets) == ListKind.TASKS

    /** Stored form of a [ListKind] on a list; null (older saved state) reads as a task list. */
    fun storedName(kind: ListKind): String? = if (kind == ListKind.TASKS) null else kind.name.lowercase()

    fun fromStored(stored: String?): ListKind = when (stored) {
        "checklist" -> ListKind.CHECKLIST
        "template" -> ListKind.TEMPLATE
        else -> ListKind.TASKS
    }
}
