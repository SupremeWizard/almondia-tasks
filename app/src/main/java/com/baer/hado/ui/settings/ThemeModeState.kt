package com.baer.hado.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.baer.hado.R
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.ui.components.SettingsSegmentedRow
import com.baer.hado.ui.theme.LocalThemeMode
import com.baer.hado.widget.TodoWidgetRefresher

/**
 * Lets a settings screen change the theme of the running screen. [ThemeModeHost] provides it next to
 * [LocalThemeMode]; the default does nothing, so the saved choice then applies the next time a screen opens.
 */
val LocalThemeModeSetter = staticCompositionLocalOf<(ThemeMode) -> Unit> { {} }

/**
 * Holds the theme choice for one screen, so a change redraws it at once. The choice is one for the whole app and
 * can be changed on another screen (a widget's Look page), so it is read again whenever this one comes back.
 */
@Composable
fun ThemeModeHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var themeMode by remember { mutableStateOf(AppPreferencesManager.loadThemeMode(context)) }
    val setThemeMode: (ThemeMode) -> Unit = remember { { mode: ThemeMode -> themeMode = mode } }
    LifecycleResumeEffect(Unit) {
        themeMode = AppPreferencesManager.loadThemeMode(context)
        onPauseOrDispose { }
    }
    CompositionLocalProvider(
        LocalThemeMode provides themeMode,
        LocalThemeModeSetter provides setThemeMode,
        content = content
    )
}

/**
 * Light, dark, or as the phone is set: the same row on the app's Appearance page and on every widget's Look page.
 * [summary] tells, on a widget's page, that the choice reaches further than that widget.
 */
@Composable
fun ThemeRow(summary: String? = null) {
    val context = LocalContext.current
    val setThemeMode = LocalThemeModeSetter.current
    SettingsSegmentedRow(
        title = stringResource(R.string.settings_a5_theme),
        summary = summary,
        icon = Icons.Outlined.DarkMode,
        options = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM),
        selected = LocalThemeMode.current ?: AppPreferencesManager.loadThemeMode(context),
        optionLabel = { mode ->
            stringResource(
                when (mode) {
                    ThemeMode.DARK -> R.string.settings_a5_theme_dark
                    ThemeMode.LIGHT -> R.string.settings_a5_theme_light
                    ThemeMode.SYSTEM -> R.string.settings_a5_theme_system
                }
            )
        },
        onSelected = { mode ->
            AppPreferencesManager.saveThemeMode(context, mode)
            setThemeMode(mode)
            TodoWidgetRefresher.requestRefreshAll(context)
        }
    )
}
