package com.baer.hado.widget

import android.content.Context
import android.util.Log
import com.baer.hado.almondia.CategoryColors
import com.baer.hado.almondia.Person
import com.baer.hado.almondia.Persons
import com.baer.hado.almondia.AssignedFilter
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.SimpleState
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Per-server cache of what Almondia reads next to the to-do lists: the person entities, the category
 * colors and the HA user id of the signed-in user. Written by the widget refresh, read by the widget
 * and by quick add. Everything here is optional; an upstream HA install simply has none of it.
 */
object AlmondiaStore {
    private const val PREFS = "almondia_data"
    private const val IDENTITY_RETRY_MS = 6 * 60 * 60 * 1000L
    private val gson = Gson()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(accountId: String?, name: String) = TokenManager.scopedKey(accountId, name)

    /** Stores persons and category colors found in a `/api/states` response. */
    fun saveFromStates(context: Context, accountId: String?, states: List<SimpleState>) {
        val persons = Persons.fromStates(states)
        val colorsState = states.firstOrNull { it.entity_id == CategoryColors.ENTITY_ID }?.state
        prefs(context).edit()
            .putString(key(accountId, "persons"), gson.toJson(persons))
            .putString(key(accountId, "colors"), gson.toJson(CategoryColors.parse(colorsState)))
            .apply()
    }

    fun persons(context: Context, accountId: String?): List<Person> = try {
        val json = prefs(context).getString(key(accountId, "persons"), null) ?: return emptyList()
        gson.fromJson<List<Person>>(json, object : TypeToken<List<Person>>() {}.type) ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    fun colors(context: Context, accountId: String?): Map<String, String> = try {
        val json = prefs(context).getString(key(accountId, "colors"), null) ?: return emptyMap()
        gson.fromJson<Map<String, String>>(json, object : TypeToken<Map<String, String>>() {}.type) ?: emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    /**
     * Looks up the signed-in HA user once per server (websocket auth/current_user) and remembers it.
     * Blocking; call from a background thread. A failed lookup is retried on the next refresh.
     */
    fun resolveMeIfNeeded(context: Context, httpClient: WidgetHttpClient) {
        val accountId = httpClient.accountId ?: return
        val k = key(accountId, "me_user_id")
        if (prefs(context).getString(k, null) != null) return
        try {
            val user = httpClient.getCurrentUserInfo() ?: return
            prefs(context).edit().putString(k, user.id).apply()
        } catch (e: Exception) {
            Log.w("HAdo", "Could not resolve the signed-in HA user", e)
        }
    }

    /** The widget owner's person entity id: matched through the HA user, else the person picked in settings. */
    fun mePersonId(context: Context, accountId: String?, settings: WidgetSettings): String? {
        val userId = prefs(context).getString(key(accountId, "me_user_id"), null)
        val matched = Persons.me(persons(context, accountId), userId)?.entityId
        return matched ?: settings.mePersonId?.takeIf { it.isNotBlank() }
    }

    /** True when the HA user could be matched to a person, so the "I am" fallback picker is not needed. */
    fun meResolved(context: Context, accountId: String?): Boolean {
        val userId = prefs(context).getString(key(accountId, "me_user_id"), null)
        return Persons.me(persons(context, accountId), userId) != null
    }

    /** The signed-in person as Home Assistant links them, with no widget to ask. Null when not matched. */
    fun mePersonId(context: Context, accountId: String?): String? {
        val userId = prefs(context).getString(key(accountId, "me_user_id"), null)
        return Persons.me(persons(context, accountId), userId)?.entityId
    }

    /** The rule the app's own list pages follow, from the saved choices and who is signed in. */
    fun personRule(context: Context, accountId: String?): com.baer.hado.almondia.PersonRule =
        com.baer.hado.almondia.PersonRule(
            onlyMine = com.baer.hado.data.local.AppPreferencesManager.loadOnlyMyItems(context),
            me = mePersonId(context, accountId),
            sharedListIds = com.baer.hado.data.local.AppPreferencesManager.loadSharedLists(context, accountId)
        )

    /**
     * Makes sure the persons and the signed-in user are known, for a phone with no ToDo widget to fetch
     * them. Blocking; call from a background thread. Returns true when something new was stored.
     */
    fun ensureIdentity(context: Context, httpClient: WidgetHttpClient): Boolean {
        val accountId = httpClient.accountId ?: return false
        if (mePersonId(context, accountId) != null) return false
        // Someone Home Assistant links to no person stays unknown, so don't ask on every page.
        val checkedKey = key(accountId, "identity_checked_at")
        val now = System.currentTimeMillis()
        if (now - prefs(context).getLong(checkedKey, 0L) < IDENTITY_RETRY_MS) return false
        prefs(context).edit().putLong(checkedKey, now).apply()
        return try {
            val json = httpClient.get("api/states")?.use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            } ?: return false
            val states: List<SimpleState> = gson.fromJson(json, object : TypeToken<List<SimpleState>>() {}.type)
            saveFromStates(context, accountId, states)
            resolveMeIfNeeded(context, httpClient)
            mePersonId(context, accountId) != null
        } catch (e: Exception) {
            Log.w("HAdo", "Could not read the persons", e)
            false
        }
    }

    fun assignedFilter(settings: WidgetSettings): AssignedFilter = AssignedFilter.parse(settings.assignedFilter)
}
