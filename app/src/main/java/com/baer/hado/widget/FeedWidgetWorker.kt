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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
            if (answer.json != null) store.saveAnswer(kind, answer.json) else store.saveFailure(kind, answer.status)
            answer.status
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

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun cancelIfUnused(context: Context) {
            val app = context.applicationContext
            scope.launch {
                if (FeedKind.entries.all { FeedWidgets.ids(app, it).isEmpty() }) {
                    WorkManager.getInstance(app).cancelUniqueWork(WORK_PERIODIC)
                }
            }
        }
    }
}

internal object FeedWidgets {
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

    suspend fun redrawAll(context: Context) = FeedKind.entries.forEach { redraw(context, it) }
}

class RefreshFeedsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        FeedWidgetWorker.refreshNow(context)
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
