package com.baer.hado.widget

import android.content.Context
import android.util.Log
import com.baer.hado.almondia.CategoryColors
import com.baer.hado.almondia.HaAlerts
import com.baer.hado.almondia.ListKindSets
import com.baer.hado.almondia.ListKinds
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
    private const val ME_FRESH_MS = 24 * 60 * 60 * 1000L
    private val gson = Gson()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(accountId: String?, name: String) = TokenManager.scopedKey(accountId, name)

    /** Stores persons and category colors found in a `/api/states` response. */
    fun saveFromStates(context: Context, accountId: String?, states: List<SimpleState>) {
        val persons = Persons.fromStates(states)
        val colorsState = states.firstOrNull { it.entity_id == CategoryColors.ENTITY_ID }?.state
        val alerts = HaAlerts.fromStates(states)
        prefs(context).edit()
            .putBoolean(key(accountId, "ha_alerts_timed"), alerts.timed)
            .putBoolean(key(accountId, "ha_alerts_daily"), alerts.daily)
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

    /** Which to-do reminders Home Assistant sends by itself, as of the last read. */
    fun haAlerts(context: Context, accountId: String?): HaAlerts = HaAlerts(
        timed = prefs(context).getBoolean(key(accountId, "ha_alerts_timed"), false),
        daily = prefs(context).getBoolean(key(accountId, "ha_alerts_daily"), false)
    )

    fun colors(context: Context, accountId: String?): Map<String, String> = try {
        val json = prefs(context).getString(key(accountId, "colors"), null) ?: return emptyMap()
        gson.fromJson<Map<String, String>>(json, object : TypeToken<Map<String, String>>() {}.type) ?: emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    /**
     * Looks up the signed-in HA user (websocket auth/current_user) and remembers it for a day, so a phone
     * that was signed in as someone else before does not keep showing that person's items. Blocking; call
     * from a background thread. A failed lookup keeps the last answer and is retried on the next refresh.
     */
    fun resolveMeIfNeeded(context: Context, httpClient: WidgetHttpClient) {
        val accountId = httpClient.accountId ?: return
        if (meIsFresh(context, accountId)) return
        try {
            val user = httpClient.getCurrentUserInfo() ?: return
            prefs(context).edit()
                .putString(key(accountId, "me_user_id"), user.id)
                .putLong(key(accountId, "me_checked_at"), System.currentTimeMillis())
                .apply()
        } catch (e: Exception) {
            Log.w("HAdo", "Could not resolve the signed-in HA user", e)
        }
    }

    /** True when who is signed in was asked and answered within the last day. */
    private fun meIsFresh(context: Context, accountId: String?): Boolean {
        if (prefs(context).getString(key(accountId, "me_user_id"), null) == null) return false
        val age = System.currentTimeMillis() - prefs(context).getLong(key(accountId, "me_checked_at"), 0L)
        return age in 0 until ME_FRESH_MS
    }

    /** Called on every sign-in and sign-out: the next refresh asks who is signed in now. */
    fun forgetMe(context: Context, accountId: String?) {
        prefs(context).edit()
            .remove(key(accountId, "me_user_id"))
            .remove(key(accountId, "me_checked_at"))
            .apply()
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
     * Makes sure the persons and the signed-in user are known and not out of date, for a page opened before
     * a widget refresh (or on a phone with no ToDo widget). Blocking; call from a background thread.
     * Returns true when the signed-in person turned out to be another one than remembered.
     */
    fun ensureIdentity(context: Context, httpClient: WidgetHttpClient): Boolean {
        val accountId = httpClient.accountId ?: return false
        if (meIsFresh(context, accountId) && persons(context, accountId).isNotEmpty()) return false
        val before = mePersonId(context, accountId)
        return try {
            val json = httpClient.get("api/states")?.use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            } ?: return false
            val states: List<SimpleState> = gson.fromJson(json, object : TypeToken<List<SimpleState>>() {}.type)
            saveFromStates(context, accountId, states)
            resolveMeIfNeeded(context, httpClient)
            mePersonId(context, accountId) != before
        } catch (e: Exception) {
            Log.w("HAdo", "Could not read the persons", e)
            false
        }
    }

    /**
     * Reads which to-do entities are checklists, templates or Mealie lists (one `POST /api/template`) and
     * keeps the answer. Blocking; call from a background thread. A failed read (offline, or a user who is
     * not an HA admin and may not render templates) keeps the last answer, so a list never drops back into
     * the agenda because one refresh failed. Returns the sets now known, null when never read.
     */
    fun refreshListKinds(context: Context, httpClient: WidgetHttpClient): ListKindSets? {
        val accountId = httpClient.accountId
        try {
            val rendered = httpClient.post("api/template", ListKinds.requestBody(gson))?.use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
            val sets = ListKinds.parse(rendered, gson)
            if (sets != null) {
                prefs(context).edit().putString(key(accountId, "list_kinds"), gson.toJson(sets)).apply()
                return sets
            }
        } catch (e: Exception) {
            Log.w("HAdo", "Could not read the checklist labels", e)
        }
        return listKinds(context, accountId)
    }

    /** The checklist, template and Mealie sets as of the last successful read; null when never read. */
    fun listKinds(context: Context, accountId: String?): ListKindSets? = try {
        prefs(context).getString(key(accountId, "list_kinds"), null)?.let { gson.fromJson(it, ListKindSets::class.java) }
            ?.let { ListKindSets(it.checklists.orEmpty(), it.templates.orEmpty(), it.mealie.orEmpty()) }
    } catch (_: Exception) {
        null
    }

    fun assignedFilter(settings: WidgetSettings): AssignedFilter = AssignedFilter.parse(settings.assignedFilter)
}
