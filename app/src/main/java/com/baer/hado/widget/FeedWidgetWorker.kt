package com.baer.hado.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baer.hado.feed.FeedAddress
import com.baer.hado.feed.FeedClient
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Reads the People and Money feeds for the widgets that are placed, and redraws them. */
@HiltWorker
class FeedWidgetWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        for (kind in FeedKind.entries) {
            if (FeedWidgets.ids(context, kind).isEmpty()) continue
            fetch(context, kind)
            FeedWidgets.stopSpinner(context, kind)
            FeedWidgets.redraw(context, kind)
        }
        // No retry on a failed read: away from home without the VPN is normal, and the next round is near.
        return Result.success()
    }

    companion object {
        private const val WORK_PERIODIC = "almond5_feed_sync"
        private const val WORK_NOW = "almond5_feed_refresh"

        /** Reads [kind] once and saves the answer or what went wrong. */
        suspend fun fetch(context: Context, kind: FeedKind): FeedStatus = withContext(Dispatchers.IO) {
            val store = FeedStore(context)
            val address = FeedAddress.normalize(store.address(kind))
            val token = store.token(kind)
            if (address == null || token.isNullOrEmpty()) return@withContext FeedStatus.NOT_SET_UP
            val answer = FeedClient().fetch(kind, address, token)
            if (store.saveRead(kind, address, token, answer)) answer.status else store.status(kind)
        }

        /** Every 15 minutes, Android's shortest interval; and once now. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<FeedWidgetWorker>(15, TimeUnit.MINUTES).build()
            )
            refreshNow(context)
        }

        fun refreshNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NOW, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<FeedWidgetWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
            )
        }

        fun cancelIfUnused(context: Context) {
            val app = context.applicationContext
            FeedWidgets.scope.launch {
                if (FeedKind.entries.all { FeedWidgets.ids(app, it).isEmpty() }) {
                    WorkManager.getInstance(app).cancelUniqueWork(WORK_PERIODIC)
                }
            }
        }
    }
}

internal object FeedWidgets {
    // Outlives the screen that asked: leaving it right away must still redraw the widgets.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun requestRedraw(context: Context, kind: FeedKind) {
        val app = context.applicationContext
        scope.launch { redraw(app, kind) }
    }

    /** Reads [kind] once and redraws its widgets, also when the caller stops waiting. */
    fun fetchAndRedraw(context: Context, kind: FeedKind): Deferred<FeedStatus> {
        val app = context.applicationContext
        return scope.async {
            val status = FeedWidgetWorker.fetch(app, kind)
            redraw(app, kind)
            status
        }
    }

    suspend fun ids(context: Context, kind: FeedKind): List<GlanceId> = GlanceAppWidgetManager(context).getGlanceIds(
        when (kind) {
            FeedKind.PEOPLE -> PeopleWidget::class.java
            FeedKind.MONEY -> MoneyWidget::class.java
        }
    )

    /** Redraws from the saved answer, without a new read. */
    suspend fun redraw(context: Context, kind: FeedKind) = ids(context, kind).forEach { id ->
        publishFeedWidget(if (kind == FeedKind.PEOPLE) PeopleWidget() else MoneyWidget(), context, id)
    }

    /**
     * Every Money widget forgets the tab that was tapped on it and shows the first tab again: for when the
     * person changes which tab comes first.
     */
    fun resetMoneyTabs(context: Context) {
        val app = context.applicationContext
        scope.launch {
            ids(app, FeedKind.MONEY).forEach { id ->
                updateAppWidgetState(app, id) { it.remove(FeedWidgetKeys.MONEY_VIEW_KEY) }
            }
            redraw(app, FeedKind.MONEY)
        }
    }

    suspend fun redrawAll(context: Context) = FeedKind.entries.forEach { redraw(context, it) }

    /** The refresh button was tapped: every People and Money widget shows the turning circle, since one read serves all. */
    suspend fun startSpinner(context: Context) = FeedKind.entries.forEach { kind ->
        ids(context, kind).forEach { RefreshSpinner.start(context, it, FeedWidgetKeys.REFRESHING_UNTIL_KEY) }
        redraw(context, kind)
    }

    /** The read of [kind] is over, whatever came of it. The caller redraws. */
    suspend fun stopSpinner(context: Context, kind: FeedKind) =
        ids(context, kind).forEach { RefreshSpinner.stop(context, it, FeedWidgetKeys.REFRESHING_UNTIL_KEY) }

    /** Puts the button back on widgets whose read never came back, for example when the system held the work. */
    suspend fun clearStaleSpinners(context: Context) = FeedKind.entries.forEach { kind ->
        val stale = ids(context, kind).filter { RefreshSpinner.isStale(context, it, FeedWidgetKeys.REFRESHING_UNTIL_KEY) }
        stale.forEach { id ->
            updateAppWidgetState(context, id) { it.remove(FeedWidgetKeys.REFRESHING_UNTIL_KEY) }
            publishFeedWidget(if (kind == FeedKind.PEOPLE) PeopleWidget() else MoneyWidget(), context, id)
        }
    }
}

class RefreshFeedsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        FeedWidgets.startSpinner(app)
        FeedWidgetWorker.refreshNow(app)
        FeedWidgets.scope.launch {
            delay(RefreshSpinner.SHOWN_MS + 1_000)
            FeedWidgets.clearStaleSpinners(app)
        }
    }
}

class MoneyViewAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val view = MoneyView.entries.firstOrNull { it.name == parameters[PARAM_VIEW] } ?: return
        updateAppWidgetState(context, glanceId) { it[FeedWidgetKeys.MONEY_VIEW_KEY] = view.name }
        publishFeedWidget(MoneyWidget(), context, glanceId)
    }

    companion object {
        val PARAM_VIEW = ActionParameters.Key<String>("money_view")
    }
}

/** The eye: hides or shows the amounts on every Money widget. */
class ToggleAmountsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val store = FeedStore(context)
        store.hideAmounts = !store.hideAmounts
        FeedWidgets.redraw(context, FeedKind.MONEY)
    }
}
