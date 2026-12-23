package com.baer.hado.widget

import android.content.Context
import androidx.annotation.StringRes
import com.baer.hado.R
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import com.baer.hado.data.local.TokenManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Per-widget-instance settings stored in SharedPreferences.
 * Each widget instance gets its own settings keyed by appWidgetId.
 */
data class WidgetSettings(
    val selectedListIds: Set<String> = emptySet(), // empty = show all
    val showCompleted: Boolean = true,
    val refreshIntervalMinutes: Int = 30,
    val fontSize: FontSize = FontSize.MEDIUM,
    val itemHeight: ItemHeight = ItemHeight.MEDIUM,
    val backgroundOpacity: Float = 1.0f,
    val compactMode: Boolean = false,
    val checkboxOnly: Boolean = true,  // true = only checkbox toggles (row tap opens), false = entire row toggles
    val showTitle: Boolean = true,  // show HAdo icon + title bar
    val showListIcons: Boolean = true,
    val autoFocusOnOpen: Boolean = false,
    val listOrder: List<String> = emptyList(), // entity IDs in display order
    val customTitle: String = "", // blank = app name
    val accountId: String? = null, // HA server; null = primary server (widgets from before multi-server)
    val hideSingleListName: Boolean = false, // only applies when exactly one list is shown
    val showWidgetMic: Boolean = false,
    val showDescription: Boolean = false, // show each item's notes (not the header block) under its title
    val rowOrder: List<RowElement> = RowElement.DEFAULT_ORDER, // left-to-right order of an item row's elements
    // Almondia
    val layout: Layout = Layout.AGENDA,
    val assignedFilter: String = "ME", // new widgets: ME; saved widgets without the key stay ANYONE. ANYONE | ME | person entity id (see AssignedFilter)
    val typeFilter: Set<TaskType> = TaskType.entries.toSet(),
    val openItemsIn: OpenItemsIn = OpenItemsIn.APP, // item taps open the app's editor; TASKS_AND_REMINDERS opens HA
    val mePersonId: String? = null, // fallback identity when the HA user cannot be matched to a person
    val quickAddPriority: TaskPriority = TaskPriority.MEDIUM,
    val quickAddType: TaskType = TaskType.TASK
) {
    enum class Layout(@StringRes val labelResId: Int) {
        BY_LIST(R.string.layout_by_list),
        AGENDA(R.string.layout_agenda)
    }

    enum class OpenItemsIn(@StringRes val labelResId: Int) {
        TASKS_AND_REMINDERS(R.string.open_in_tasks_reminders),
        APP(R.string.open_in_app)
    }

    /**
     * The parts of an item row the user can put in any left-to-right order. The title takes the free width;
     * the category icon, the High label and the due date only show when the item has them.
     */
    enum class RowElement(@StringRes val labelResId: Int) {
        CHECKBOX(R.string.settings_a5_row_checkbox),
        CATEGORY_ICON(R.string.settings_a5_row_category_icon),
        HIGH_LABEL(R.string.settings_a5_row_high_label),
        TITLE(R.string.settings_a5_row_title),
        DUE(R.string.settings_a5_row_due);

        companion object {
            val DEFAULT_ORDER: List<RowElement> = listOf(CHECKBOX, CATEGORY_ICON, HIGH_LABEL, TITLE, DUE)

            /**
             * A complete order from whatever was saved: unknown or repeated entries are dropped, and an
             * element missing from [order] (a null, or one added in a later version) goes to the end.
             */
            fun normalize(order: List<RowElement?>?): List<RowElement> {
                val kept = order.orEmpty().filterNotNull().distinct()
                return kept + DEFAULT_ORDER.filter { it !in kept }
            }

            /** Reads the comma-separated names written by [format]. */
            fun parse(names: String?): List<RowElement> = normalize(
                names.orEmpty().split(',').map { name -> RowElement.entries.firstOrNull { it.name == name.trim() } }
            )

            fun format(order: List<RowElement>): String = normalize(order).joinToString(",") { it.name }

            /** [order] with the element at [from] moved to [to]; unchanged when either index is out of range. */
            fun move(order: List<RowElement>, from: Int, to: Int): List<RowElement> {
                if (from !in order.indices || to !in order.indices || from == to) return order
                return order.toMutableList().apply { add(to, removeAt(from)) }
            }
        }
    }

    enum class FontSize(@StringRes val labelResId: Int, val titleSp: Float, val itemSp: Float, val headerSp: Float) {
        SMALL(R.string.font_small, 15f, 14f, 12f),
        MEDIUM(R.string.font_medium, 18f, 16f, 13f),
        LARGE(R.string.font_large, 20f, 18f, 15f)
    }

    enum class ItemHeight(@StringRes val labelResId: Int, val rowVerticalPaddingDp: Int) {
        SMALL(R.string.font_small, 2),
        MEDIUM(R.string.font_medium, 4),
        LARGE(R.string.font_large, 8)
    }

}

