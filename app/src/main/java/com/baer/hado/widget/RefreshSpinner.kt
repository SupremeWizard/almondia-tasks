package com.baer.hado.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.delay

/**
 * The turning circle that takes the refresh button's place while a widget reads. A widget keeps "turning until"
 * in its state: the tap sets it, the read's end removes it, and a read that never comes back stops showing by
 * itself once the time has passed.
 */
internal object RefreshSpinner {
    /** Longest it turns without an answer. */
    const val SHOWN_MS = 45_000L

    /** Shortest it turns: a read at home takes a blink, and the tap should still be seen to have done something. */
    const val MIN_MS = 700L

    fun isOn(prefs: Preferences, key: Preferences.Key<Long>, now: Long = System.currentTimeMillis()): Boolean =
        isOn(prefs[key], now)

    fun isOn(until: Long?, now: Long): Boolean = until != null && until > now && until - now <= SHOWN_MS

    /** How long to keep turning so that it was seen for [MIN_MS]; 0 when it is not turning. */
    fun waitLeft(until: Long?, now: Long): Long {
        if (!isOn(until, now)) return 0
        val shownFor = now - (until!! - SHOWN_MS)
        return (MIN_MS - shownFor).coerceIn(0, MIN_MS)
    }

    suspend fun start(context: Context, id: GlanceId, key: Preferences.Key<Long>) {
        updateAppWidgetState(context, id) { it[key] = System.currentTimeMillis() + SHOWN_MS }
    }

    /** Ends it on [id] once it has been seen. The caller redraws. */
    suspend fun stop(context: Context, id: GlanceId, key: Preferences.Key<Long>) {
        val until = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[key] ?: return
        val wait = waitLeft(until, System.currentTimeMillis())
        if (wait > 0) delay(wait)
        updateAppWidgetState(context, id) { it.remove(key) }
    }

    /** True when [id] still says it is turning although its time is up: the read never came back. */
    suspend fun isStale(context: Context, id: GlanceId, key: Preferences.Key<Long>): Boolean {
        val until = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[key] ?: return false
        return !isOn(until, System.currentTimeMillis())
    }
}

/** Drawn where the refresh button is, at the same [size], while the widget reads. */
@Composable
internal fun RefreshSpinnerBox(size: Dp) {
    Box(modifier = GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = GlanceModifier.size(size * 0.56f), color = GlanceTheme.colors.primary)
    }
}
