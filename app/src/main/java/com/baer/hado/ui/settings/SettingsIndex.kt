package com.baer.hado.ui.settings

import androidx.annotation.StringRes
import com.baer.hado.R

/** Where a setting lives: the app's own settings, or one of the three widgets. */
enum class SettingsArea(@StringRes val title: Int) {
    APP(R.string.settings_area_app),
    TODO(R.string.settings_area_todo),
    PEOPLE(R.string.settings_area_people),
    MONEY(R.string.settings_area_money)
}

/** The short pages the settings are split into. A page's name is also what an intent carries to open it. */
enum class SettingsPageId(val area: SettingsArea, @StringRes val title: Int) {
    APP_APPEARANCE(SettingsArea.APP, R.string.section_appearance),
    APP_LISTS(SettingsArea.APP, R.string.settings_page_lists_items),
    APP_NOTIFICATIONS(SettingsArea.APP, R.string.section_notifications),
    APP_SERVERS(SettingsArea.APP, R.string.settings_page_servers),
    APP_ABOUT(SettingsArea.APP, R.string.section_about),
    // Every widget's pages come in the same order: what it shows, how it looks, what a tap does, where from.
    TODO_CONTENT(SettingsArea.TODO, R.string.settings_page_content),
    TODO_LOOK(SettingsArea.TODO, R.string.settings_page_look),
    TODO_ACTIONS(SettingsArea.TODO, R.string.settings_page_actions),
    TODO_CONNECTION(SettingsArea.TODO, R.string.feed_connection),
    PEOPLE_CONTENT(SettingsArea.PEOPLE, R.string.settings_page_content),
    PEOPLE_LOOK(SettingsArea.PEOPLE, R.string.settings_page_look),
    PEOPLE_CONNECTION(SettingsArea.PEOPLE, R.string.feed_connection),
    MONEY_CONTENT(SettingsArea.MONEY, R.string.settings_page_content),
    MONEY_LOOK(SettingsArea.MONEY, R.string.settings_page_look),
    MONEY_ACTIONS(SettingsArea.MONEY, R.string.settings_page_actions),
    MONEY_CONNECTION(SettingsArea.MONEY, R.string.feed_connection);

    companion object {
        fun of(area: SettingsArea): List<SettingsPageId> = entries.filter { it.area == area }
        fun named(name: String?): SettingsPageId? = entries.firstOrNull { it.name == name }
    }
}

/**
 * One setting as search finds it. [title] is the text of its row, which is also how the row is found and
 * marked after a jump. [keywords] are other words someone might type for it.
 */
data class SettingEntry(
    val page: SettingsPageId,
    @StringRes val title: Int,
    @StringRes val summary: Int? = null,
    val keywords: String = ""
)

