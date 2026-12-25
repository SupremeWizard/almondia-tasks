package com.baer.hado.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import com.baer.hado.R
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedParser
import com.baer.hado.feed.FeedStore
import com.baer.hado.feed.MoneyFormat
import com.baer.hado.feed.PortfolioFeed
import com.baer.hado.feed.PositionFeed
import com.baer.hado.feed.WorthFeed
import com.baer.hado.feed.WorthPoint
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class MoneyView { NET_WORTH, PORTFOLIO }

/** Net worth and Portfolio, switched with the two tabs at the top. */
class MoneyWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        FeedWidgetTheme { Content() }
    }

    @Composable
    private fun Content() {
        // Also what redraws a running session on a new render stamp (see FeedWidgetTheme).
        val saved = currentState<Preferences>()[FeedWidgetKeys.MONEY_VIEW_KEY]
        val view = MoneyView.entries.firstOrNull { it.name == saved } ?: MoneyView.NET_WORTH
        val context = LocalContext.current
        val store = FeedStore(context)
        val name = context.getString(R.string.widget_money_name)
        val address = store.address(FeedKind.MONEY)
        val feed = store.json(FeedKind.MONEY)?.let(FeedParser::money)
        val hidden = store.hideAmounts
        FeedWidgetFrame {
            FeedHeader(
                title = name,
                line = if (feed != null) updatedLine(context, store, FeedKind.MONEY) else null,
                open = if (store.isSetUp(FeedKind.MONEY)) openPage(address, "/")
                else actionStartActivity(FeedSettingsActivity.intent(context, FeedKind.MONEY))
            ) {
                if (feed != null) {
                    FeedIconButton(
                        if (hidden) R.drawable.ic_widget_eye_off else R.drawable.ic_widget_eye,
                        if (hidden) R.string.money_show_amounts else R.string.money_hide_amounts,
                        actionRunCallback<ToggleAmountsAction>()
                    )
                }
                FeedIconButton(R.drawable.ic_widget_refresh, R.string.cd_refresh, actionRunCallback<RefreshFeedsAction>())
            }
            if (feed == null) {
                FeedProblem(FeedKind.MONEY, store.status(FeedKind.MONEY), name)
            } else {
                Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Tab(R.string.money_net_worth, MoneyView.NET_WORTH, view)
                    Spacer(GlanceModifier.width(8.dp))
                    Tab(R.string.money_portfolio, MoneyView.PORTFOLIO, view)
                }
                val refresh = actionRunCallback<RefreshFeedsAction>()
                val day = fetchDay(store, FeedKind.MONEY)
                // An older answer's change was that day's, not today's.
                val dayLabel = if (day == null || day == LocalDate.now()) context.getString(R.string.money_today)
                else context.getString(R.string.money_on_day, DateTimeFormatter.ofPattern("MMM d").format(day))
                when (view) {
                    MoneyView.NET_WORTH -> feed.worth?.let { NetWorth(it, hidden, openPage(address, "/net-worth")) }
                        ?: FeedMessage(context.getString(R.string.money_no_worth), null, refresh)
                    MoneyView.PORTFOLIO -> feed.portfolio?.let { Portfolio(it, dayLabel, hidden, openPage(address, "/portfolio")) }
                        ?: FeedMessage(context.getString(R.string.money_no_portfolio), null, refresh)
                }
            }
        }
    }

    @Composable
    private fun RowScope.Tab(label: Int, target: MoneyView, current: MoneyView) {
        val selected = target == current
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .height(36.dp)
                .cornerRadius(18.dp)
                .background(if (selected) GlanceTheme.colors.secondaryContainer else GlanceTheme.colors.surfaceVariant)
                .clickable(actionRunCallback<MoneyViewAction>(actionParametersOf(MoneyViewAction.PARAM_VIEW to target.name))),
            contentAlignment = Alignment.Center
        ) {
            FeedText(
                LocalContext.current.getString(label), 13.sp,
                if (selected) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onSurfaceVariant,
                medium = selected
            )
        }
    }

    @Composable
    private fun NetWorth(worth: WorthFeed, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val change = FeedParser.change(worth)
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                Column(modifier = GlanceModifier.fillMaxWidth().clickable(open)) {
                    FeedText(MoneyFormat.amount(worth.net, hidden), 28.sp, colors.onSurface, medium = true)
                    if (change != null) {
                        val since = DateTimeFormatter.ofPattern("MMM d").format(change.since)
                        FeedText(
                            changeText(change.amount, change.pct, hidden) + " " + context.getString(R.string.money_since, since),
                            13.sp, changeColor(change.amount.toDouble())
                        )
                    }
                    if (worth.points.size > 1) {
                        Image(
                            provider = ImageProvider(sparkline(worth.points)),
                            contentDescription = context.getString(R.string.money_trend),
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier.fillMaxWidth().height(64.dp).padding(top = 6.dp),
                            colorFilter = ColorFilter.tint(colors.primary)
                        )
                    }
                    Spacer(GlanceModifier.height(6.dp))
                }
            }
            item { AmountRow(context.getString(R.string.money_assets), MoneyFormat.amount(worth.assets, hidden), true, open) }
            item { AmountRow(context.getString(R.string.money_debts), MoneyFormat.amount(-worth.debts, hidden), true, open) }
            if (worth.groups.isNotEmpty()) {
                item {
                    FeedText(
                        context.getString(R.string.money_breakdown), 12.sp, colors.primary, medium = true,
                        modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }
                items(worth.groups) { AmountRow(it.name, MoneyFormat.amount(if (it.owed) -it.value else it.value, hidden), false, open) }
            }
        }
    }

    @Composable
    private fun AmountRow(label: String, amount: String, strong: Boolean, open: Action) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FeedText(
                label, 14.sp, if (strong) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant,
                medium = strong, modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(8.dp))
            FeedText(amount, 14.sp, GlanceTheme.colors.onSurface, medium = strong)
        }
    }

    @Composable
    private fun Portfolio(portfolio: PortfolioFeed, dayLabel: String, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                Column(modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(bottom = 6.dp)) {
                    FeedText(MoneyFormat.amount(portfolio.value, hidden), 28.sp, colors.onSurface, medium = true)
                    if (portfolio.dayChange != null) {
                        FeedText(
                            changeText(portfolio.dayChange, portfolio.dayPct, hidden) + " " + dayLabel,
                            13.sp, changeColor(portfolio.dayChange.toDouble())
                        )
                    }
                    if (portfolio.gain != null) {
                        FeedText(
                            changeText(portfolio.gain, portfolio.gainPct, hidden) + " " + context.getString(R.string.money_total_gain),
                            13.sp, changeColor(portfolio.gain.toDouble())
                        )
                    }
                }
            }
            items(portfolio.positions) { PositionRow(it, hidden, open) }
            if (portfolio.more > 0) {
                item {
                    FeedText(
                        context.getString(R.string.money_more, portfolio.more), 13.sp, colors.primary, medium = true,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 6.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun PositionRow(position: PositionFeed, hidden: Boolean, open: Action) {
        val colors = GlanceTheme.colors
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                FeedText(position.ticker ?: position.name, 14.sp, colors.onSurface, medium = true)
                if (position.ticker != null && position.name != position.ticker) {
                    FeedText(position.name, 12.sp, colors.onSurfaceVariant)
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                FeedText(MoneyFormat.amount(position.value, hidden), 14.sp, colors.onSurface)
                if (position.dayPct != null) {
                    FeedText(MoneyFormat.percent(position.dayPct), 12.sp, changeColor(position.dayPct))
                }
            }
        }
    }

    private fun changeText(amount: Long, pct: Double?, hidden: Boolean): String = when {
        // With amounts hidden the percentage still says how it is going.
        hidden -> pct?.let(MoneyFormat::percent) ?: MoneyFormat.HIDDEN
        pct == null -> MoneyFormat.change(amount)
        else -> "${MoneyFormat.change(amount)} (${MoneyFormat.percent(pct)})"
    }

    /** The trend as a white mask that the widget tints; by day, so gaps keep their width. */
    private fun sparkline(points: List<WorthPoint>): Bitmap {
        val bitmap = Bitmap.createBitmap(SPARK_W, SPARK_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val first = points.first().on.toEpochDay()
        val span = (points.last().on.toEpochDay() - first).coerceAtLeast(1).toFloat()
        val low = points.minOf { it.net }
        val range = (points.maxOf { it.net } - low).toFloat()
        val pad = 5f
        fun x(p: WorthPoint) = pad + (p.on.toEpochDay() - first) / span * (SPARK_W - 2 * pad)
        fun y(p: WorthPoint) = if (range <= 0f) SPARK_H / 2f else SPARK_H - pad - (p.net - low) / range * (SPARK_H - 2 * pad)
        val line = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p), y(p)) else lineTo(x(p), y(p)) }
        }
        val area = Path(line).apply {
            lineTo(x(points.last()), SPARK_H.toFloat())
            lineTo(x(points.first()), SPARK_H.toFloat())
            close()
        }
        canvas.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, SPARK_H.toFloat(), 0x55FFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP)
        })
        canvas.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
        return bitmap
    }

    private companion object {
        // Small on purpose: the picture travels inside the widget update (see RowBudget).
        const val SPARK_W = 480
        const val SPARK_H = 96
    }
}

class MoneyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoneyWidget()

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        FeedWidgetWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        FeedWidgetWorker.cancelIfUnused(context)
    }
}