object WidgetSettingsManager {

    private const val PREFS_NAME = "hado_widget_settings"
    private const val KEY_SELECTED_LISTS = "selected_lists_"
    private const val KEY_SHOW_COMPLETED = "show_completed_"
    private const val KEY_REFRESH_INTERVAL_LEGACY = "refresh_interval_"
    private const val KEY_REFRESH_MINUTES = "refresh_minutes_"
    private const val KEY_FONT_SIZE = "font_size_"
    private const val KEY_ITEM_HEIGHT = "item_height_"
    private const val KEY_BG_OPACITY = "bg_opacity_"
    private const val KEY_COMPACT_MODE = "compact_mode_"
    private const val KEY_CHECKBOX_ONLY = "checkbox_only_"
    private const val KEY_SHOW_TITLE = "show_title_"
    private const val KEY_SHOW_LIST_ICONS = "show_list_icons_"
    private const val KEY_AUTO_FOCUS_ON_OPEN = "auto_focus_on_open_"
    private const val KEY_LIST_ORDER = "list_order_json_"
    private const val KEY_CUSTOM_TITLE = "custom_title_"
    private const val KEY_ACCOUNT_ID = "account_id_"
    private const val KEY_HIDE_SINGLE_LIST_NAME = "hide_single_list_name_"
    private const val KEY_SHOW_WIDGET_MIC = "show_widget_mic_"
    private const val KEY_SHOW_DESCRIPTION = "show_description_"
    private const val KEY_ROW_ORDER = "row_order_"
    private const val KEY_LAYOUT = "layout_"
    private const val KEY_ASSIGNED_FILTER = "assigned_filter_"
    private const val KEY_TYPE_FILTER = "type_filter_"
    private const val KEY_OPEN_ITEMS_IN = "open_items_in_"
    /** Set once the one-time switch of saved widgets to open items in the app has run (or the widget was saved since). */
    private const val KEY_OPEN_IN_APP_MIGRATED = "open_in_app_migrated_v2_"
    private const val KEY_ME_PERSON = "me_person_id_"
    private const val KEY_QUICK_ADD_PRIORITY = "quick_add_priority_"
    private const val KEY_QUICK_ADD_TYPE = "quick_add_type_"
    private const val LEGACY_GLOBAL_REFRESH_INTERVAL = "refresh_interval"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun mapLegacyInterval(name: String?): Int = when (name) {
        "MIN_15" -> 15
        "MIN_30" -> 30
        "HOUR_1", "HOUR_2", "HOUR_4" -> 60
        else -> 30
    }

    /** False for a widget that was never saved, i.e. one being added right now. */
    fun isConfigured(context: Context, appWidgetId: Int): Boolean =
        prefs(context).contains("$KEY_SHOW_COMPLETED$appWidgetId")

