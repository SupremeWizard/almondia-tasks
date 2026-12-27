package com.baer.hado.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import com.baer.hado.R
import com.baer.hado.feed.AskKind
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedParser
import com.baer.hado.feed.FeedStore
import com.baer.hado.feed.PeopleFeed
import com.baer.hado.feed.PeopleLook
import com.baer.hado.feed.TodayPerson
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Today's people: for each, what to know and what to ask or owe them. */
class PeopleWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        FeedWidgetTheme(FeedKind.PEOPLE) { Content() }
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
                else androidx.glance.appwidget.action.actionStartActivity(FeedSettingsActivity.intent(context, FeedKind.PEOPLE)),
                logo = R.drawable.ic_logo_people
            ) {
                FeedRefreshButton()
            }
            val today = LocalDate.now(ZoneId.systemDefault())
            when {
                feed == null -> FeedProblem(FeedKind.PEOPLE, store.status(FeedKind.PEOPLE), name)
                feed.people.isEmpty() -> FeedMessage(
                    context.getString(if (isToday(feed, today)) R.string.people_none_today else R.string.people_waiting_today),
                    null, actionRunCallback<RefreshFeedsAction>()
                )
                else -> PeopleList(feed, today, address, store.peopleLook)
            }
        }
    }

    private fun isToday(feed: PeopleFeed, today: LocalDate) = feed.date == today

    @Composable
    private fun PeopleList(feed: PeopleFeed, today: LocalDate, address: String, look: PeopleLook) {
        val context = LocalContext.current
        val (people, morePeople) = look.people(feed.people)
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            if (!isToday(feed, today)) {
                item {
                    // Yesterday's people must never pass for today's.
                    FeedText(
                        context.getString(R.string.people_from_day, feed.date?.let(DateTimeFormatter.ofPattern("EEEE, MMM d")::format).orEmpty()),
                        13.sp, LocalFeedColors.current.bad, medium = true, modifier = GlanceModifier.padding(bottom = 6.dp)
                    )
                }
            }
            items(people, itemId = { stableId(it.id) }) { person ->
                Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) { PersonCard(person, address, look) }
            }
            if (morePeople > 0) {
                item {
                    // The person chose to see only the first few here; the rest are one tap away.
                    FeedText(
                        context.resources.getQuantityString(R.plurals.people_more_people, morePeople, morePeople),
                        13.sp, LocalFeedColors.current.accent, medium = true,
                        modifier = GlanceModifier.fillMaxWidth().clickable(openPage(address, "/")).padding(vertical = 4.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun PersonCard(person: TodayPerson, address: String, look: PeopleLook) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val lines = look.lines(person)
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(colors.card)
                .cornerRadius(18.dp)
                .clickable(openPage(address, "/people/${person.id}"))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // The same color for the same person every day.
                FeedTile(null, person.name, 36.dp, round = true)
                Spacer(GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    FeedText(person.name, 15.sp, colors.text, medium = true)
                    if (person.event != null) FeedText(person.event, 12.sp, colors.muted)
                }
                if (person.at != null) {
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier.background(colors.selected).cornerRadius(12.dp).padding(horizontal = 9.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FeedText(
                            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(person.at.atZone(ZoneId.systemDefault())),
                            12.sp, colors.onSelected, medium = true
                        )
                    }
                }
            }
            Spacer(GlanceModifier.height(3.dp))
            lines.ask.forEach { line ->
                when (line.kind) {
                    AskKind.ASK -> Line(R.drawable.ic_line_message, context.getString(R.string.people_ask), colors.accent, line.text)
                    AskKind.OWE -> Line(R.drawable.ic_line_arrow_right, context.getString(R.string.people_owe), colors.bad, line.text)
                    AskKind.REPLY -> Line(R.drawable.ic_line_mail, context.getString(R.string.people_reply), colors.bad, line.text)
                }
            }
            lines.know.forEach { Line(R.drawable.ic_line_info, context.getString(R.string.people_know), colors.muted, it) }
            if (lines.privateCount > 0) {
                Line(
                    R.drawable.ic_line_lock, context.getString(R.string.people_private), colors.muted,
                    context.resources.getQuantityString(R.plurals.people_private_count, lines.privateCount, lines.privateCount)
                )
            }
            if (lines.more > 0) {
                FeedText(
                    context.resources.getQuantityString(R.plurals.people_more_lines, lines.more, lines.more),
                    12.sp, colors.muted, modifier = GlanceModifier.padding(top = 4.dp)
                )
            }
            if (person.ask.isEmpty() && person.know.isEmpty() && person.privateCount == 0) {
                FeedText(context.getString(R.string.people_nothing_noted), 13.sp, colors.muted, modifier = GlanceModifier.padding(top = 3.dp))
            }
        }
    }

    @Composable
    private fun Line(@DrawableRes icon: Int, label: String, color: ColorProvider, text: String) {
        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
            Box(modifier = GlanceModifier.width(20.dp).padding(top = 2.dp)) {
                Image(ImageProvider(icon), null, GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(color))
            }
            FeedText(label, 12.sp, color, medium = true, modifier = GlanceModifier.width(LABEL_WIDTH).padding(top = 1.dp))
            FeedText(text, 13.sp, LocalFeedColors.current.text, maxLines = 2, modifier = GlanceModifier.defaultWeight())
        }
    }

    private companion object {
        val LABEL_WIDTH = 56.dp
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

    // The tabs and rows are laid out for the width the launcher reports, so a resize is drawn again.
    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        FeedWidgets.requestRedraw(context, FeedKind.PEOPLE)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        FeedWidgetWorker.cancelIfUnused(context)
    }
}