/** Every setting of the app and its widgets, in the order of the screens. Add a row here with each new setting. */
object SettingsIndex {
    val entries: List<SettingEntry> = listOf(
        // App
        SettingEntry(SettingsPageId.APP_APPEARANCE, R.string.settings_a5_theme, keywords = "dark light night mode color system"),
        SettingEntry(SettingsPageId.APP_APPEARANCE, R.string.label_app_language, keywords = "locale translation"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.settings_add_item_position, keywords = "top bottom add order"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.settings_app_checkbox_only, R.string.settings_app_checkbox_only_desc, "tap complete"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.settings_hide_completed, R.string.settings_hide_completed_desc, "done finished"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.settings_only_my_items, R.string.settings_only_my_items_desc, "mine own person family others filter who"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.settings_shared_lists, R.string.settings_shared_lists_desc, "share everyone family deliveries who"),
        SettingEntry(SettingsPageId.APP_LISTS, R.string.section_list_icons, keywords = "icon order hidden hide lists emoji"),
        SettingEntry(SettingsPageId.APP_NOTIFICATIONS, R.string.settings_overdue_notifications, R.string.settings_notifications_supporting, "overdue alert reminder"),
        SettingEntry(SettingsPageId.APP_NOTIFICATIONS, R.string.settings_leave_to_ha, R.string.settings_leave_to_ha_desc, "duplicate twice double alert"),
        SettingEntry(SettingsPageId.APP_NOTIFICATIONS, R.string.settings_notification_timing, keywords = "notification time when"),
        SettingEntry(SettingsPageId.APP_NOTIFICATIONS, R.string.settings_notification_repeat, keywords = "notification again cadence"),
        SettingEntry(SettingsPageId.APP_NOTIFICATIONS, R.string.settings_notification_lists, keywords = "notification which lists"),
        SettingEntry(SettingsPageId.APP_SERVERS, R.string.section_servers, keywords = "home assistant address url account"),
        SettingEntry(SettingsPageId.APP_SERVERS, R.string.action_add_server, keywords = "home assistant second sign in"),
        SettingEntry(SettingsPageId.APP_SERVERS, R.string.action_logout, keywords = "sign out log out account"),
        SettingEntry(SettingsPageId.APP_ABOUT, R.string.app_name, keywords = "version about update"),
        SettingEntry(SettingsPageId.APP_ABOUT, R.string.settings_a5_open_source, keywords = "license attribution"),
        // ToDo widget
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.section_lists_to_show, keywords = "which lists order reorder pick"),
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.filter_assigned, keywords = "person me anyone who"),
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.filter_types, keywords = "task reminder alarm"),
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.settings_show_completed, keywords = "done finished"),
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.settings_a5_show_description, R.string.settings_a5_show_description_desc, "notes"),
        SettingEntry(SettingsPageId.TODO_CONTENT, R.string.section_list_icons, keywords = "icon emoji per list"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_a5_theme, R.string.settings_theme_everywhere, "dark light night mode color system"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.section_font_size, keywords = "text size small large"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.section_bg_opacity, keywords = "transparent see through background"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_a5_layout, keywords = "agenda by list view"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.section_item_height, keywords = "row height spacing"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_compact_mode, R.string.settings_compact_desc, "dense padding"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_show_title, R.string.settings_show_title_desc, "header title bar name"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_hide_single_list_name, keywords = "list name header"),
        SettingEntry(SettingsPageId.TODO_LOOK, R.string.settings_a5_group_row, R.string.settings_a5_row_order_desc, "row order checkbox due title move"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.section_open_items_in, keywords = "tap open home assistant app"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.settings_checkbox_only, R.string.settings_checkbox_only_desc, "tap complete"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.settings_auto_focus_on_open, R.string.settings_auto_focus_on_open_desc, "keyboard"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.settings_widget_mic, R.string.settings_widget_mic_desc, "microphone speech dictate"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.settings_a5_priority, keywords = "quick add default high medium low"),
        SettingEntry(SettingsPageId.TODO_ACTIONS, R.string.settings_a5_type, keywords = "quick add default task reminder alarm"),
        SettingEntry(SettingsPageId.TODO_CONNECTION, R.string.section_server, keywords = "home assistant"),
        SettingEntry(SettingsPageId.TODO_CONNECTION, R.string.section_refresh_interval, keywords = "sync update minutes battery"),
        // People widget
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_ask, keywords = "lines questions show hide"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_owe, keywords = "lines promised show hide"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_reply, keywords = "lines email waiting reply show hide"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_know, keywords = "lines facts notes show hide"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_private, R.string.people_set_private_desc, "lines sensitive lock show hide"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_max_people, keywords = "how many limit count"),
        SettingEntry(SettingsPageId.PEOPLE_CONTENT, R.string.people_set_max_lines, keywords = "how many limit count"),
        SettingEntry(SettingsPageId.PEOPLE_LOOK, R.string.settings_a5_theme, R.string.settings_theme_everywhere, "dark light night mode color system"),
        SettingEntry(SettingsPageId.PEOPLE_LOOK, R.string.section_font_size, keywords = "text size small large"),
        SettingEntry(SettingsPageId.PEOPLE_LOOK, R.string.section_bg_opacity, keywords = "transparent see through background"),
        SettingEntry(SettingsPageId.PEOPLE_CONNECTION, R.string.feed_address, keywords = "url server people"),
        SettingEntry(SettingsPageId.PEOPLE_CONNECTION, R.string.feed_token, keywords = "key connect disconnect remove"),
        // Money widget
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_set_tabs, R.string.money_set_tabs_desc, "views order reorder hide home net worth portfolio cards"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_set_first, keywords = "opens on default start tab view"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_home_transfers, keywords = "section show hide"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_home_on_the_way, keywords = "section incoming arriving show hide"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_checks, keywords = "section cheque written show hide"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_home_coming, keywords = "section bills payments ahead show hide"),
        SettingEntry(SettingsPageId.MONEY_CONTENT, R.string.money_set_days, keywords = "coming up days week month limit"),
        SettingEntry(SettingsPageId.MONEY_LOOK, R.string.settings_a5_theme, R.string.settings_theme_everywhere, "dark light night mode color system"),
        SettingEntry(SettingsPageId.MONEY_LOOK, R.string.section_font_size, keywords = "text size small large"),
        SettingEntry(SettingsPageId.MONEY_LOOK, R.string.section_bg_opacity, keywords = "transparent see through background"),
        SettingEntry(SettingsPageId.MONEY_LOOK, R.string.money_hide_amounts, R.string.money_hide_amounts_desc, "privacy balance eye"),
        SettingEntry(SettingsPageId.MONEY_ACTIONS, R.string.money_set_check_buttons, R.string.money_set_check_buttons_desc, "cheque camera picture add"),
        SettingEntry(SettingsPageId.MONEY_CONNECTION, R.string.feed_address, keywords = "url server money"),
        SettingEntry(SettingsPageId.MONEY_CONNECTION, R.string.feed_token, keywords = "key connect disconnect remove")
    )

    /**
     * The settings in [areas] that hold every word of [query], best first: a title that starts with the first
     * word, then a title that holds every word, then a match in the description, other words, page or area.
     * [text] turns a string id into its text.
     */
    fun search(query: String, areas: Set<SettingsArea>, text: (Int) -> String): List<SettingEntry> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return entries.filter { it.page.area in areas }.mapNotNull { entry ->
            val title = text(entry.title).lowercase()
            val rest = listOfNotNull(
                entry.summary?.let(text), entry.keywords, text(entry.page.title), text(entry.page.area.title)
            ).joinToString(" ").lowercase()
            val all = "$title $rest"
            when {
                !words.all { it in all } -> null
                title.startsWith(words.first()) && words.all { it in title } -> 0 to entry
                words.all { it in title } -> 1 to entry
                else -> 2 to entry
            }
        }.sortedBy { it.first }.map { it.second }
    }
}