    /**
     * Settings JSON stored in widget state. Widgets saved before the Almondia settings existed keep the
     * upstream behavior (by list, item tap opens the in-app view) instead of picking up the new defaults.
     * A missing openItemsIn means the app's editor, as for new widgets.
     */
    fun parseJson(json: String?): WidgetSettings {
        if (json == null) return WidgetSettings()
        val parsed = Gson().fromJson(json, WidgetSettings::class.java)
        val obj = com.google.gson.JsonParser.parseString(json).asJsonObject
        return parsed.copy(
            layout = if (obj.has("layout")) parsed.layout else WidgetSettings.Layout.BY_LIST,
            assignedFilter = if (obj.has("assignedFilter")) parsed.assignedFilter else "ANYONE",
            openItemsIn = if (obj.has("openItemsIn")) parsed.openItemsIn else WidgetSettings.OpenItemsIn.APP,
            // Gson leaves a null for a missing list or an unknown name; the row always needs a full order.
            rowOrder = WidgetSettings.RowElement.normalize(parsed.rowOrder)
        )
    }

    /**
     * Where item taps open for a saved widget. [stored] is the saved value (null when never saved). Widgets saved
     * before this version switch to the app's editor once; after that ([alreadyMigrated]) the saved choice stands,
     * so picking Tasks & Reminders again sticks.
     */
    fun openItemsInAfterMigration(
        stored: WidgetSettings.OpenItemsIn?,
        alreadyMigrated: Boolean
    ): WidgetSettings.OpenItemsIn = when {
        stored == null -> WidgetSettings.OpenItemsIn.APP
        alreadyMigrated -> stored
        else -> WidgetSettings.OpenItemsIn.APP
    }

