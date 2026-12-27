package com.baer.hado.ui.settings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.ui.graphics.vector.ImageVector
import com.baer.hado.R
import com.baer.hado.ui.components.SettingsPage
import com.baer.hado.ui.components.SettingsSearchHit

/** What an intent to a settings screen may carry: the page to open and the setting to mark on it. */
object SettingsNav {
    /** A [SettingsPageId] name. */
    const val EXTRA_PAGE = "a5_settings_page"
    /** The string id of the setting's title. */
    const val EXTRA_HIGHLIGHT = "a5_settings_highlight"
}

/** The widget's own logo; the app's settings have none and show their page's icon. */
@get:DrawableRes
val SettingsArea.logo: Int?
    get() = when (this) {
        SettingsArea.APP -> null
        SettingsArea.TODO -> R.drawable.ic_logo_todo
        SettingsArea.PEOPLE -> R.drawable.ic_logo_people
        SettingsArea.MONEY -> R.drawable.ic_logo_money
    }

val SettingsPageId.icon: ImageVector
    get() = when (this) {
        SettingsPageId.APP_APPEARANCE -> Icons.Outlined.Palette
        SettingsPageId.APP_LISTS -> Icons.Outlined.Checklist
        SettingsPageId.APP_NOTIFICATIONS -> Icons.Outlined.Notifications
        SettingsPageId.APP_SERVERS -> Icons.Outlined.Dns
        SettingsPageId.APP_ABOUT -> Icons.Outlined.Info
        SettingsPageId.TODO_LISTS -> Icons.AutoMirrored.Outlined.List
        SettingsPageId.TODO_LOOK -> Icons.Outlined.Palette
        SettingsPageId.TODO_FILTERS -> Icons.Outlined.FilterList
        SettingsPageId.TODO_ACTIONS -> Icons.Outlined.TouchApp
        SettingsPageId.PEOPLE_CONNECTION -> Icons.Outlined.Link
        SettingsPageId.PEOPLE_CONTENT -> Icons.AutoMirrored.Outlined.ViewList
        SettingsPageId.PEOPLE_LOOK -> Icons.Outlined.Palette
        SettingsPageId.MONEY_CONNECTION -> Icons.Outlined.Link
        SettingsPageId.MONEY_VIEWS -> Icons.Outlined.Tab
        SettingsPageId.MONEY_HOME -> Icons.Outlined.Home
        SettingsPageId.MONEY_LOOK -> Icons.Outlined.Palette
    }

/** The chips of one area's pages. */
fun pageChips(context: Context, area: SettingsArea): List<SettingsPage> =
    SettingsPageId.of(area).map { SettingsPage(it.name, context.getString(it.title), it.icon) }

/** A setting that a search found, with the row that shows it. */
data class FoundSetting(val entry: SettingEntry, val hit: SettingsSearchHit)

fun searchSettings(context: Context, query: String, areas: Set<SettingsArea>): List<FoundSetting> =
    SettingsIndex.search(query, areas) { context.getString(it) }.mapIndexed { index, entry ->
        FoundSetting(
            entry,
            SettingsSearchHit(
                key = "$index:${entry.page.name}:${entry.title}",
                path = context.getString(
                    R.string.settings_search_path,
                    context.getString(entry.page.area.title),
                    context.getString(entry.page.title)
                ),
                title = context.getString(entry.title),
                summary = entry.summary?.let { context.getString(it) },
                logo = entry.page.area.logo,
                icon = entry.page.icon
            )
        )
    }
