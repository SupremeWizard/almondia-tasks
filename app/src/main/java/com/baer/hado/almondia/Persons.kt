package com.baer.hado.almondia

import com.baer.hado.data.model.SimpleState
import com.google.gson.JsonObject
import com.google.gson.JsonParser

data class Person(val entityId: String, val name: String, val userId: String?)

object Persons {

    /** Person entities from a `/api/states` response. */
    fun fromStates(states: List<SimpleState>): List<Person> = states
        .filter { it.entity_id.startsWith("person.") }
        .map {
            Person(
                entityId = it.entity_id,
                name = it.attributes?.get("friendly_name") as? String ?: it.entity_id.removePrefix("person."),
                userId = it.attributes?.get("user_id") as? String
            )
        }
        .sortedBy { it.name.lowercase() }

    /** The person linked to the signed-in HA user. */
    fun me(persons: List<Person>, userId: String?): Person? =
        if (userId.isNullOrEmpty()) null else persons.firstOrNull { it.userId == userId }

    /** Chip text: "OJ" for Ophir Joshua, "C" for claude. */
    fun initials(assigned: String, persons: List<Person>): String {
        val name = persons.firstOrNull { it.entityId == assigned }?.name
            ?: assigned.substringAfter('.').replace('_', ' ')
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val letters = if (words.size >= 2) words.take(2).map { it.first() } else words.take(1).map { it.first() }
        return letters.joinToString("").uppercase()
    }
}

object CategoryColors {
    const val ENTITY_ID = "input_text.reminders_category_colors"

    /** Parses the entity state JSON; anything malformed yields an empty map. */
    fun parse(state: String?): Map<String, String> {
        if (state.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JsonParser.parseString(state) as? JsonObject ?: return emptyMap()
            obj.entrySet().mapNotNull { (k, v) ->
                val hex = if (v.isJsonPrimitive) v.asString else null
                if (hex != null && HexColor.parse(hex) != null) k to hex else null
            }.toMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** Color for a list entity (`todo.finance` looks up `finance`), null when it has none. */
    fun forList(colors: Map<String, String>, entityId: String): String? =
        colors[entityId.removePrefix("todo.")]
}

object HexColor {
    /** `#RGB`, `#RRGGBB` or `#AARRGGBB` to an ARGB int, null when not a color. */
    fun parse(value: String?): Int? {
        val s = value?.trim()?.removePrefix("#") ?: return null
        if (!s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return when (s.length) {
            3 -> {
                val r = s.substring(0, 1).repeat(2); val g = s.substring(1, 2).repeat(2); val b = s.substring(2, 3).repeat(2)
                (0xFF shl 24) or (r + g + b).toInt(16)
            }
            6 -> (0xFF shl 24) or s.toInt(16)
            8 -> s.toLong(16).toInt()
            else -> null
        }
    }
}
