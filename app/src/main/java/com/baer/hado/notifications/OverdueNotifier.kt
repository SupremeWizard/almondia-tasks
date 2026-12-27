package com.baer.hado.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.baer.hado.R
import com.baer.hado.ui.MainActivity

data class OverdueNotificationItem(
    val notificationId: Int,
    val accountId: String?,
    val listId: String,
    val listName: String,
    val itemUid: String,
    val itemTitle: String,
    val dueValue: String,
    val timing: OverdueNotificationSettings.NotificationTiming
)

object OverdueNotifier {
    private const val GROUP_KEY = "hado_overdue_items"
    private const val SUMMARY_NOTIFICATION_ID = 4_200_000
    private const val REQUEST_CONTENT = 1_000
    private const val REQUEST_SNOOZE = 2_000
    private const val REQUEST_DONE = 3_000

    /** Alerts taken away since they were last shown. */
    private val removed = mutableSetOf<Int>()

    fun notify(context: Context, items: List<OverdueNotificationItem>) {
        if (items.isEmpty()) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        synchronized(removed) { show(context, items) }
    }

    @SuppressLint("MissingPermission") // Checked by notify().
    private fun show(context: Context, items: List<OverdueNotificationItem>) {
        val manager = NotificationManagerCompat.from(context)
        items.forEach { item ->
            val notification = NotificationCompat.Builder(context, OverdueNotificationChannel.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(item.itemTitle)
                .setContentText(item.listName)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.listName))
                .setContentIntent(createContentIntent(context, item.notificationId))
                .setAutoCancel(true)
                .setGroup(GROUP_KEY)
                .addAction(
                    0,
                    context.getString(R.string.action_remind_later),
                    createActionIntent(
                        context = context,
                        requestCode = REQUEST_SNOOZE + item.notificationId,
                        action = OverdueNotificationActionReceiver.ACTION_SNOOZE,
                        item = item
                    )
                )
                .addAction(
                    0,
                    context.getString(R.string.action_mark_done),
                    createActionIntent(
                        context = context,
                        requestCode = REQUEST_DONE + item.notificationId,
                        action = OverdueNotificationActionReceiver.ACTION_MARK_DONE,
                        item = item
                    )
                )
                .build()

            removed.remove(item.notificationId)
            manager.notify(item.notificationId, notification)
        }

        val shown = shownAlertIds(context) + items.map { it.notificationId }
        manager.notify(SUMMARY_NOTIFICATION_ID, summary(context, shown.size, quiet = false))
    }

    /** The header Android folds the alerts under. [quiet] when it only changes its count. */
    private fun summary(context: Context, count: Int, quiet: Boolean): Notification =
        NotificationCompat.Builder(context, OverdueNotificationChannel.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.notification_summary_title))
            .setContentText(
                context.getString(
                    R.string.notification_summary_text,
                    count
                )
            )
            .setContentIntent(createContentIntent(context, REQUEST_CONTENT))
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setOnlyAlertOnce(quiet)
            .build()

    /**
     * Takes one alert away and leaves the others. Android removes every alert of a group together with its
     * header, so the header goes only with the last alert, and otherwise just changes its count.
     */
    fun cancel(context: Context, notificationId: Int) = cancelAll(context, setOf(notificationId))

    /** [cancel] for several alerts at once; ones that are not showing are skipped. */
    fun cancelAll(context: Context, notificationIds: Set<Int>) {
        val manager = NotificationManagerCompat.from(context)
        synchronized(removed) {
            val going = shownAlertIds(context).filter { it in notificationIds }
            going.forEach(manager::cancel)
            removed.addAll(going)
            val left = shownAlertIds(context)
            if (left.isEmpty()) {
                manager.cancel(SUMMARY_NOTIFICATION_ID)
            } else if (going.isNotEmpty() && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED
            ) {
                manager.notify(SUMMARY_NOTIFICATION_ID, summary(context, left.size, quiet = true))
            }
        }
    }

    /** The item alerts showing now. Android can still list one for a moment after it was taken away. */
    private fun shownAlertIds(context: Context): Set<Int> {
        val active = context.getSystemService<NotificationManager>()?.activeNotifications.orEmpty()
        return active.filter { it.notification.group == GROUP_KEY && it.id != SUMMARY_NOTIFICATION_ID }
            .map { it.id }
            .filterTo(mutableSetOf()) { it !in removed }
    }

    private fun createContentIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createActionIntent(
        context: Context,
        requestCode: Int,
        action: String,
        item: OverdueNotificationItem
    ): PendingIntent {
        val intent = Intent(context, OverdueNotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(OverdueNotificationActionReceiver.EXTRA_ACCOUNT_ID, item.accountId)
            putExtra(OverdueNotificationActionReceiver.EXTRA_LIST_ID, item.listId)
            putExtra(OverdueNotificationActionReceiver.EXTRA_LIST_NAME, item.listName)
            putExtra(OverdueNotificationActionReceiver.EXTRA_ITEM_UID, item.itemUid)
            putExtra(OverdueNotificationActionReceiver.EXTRA_ITEM_TITLE, item.itemTitle)
            putExtra(OverdueNotificationActionReceiver.EXTRA_DUE_VALUE, item.dueValue)
            putExtra(OverdueNotificationActionReceiver.EXTRA_TIMING, item.timing.name)
            putExtra(OverdueNotificationActionReceiver.EXTRA_NOTIFICATION_ID, item.notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}