    /** The widget's saved openItemsIn, running the one-time switch to the app's editor if it has not run yet. */
    fun loadOpenItemsIn(context: Context, appWidgetId: Int): WidgetSettings.OpenItemsIn {
        val p = prefs(context)
        val key = "$KEY_OPEN_ITEMS_IN$appWidgetId"
        val flagKey = "$KEY_OPEN_IN_APP_MIGRATED$appWidgetId"
        val storedName = p.getString(key, null)
        val stored = storedName?.let { enumOr(it, WidgetSettings.OpenItemsIn.APP) }
        val alreadyMigrated = p.getBoolean(flagKey, false)
        val result = openItemsInAfterMigration(stored, alreadyMigrated)
        if (stored != null && !alreadyMigrated) {
            p.edit()
                .putString(key, result.name)
                .putBoolean(flagKey, true)
                .apply()
        }
        return result
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        try { if (name == null) default else enumValueOf<E>(name) } catch (_: IllegalArgumentException) { default }

    fun load(context: Context, appWidgetId: Int): WidgetSettings {
        val p = prefs(context)
        return WidgetSettings(
            selectedListIds = p.getStringSet("$KEY_SELECTED_LISTS$appWidgetId", emptySet()) ?: emptySet(),
            showCompleted = p.getBoolean("$KEY_SHOW_COMPLETED$appWidgetId", true),
            refreshIntervalMinutes = run {
                val minutesKey = "$KEY_REFRESH_MINUTES$appWidgetId"
                if (p.contains(minutesKey)) {
                    p.getInt(minutesKey, 30).coerceIn(1, 60)
                } else {
                    val legacyName = p.getString("$KEY_REFRESH_INTERVAL_LEGACY$appWidgetId", null)
                        ?: p.getString(LEGACY_GLOBAL_REFRESH_INTERVAL, null)
                    val minutes = mapLegacyInterval(legacyName)
                    p.edit()
                        .putInt(minutesKey, minutes)
                        .remove("$KEY_REFRESH_INTERVAL_LEGACY$appWidgetId")
                        .apply()
                    minutes
                }
            },
            fontSize = try {
                WidgetSettings.FontSize.valueOf(
                    p.getString("$KEY_FONT_SIZE$appWidgetId", "MEDIUM") ?: "MEDIUM"
                )
            } catch (_: Exception) {
                WidgetSettings.FontSize.MEDIUM
            },
            itemHeight = try {
                WidgetSettings.ItemHeight.valueOf(
                    p.getString("$KEY_ITEM_HEIGHT$appWidgetId", "MEDIUM") ?: "MEDIUM"
                )
            } catch (_: Exception) {
                WidgetSettings.ItemHeight.MEDIUM
            },
            backgroundOpacity = p.getFloat("$KEY_BG_OPACITY$appWidgetId", 1.0f),
            compactMode = p.getBoolean("$KEY_COMPACT_MODE$appWidgetId", false),
            checkboxOnly = p.getBoolean("$KEY_CHECKBOX_ONLY$appWidgetId", false),
            showTitle = p.getBoolean("$KEY_SHOW_TITLE$appWidgetId", true),
            showListIcons = p.getBoolean("$KEY_SHOW_LIST_ICONS$appWidgetId", true),
            autoFocusOnOpen = p.getBoolean("$KEY_AUTO_FOCUS_ON_OPEN$appWidgetId", false),
            listOrder = try {
                val json = p.getString("$KEY_LIST_ORDER$appWidgetId", null)
                if (json.isNullOrEmpty()) emptyList()
                else Gson().fromJson(json, object : TypeToken<List<String>>() {}.type)
            } catch (_: Exception) { emptyList() },
            customTitle = p.getString("$KEY_CUSTOM_TITLE$appWidgetId", "") ?: "",
            accountId = p.getString("$KEY_ACCOUNT_ID$appWidgetId", null),
            hideSingleListName = p.getBoolean("$KEY_HIDE_SINGLE_LIST_NAME$appWidgetId", false),
            showWidgetMic = p.getBoolean("$KEY_SHOW_WIDGET_MIC$appWidgetId", false),
            showDescription = p.getBoolean("$KEY_SHOW_DESCRIPTION$appWidgetId", false),
            rowOrder = WidgetSettings.RowElement.parse(p.getString("$KEY_ROW_ORDER$appWidgetId", null)),
            layout = enumOr(p.getString("$KEY_LAYOUT$appWidgetId", null), WidgetSettings.Layout.BY_LIST),
            assignedFilter = p.getString("$KEY_ASSIGNED_FILTER$appWidgetId", null) ?: "ANYONE",
            typeFilter = p.getStringSet("$KEY_TYPE_FILTER$appWidgetId", null)
                ?.mapNotNull { n -> TaskType.entries.firstOrNull { it.name == n } }?.toSet()
                ?: TaskType.entries.toSet(),
            openItemsIn = loadOpenItemsIn(context, appWidgetId),
            mePersonId = p.getString("$KEY_ME_PERSON$appWidgetId", null),
            quickAddPriority = enumOr(p.getString("$KEY_QUICK_ADD_PRIORITY$appWidgetId", null), TaskPriority.MEDIUM),
            quickAddType = enumOr(p.getString("$KEY_QUICK_ADD_TYPE$appWidgetId", null), TaskType.TASK)
        )
    }

    fun save(context: Context, appWidgetId: Int, settings: WidgetSettings) {
        prefs(context).edit().apply {
            putStringSet("$KEY_SELECTED_LISTS$appWidgetId", settings.selectedListIds)
            putBoolean("$KEY_SHOW_COMPLETED$appWidgetId", settings.showCompleted)
            putInt("$KEY_REFRESH_MINUTES$appWidgetId", settings.refreshIntervalMinutes.coerceIn(1, 60))
            putString("$KEY_FONT_SIZE$appWidgetId", settings.fontSize.name)
            putString("$KEY_ITEM_HEIGHT$appWidgetId", settings.itemHeight.name)
            putFloat("$KEY_BG_OPACITY$appWidgetId", settings.backgroundOpacity)
            putBoolean("$KEY_COMPACT_MODE$appWidgetId", settings.compactMode)
            putBoolean("$KEY_CHECKBOX_ONLY$appWidgetId", settings.checkboxOnly)
            putBoolean("$KEY_SHOW_TITLE$appWidgetId", settings.showTitle)
            putBoolean("$KEY_SHOW_LIST_ICONS$appWidgetId", settings.showListIcons)
            putBoolean("$KEY_AUTO_FOCUS_ON_OPEN$appWidgetId", settings.autoFocusOnOpen)
            putString("$KEY_LIST_ORDER$appWidgetId", Gson().toJson(settings.listOrder))
            putString("$KEY_CUSTOM_TITLE$appWidgetId", settings.customTitle.trim())
            putString("$KEY_ACCOUNT_ID$appWidgetId", settings.accountId)
            putBoolean("$KEY_HIDE_SINGLE_LIST_NAME$appWidgetId", settings.hideSingleListName)
            putBoolean("$KEY_SHOW_WIDGET_MIC$appWidgetId", settings.showWidgetMic)
            putBoolean("$KEY_SHOW_DESCRIPTION$appWidgetId", settings.showDescription)
            putString("$KEY_ROW_ORDER$appWidgetId", WidgetSettings.RowElement.format(settings.rowOrder))
            putString("$KEY_LAYOUT$appWidgetId", settings.layout.name)
            putString("$KEY_ASSIGNED_FILTER$appWidgetId", settings.assignedFilter)
            putStringSet("$KEY_TYPE_FILTER$appWidgetId", settings.typeFilter.map { it.name }.toSet())
            putString("$KEY_OPEN_ITEMS_IN$appWidgetId", settings.openItemsIn.name)
            // Saved by this version: the choice is the user's own, so the one-time switch must not touch it.
            putBoolean("$KEY_OPEN_IN_APP_MIGRATED$appWidgetId", true)
            putString("$KEY_ME_PERSON$appWidgetId", settings.mePersonId)
            putString("$KEY_QUICK_ADD_PRIORITY$appWidgetId", settings.quickAddPriority.name)
            putString("$KEY_QUICK_ADD_TYPE$appWidgetId", settings.quickAddType.name)
            apply()
        }
    }

    /** The widget's HA server, or null when that server was removed or Local Mode is on. */
    fun accountIdFor(
        context: Context,
        appWidgetId: Int,
        tokenManager: TokenManager = TokenManager(context)
    ): String? = tokenManager.resolveWidgetAccountId(load(context, appWidgetId).accountId)

    fun delete(context: Context, appWidgetId: Int) {
        prefs(context).edit().apply {
            remove("$KEY_SELECTED_LISTS$appWidgetId")
            remove("$KEY_SHOW_COMPLETED$appWidgetId")
            remove("$KEY_REFRESH_MINUTES$appWidgetId")
            remove("$KEY_REFRESH_INTERVAL_LEGACY$appWidgetId")
            remove("$KEY_FONT_SIZE$appWidgetId")
            remove("$KEY_ITEM_HEIGHT$appWidgetId")
            remove("$KEY_BG_OPACITY$appWidgetId")
            remove("$KEY_COMPACT_MODE$appWidgetId")
            remove("$KEY_CHECKBOX_ONLY$appWidgetId")
            remove("$KEY_SHOW_TITLE$appWidgetId")
            remove("$KEY_SHOW_LIST_ICONS$appWidgetId")
            remove("$KEY_AUTO_FOCUS_ON_OPEN$appWidgetId")
            remove("$KEY_LIST_ORDER$appWidgetId")
            remove("$KEY_CUSTOM_TITLE$appWidgetId")
            remove("$KEY_ACCOUNT_ID$appWidgetId")
            remove("$KEY_HIDE_SINGLE_LIST_NAME$appWidgetId")
            remove("$KEY_SHOW_WIDGET_MIC$appWidgetId")
            remove("$KEY_SHOW_DESCRIPTION$appWidgetId")
            remove("$KEY_ROW_ORDER$appWidgetId")
            remove("$KEY_LAYOUT$appWidgetId")
            remove("$KEY_ASSIGNED_FILTER$appWidgetId")
            remove("$KEY_TYPE_FILTER$appWidgetId")
            remove("$KEY_OPEN_ITEMS_IN$appWidgetId")
            remove("$KEY_OPEN_IN_APP_MIGRATED$appWidgetId")
            remove("$KEY_ME_PERSON$appWidgetId")
            remove("$KEY_QUICK_ADD_PRIORITY$appWidgetId")
            remove("$KEY_QUICK_ADD_TYPE$appWidgetId")
            apply()
        }
    }
}
