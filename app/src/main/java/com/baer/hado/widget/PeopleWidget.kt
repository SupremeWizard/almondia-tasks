package com.baer.hado.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import com.baer.hado.R
import com.baer.hado.feed.AskKind
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedParser
import com.baer.hado.feed.FeedStore
import com.baer.hado.feed.PeopleFeed
import com.baer.hado.feed.TodayPerson
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Today's people: for each, what to know and what to ask or owe them. */
class PeopleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        FeedWidgetTheme { Content() }
    }

    @Composable
    private fun Content() {
        // Read so that a new render stamp redraws a running session (see FeedWidgetTheme).
        currentState<Preferences>()
        val context = LocalContext.current
        val store = FeedStore(context)
        val name = context.getString(R.string.widget_people_name)
        val address = store.address(FeedKind.PEOPLE)
        val feed = store.json(FeedKind.PEOPLE)?.let(FeedParser::people)
            // Without a day of its own, the list is for the day it was read.
            ?.let { if (it.date == null) it.copy(date = fetchDay(store, FeedKind.PEOPLE)) else it }
        FeedWidgetFrame {
            FeedHeader(
                title = name,
                line = if (feed != null) updatedLine(context, store, FeedKind.PEOPLE) else null,
                open = if (store.isSetUp(FeedKind.PEOPLE)) openPage(address, "/")
                else androidx.glance.appwidget.action.actionStartActivity(FeedSettingsActivity.intent(context, FeedKind.PEOPLE))
            ) {
                FeedIconButton(R.drawable.ic_widget_refresh, R.string.cd_refresh, actionRunCallback<RefreshFeedsAction>())
            }
            val today = LocalDate.now(ZoneId.systemDefault())
            when {
                feed == null -> FeedProblem(FeedKind.PEOPLE, store.status(FeedKind.PEOPLE), name)
                feed.people.isEmpty() -> FeedMessage(
                    context.getString(if (isToday(feed, today)) R.string.people_none_today else R.string.people_waiting_today),
                    null, actionRunCallback<RefreshFeedsAction>()
                )
                else -> PeopleList(feed, today, address)
            }
        }
    }

    private fun isToday(feed: PeopleFeed, today: LocalDate) = feed.date == today

    @Composable
    private fun PeopleList(feed: PeopleFeed, today: LocalDate, address: String) {
        val context = LocalContext.current
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            if (!isToday(feed, today)) {
                item {
                    // Yesterday's people must never pass for today's.
                    FeedText(
                        context.getString(R.string.people_from_day, feed.date?.let(DateTimeFormatter.ofPattern("EEEE, MMM d")::format).orEmpty()),
                        13.sp, GlanceTheme.colors.error, medium = true, modifier = GlanceModifier.padding(bottom = 6.dp)
                    )
                }
            }
            items(feed.people, itemId = { stableId(it.id) }) { person ->
                Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) { PersonCard(person, address) }
            }
        }
    }

    @Composable
    private fun PersonCard(person: TodayPerson, address: String) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(colors.surfaceVariant)
                .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                .clickable(openPage(address, "/people/${person.id}"))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                FeedText(person.name, 15.sp, colors.onSurface, medium = true, modifier = GlanceModifier.defaultWeight())
                if (person.at != null) {
                    Spacer(GlanceModifier.width(8.dp))
                    FeedText(
                        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(person.at.atZone(ZoneId.systemDefault())),
                        13.sp, colors.primary, medium = true
                    )
                }
            }
            if (person.event != null) FeedText(person.event, 12.sp, colors.onSurfaceVariant)
            person.ask.forEach { line ->
                val (label, color) = when (line.kind) {
                    AskKind.ASK -> R.string.people_ask to colors.primary
                    AskKind.OWE -> R.string.people_owe to colors.error
                    AskKind.REPLY -> R.string.people_reply to colors.error
                }
                Line(context.getString(label), color, line.text)
            }
            person.know.forEach { Line(context.getString(R.string.people_know), colors.onSurfaceVariant, it) }
            if (person.privateCount > 0) {
                Line(
                    context.getString(R.string.people_private), colors.onSurfaceVariant,
                    context.resources.getQuantityString(R.plurals.people_private_count, person.privateCount, person.privateCount)
                )
            }
            if (person.ask.isEmpty() && person.know.isEmpty() && person.privateCount == 0) {
                Spacer(GlanceModifier.height(3.dp))
                FeedText(context.getString(R.string.people_nothing_noted), 13.sp, colors.onSurfaceVariant)
            }
        }
    }

    @Composable
    private fun Line(label: String, color: ColorProvider, text: String) {
        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
            FeedText(label, 12.sp, color, medium = true, modifier = GlanceModifier.width(LABEL_WIDTH).padding(top = 1.dp))
            FeedText(text, 13.sp, GlanceTheme.colors.onSurface, maxLines = 2, modifier = GlanceModifier.defaultWeight())
        }
    }

    private companion object {
        val LABEL_WIDTH = 58.dp
    }
}

/** Glance reserves the ids below Long.MIN_VALUE / 2 for itself. */
internal fun stableId(key: String): Long = key.hashCode().toLong()

class PeopleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PeopleWidget()

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        FeedWidgetWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        FeedWidgetWorker.cancelIfUnused(context)
    }
}
