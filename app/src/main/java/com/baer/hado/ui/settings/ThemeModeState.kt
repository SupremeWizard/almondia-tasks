package com.baer.hado.ui.settings

import androidx.compose.runtime.staticCompositionLocalOf
import com.baer.hado.data.local.ThemeMode

/**
 * Lets Settings change the theme of the running app. MainActivity provides it next to
 * [com.baer.hado.ui.theme.LocalThemeMode]; the default does nothing, so the saved choice then
 * applies the next time a screen opens.
 */
val LocalThemeModeSetter = staticCompositionLocalOf<(ThemeMode) -> Unit> { {} }
