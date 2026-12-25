package com.baer.hado.widget

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Redraws every placed widget from its current state, for app-wide changes the widget draws from
 * (such as the theme) that do not need new data from Home Assistant.
 */
object TodoWidgetRefresher {

    private const val TAG = "TodoWidgetRefresher"

    // Outlives the screen that asked, so leaving Settings right away still redraws the widgets.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun refreshAll(context: Context) {
        try {
            // Bumps each widget's render stamp so running Glance sessions recompose (theme changes).
            TodoWidget.refreshAllNow(context.applicationContext)
            FeedWidgets.redrawAll(context.applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Widget redraw failed", e)
        }
    }

    /** Fire-and-forget form of [refreshAll] for click handlers. */
    fun requestRefreshAll(context: Context) {
        val appContext = context.applicationContext
        scope.launch { refreshAll(appContext) }
    }
}
