package com.baer.hado.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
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
import com.baer.hado.feed.CardFeed
import com.baer.hado.feed.CardsFeed
import com.baer.hado.feed.ChargeFeed
import com.baer.hado.feed.ChargeKind
import com.baer.hado.feed.CheckFeed
import com.baer.hado.feed.FeedAddress
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedParser
import com.baer.hado.feed.FeedStore
import com.baer.hado.feed.HomeFeed
import com.baer.hado.feed.HomeRow
import com.baer.hado.feed.MoneyFormat
import com.baer.hado.feed.PortfolioFeed
import com.baer.hado.feed.PositionFeed
import com.baer.hado.feed.WorthFeed
import androidx.glance.unit.ColorProvider
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class MoneyView { HOME, NET_WORTH, PORTFOLIO, CARDS }

/** Home (the checking account and what is coming up), Net worth, Portfolio and Cards, switched with the tabs at the top. */
class MoneyWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        FeedWidgetTheme { Content() }
    }

    @Composable
    private fun Content() {
        // Also what redraws a running session on a new render stamp (see FeedWidgetTheme).
        val saved = currentState<Preferences>()[FeedWidgetKeys.MONEY_VIEW_KEY]
        val context = LocalContext.current
        val store = FeedStore(context)
        val name = context.getString(R.string.widget_money_name)
        val address = store.address(FeedKind.MONEY)
        val feed = store.json(FeedKind.MONEY)?.let(FeedParser::money)
        val hidden = store.hideAmounts
        // Until a tab is picked: Home, as in Money itself, once Money sends it.
        val view = MoneyView.entries.firstOrNull { it.name == saved }
            ?: if (feed?.home != null) MoneyView.HOME else MoneyView.NET_WORTH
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
                FeedRefreshButton()
            }
            if (feed == null) {
                FeedProblem(FeedKind.MONEY, store.status(FeedKind.MONEY), name)
            } else {
                Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Tab(R.string.money_home, MoneyView.HOME, view)
                    Spacer(GlanceModifier.width(4.dp))
                    Tab(R.string.money_net_worth, MoneyView.NET_WORTH, view)
                    Spacer(GlanceModifier.width(4.dp))
                    Tab(R.string.money_portfolio, MoneyView.PORTFOLIO, view)
                    Spacer(GlanceModifier.width(4.dp))
                    Tab(R.string.money_cards, MoneyView.CARDS, view)
                }
                val refresh = actionRunCallback<RefreshFeedsAction>()
                val day = fetchDay(store, FeedKind.MONEY)
                // An older answer's change was that day's, not today's.
                val dayLabel = if (day == null || day == LocalDate.now()) context.getString(R.string.money_today)
                else context.getString(R.string.money_on_day, DateTimeFormatter.ofPattern("MMM d").format(day))
                when (view) {
                    MoneyView.HOME -> feed.home?.let { Home(it, hidden, openPage(address, "/"), openPage(address, FeedAddress.ADD_CHECK)) }
                        ?: FeedMessage(
                            context.getString(if (feed.homeSent) R.string.money_no_checking else R.string.money_no_home),
                            null, refresh
                        )
                    MoneyView.NET_WORTH -> feed.worth?.let { NetWorth(it, hidden, openPage(address, "/net-worth")) }
                        ?: FeedMessage(context.getString(R.string.money_no_worth), null, refresh)
                    MoneyView.PORTFOLIO -> feed.portfolio?.let { Portfolio(it, dayLabel, hidden, openPage(address, "/portfolio")) }
                        ?: FeedMessage(context.getString(R.string.money_no_portfolio), null, refresh)
                    MoneyView.CARDS -> feed.cards?.let { Cards(it, hidden, openPage(address, "/cards")) }
                        ?: FeedMessage(
                            context.getString(if (feed.cardsSent) R.string.money_no_cards else R.string.money_no_cards_view),
                            null, refresh
                        )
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
                LocalContext.current.getString(label), 12.sp,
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
                            provider = ImageProvider(sparkline(worth.points.map { it.on to it.net })),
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
    private fun Home(home: HomeFeed, hidden: Boolean, open: Action, addCheck: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val good = changeColor(1.0)
        val weekDay = DateTimeFormatter.ofPattern("EEE, MMM d")
        val shortDay = DateTimeFormatter.ofPattern("MMM d")
        val lowest = home.lowest
        val horizon = home.horizon
        val verdict: Pair<String, ColorProvider>? = if (lowest == null) {
            null
        } else if (home.needsTransfer) {
            Pair(
                if (hidden) context.getString(R.string.money_home_short_hidden, weekDay.format(lowest.on))
                else context.getString(R.string.money_home_short, MoneyFormat.amount(lowest.amount), weekDay.format(lowest.on)),
                colors.error
            )
        } else if (horizon == null) {
            null
        } else {
            Pair(
                if (hidden) context.resources.getQuantityString(R.plurals.money_home_covered_hidden, horizon, horizon)
                else context.resources.getQuantityString(
                    R.plurals.money_home_covered, horizon, horizon, MoneyFormat.amount(lowest.amount), shortDay.format(lowest.on)
                ),
                good
            )
        }
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                Column(modifier = GlanceModifier.fillMaxWidth().clickable(open)) {
                    FeedText(home.checking ?: context.getString(R.string.money_checking), 12.sp, colors.onSurfaceVariant)
                    FeedText(MoneyFormat.amount(home.balance, hidden), 28.sp, colors.onSurface, medium = true)
                    if (home.at != null) {
                        FeedText(context.getString(R.string.money_as_of, dayTime(home.at)), 12.sp, colors.onSurfaceVariant)
                    }
                    if (verdict != null) {
                        FeedText(verdict.first, 13.sp, verdict.second, maxLines = 3, modifier = GlanceModifier.padding(top = 4.dp))
                    }
                    if (home.points.size > 1) {
                        Image(
                            provider = ImageProvider(sparkline(home.points.map { it.on to it.amount }, home.minimum)),
                            contentDescription = context.getString(R.string.money_home_trend),
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier.fillMaxWidth().height(64.dp).padding(top = 6.dp),
                            colorFilter = ColorFilter.tint(if (home.needsTransfer) colors.error else colors.primary)
                        )
                    }
                    Spacer(GlanceModifier.height(4.dp))
                }
            }
            if (home.attention > 0) {
                item {
                    FeedText(
                        context.resources.getQuantityString(R.plurals.money_home_attention, home.attention, home.attention),
                        13.sp, colors.primary, medium = true,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp)
                    )
                }
            }
            if (home.transfers.isNotEmpty()) {
                item { Heading(context.getString(R.string.money_home_transfers)) }
                items(home.transfers) { t ->
                    val late = t.late
                    val needed = t.neededOn
                    val send = t.sendOn
                    val line = when {
                        late && needed != null -> context.getString(R.string.money_home_send_late, shortDay.format(needed))
                        send != null -> context.getString(R.string.money_home_send_by, weekDay.format(send))
                        else -> null
                    }
                    FlowRow(
                        context.getString(R.string.money_home_from, t.from), line, if (late) colors.error else colors.onSurfaceVariant,
                        MoneyFormat.amount(t.amount, hidden), colors.onSurface, null, colors.onSurfaceVariant, open
                    )
                }
            }
            if (home.onTheWay.isNotEmpty()) {
                item { Heading(context.getString(R.string.money_home_on_the_way)) }
                items(home.onTheWay) { t ->
                    val line = t.expectedOn?.let {
                        context.getString(
                            if (t.overdue) R.string.money_home_expected_late else R.string.money_home_expected, weekDay.format(it)
                        )
                    }
                    FlowRow(
                        context.getString(R.string.money_home_from, t.from), line, if (t.overdue) colors.error else colors.onSurfaceVariant,
                        MoneyFormat.amount(t.amount, hidden), colors.onSurface, null, colors.onSurfaceVariant, open
                    )
                }
            }
            val checks = home.checks
            if (checks != null) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth().clickable(open)) {
                        // The way to add one sits beside the heading, so it is in reach however many checks are out.
                        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            FeedText(
                                context.getString(R.string.money_checks), 12.sp, colors.primary, medium = true,
                                modifier = GlanceModifier.defaultWeight().padding(top = 8.dp, bottom = 2.dp)
                            )
                            FeedText(
                                context.getString(R.string.money_check_add), 13.sp, colors.primary, medium = true,
                                modifier = GlanceModifier.clickable(addCheck).padding(start = 12.dp, top = 8.dp, bottom = 4.dp)
                            )
                        }
                        if (checks.count > 0) {
                            FeedText(
                                if (hidden) context.resources.getQuantityString(R.plurals.money_checks_out_hidden, checks.count, checks.count)
                                else context.resources.getQuantityString(
                                    R.plurals.money_checks_out, checks.count, checks.count, MoneyFormat.amount(checks.total)
                                ),
                                12.sp, colors.onSurfaceVariant
                            )
                        }
                    }
                }
                items(checks.out) { check -> CheckRow(check, hidden, weekDay, shortDay, open) }
                if (checks.count > checks.out.size) {
                    item {
                        FeedText(
                            context.getString(R.string.money_more, checks.count - checks.out.size), 13.sp, colors.primary, medium = true,
                            modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 6.dp)
                        )
                    }
                }
            }
            item { Heading(context.getString(R.string.money_home_coming)) }
            if (home.coming.isEmpty()) {
                item {
                    FeedText(
                        context.getString(R.string.money_home_nothing), 13.sp, colors.onSurfaceVariant,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp)
                    )
                }
            }
            items(home.coming) { row -> ComingRow(row, home.minimum, hidden, weekDay, good, open) }
            if (home.more > 0) {
                item {
                    FeedText(
                        context.getString(R.string.money_more, home.more), 13.sp, colors.primary, medium = true,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 6.dp)
                    )
                }
            }
        }
    }

    /** "Check 1042 to Dana" with when it should clear, or when it was written. */
    @Composable
    private fun CheckRow(check: CheckFeed, hidden: Boolean, weekDay: DateTimeFormatter, shortDay: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val payee = check.payee
        val number = check.number
        val title = when {
            number != null && payee != null -> context.getString(R.string.money_check_number_to, number, payee)
            payee != null -> context.getString(R.string.money_check_to, payee)
            number != null -> context.getString(R.string.money_check_number, number)
            else -> context.getString(R.string.money_check)
        }
        val expected = check.expectedOn?.takeIf { !it.isBefore(LocalDate.now()) }
        val written = check.writtenOn
        val line = when {
            check.stale && written != null -> context.getString(R.string.money_check_stale, shortDay.format(written))
            expected != null -> context.getString(R.string.money_check_clears, weekDay.format(expected))
            written != null -> context.getString(R.string.money_check_written, shortDay.format(written))
            else -> null
        }
        FlowRow(
            title, line, if (check.stale) colors.error else colors.onSurfaceVariant,
            MoneyFormat.amount(check.amount, hidden), colors.onSurface, null, colors.onSurfaceVariant, open
        )
    }

    @Composable
    private fun Cards(cards: CardsFeed, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val good = changeColor(1.0)
        val weekDay = DateTimeFormatter.ofPattern("EEE, MMM d")
        val today = LocalDate.now()
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                Column(modifier = GlanceModifier.fillMaxWidth().clickable(open)) {
                    FeedText(context.getString(R.string.money_cards_owed), 12.sp, colors.onSurfaceVariant)
                    FeedText(MoneyFormat.amount(cards.owed, hidden), 28.sp, colors.onSurface, medium = true)
                    val month = cards.month
                    val lastMonth = cards.lastMonth
                    if (month != null && !hidden) {
                        FeedText(context.getString(R.string.money_cards_month, MoneyFormat.amount(month)), 13.sp, colors.onSurface)
                        if (lastMonth != null) {
                            FeedText(
                                context.getString(R.string.money_cards_last_month, MoneyFormat.amount(lastMonth)),
                                12.sp, colors.onSurfaceVariant
                            )
                        }
                    }
                    if (cards.pendingCount > 0) {
                        FeedText(
                            if (hidden) context.resources.getQuantityString(R.plurals.money_cards_pending_hidden, cards.pendingCount, cards.pendingCount)
                            else context.resources.getQuantityString(
                                R.plurals.money_cards_pending, cards.pendingCount, MoneyFormat.amount(cards.pending), cards.pendingCount
                            ),
                            12.sp, colors.onSurfaceVariant
                        )
                    }
                    Spacer(GlanceModifier.height(4.dp))
                }
            }
            if (cards.cards.isNotEmpty()) {
                item { Heading(context.getString(R.string.money_cards)) }
                items(cards.cards) { card -> CardRow(card, hidden, weekDay, today, open) }
            }
            item { Heading(context.getString(R.string.money_cards_recent)) }
            if (cards.recent.isEmpty()) {
                item {
                    FeedText(
                        context.getString(R.string.money_cards_nothing), 13.sp, colors.onSurfaceVariant,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp)
                    )
                }
            }
            items(cards.recent) { charge -> ChargeRow(charge, hidden, weekDay, good, open) }
            if (cards.more > 0) {
                item {
                    FeedText(
                        context.getString(R.string.money_more, cards.more), 13.sp, colors.primary, medium = true,
                        modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 6.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun CardRow(card: CardFeed, hidden: Boolean, day: DateTimeFormatter, today: LocalDate, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val due = card.dueOn
        val statement = card.statement
        val month = card.month
        val last4 = card.last4
        val line = when {
            due != null && statement != null && !hidden ->
                context.getString(R.string.money_cards_due, MoneyFormat.amount(statement), day.format(due))
            due != null -> context.getString(R.string.money_cards_due_hidden, day.format(due))
            month != null && !hidden -> context.getString(R.string.money_cards_card_month, MoneyFormat.amount(month))
            else -> null
        }
        FlowRow(
            title = if (last4 != null && last4 != card.name) "${card.name} \u2022\u2022$last4" else card.name,
            line = line,
            // A statement whose day has passed is still unpaid in Money.
            lineColor = if (due != null && due < today) colors.error else colors.onSurfaceVariant,
            amount = card.balance?.let { MoneyFormat.amount(it, hidden) } ?: "",
            amountColor = colors.onSurface,
            under = card.pending.takeIf { it > 0 && !hidden }?.let { context.getString(R.string.money_cards_card_pending, MoneyFormat.amount(it)) },
            underColor = colors.onSurfaceVariant,
            open = open
        )
    }

    @Composable
    private fun ChargeRow(charge: ChargeFeed, hidden: Boolean, day: DateTimeFormatter, good: ColorProvider, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val on = day.format(charge.on)
        val card = charge.card
        val where = when {
            card == null -> on
            card.all { it.isDigit() } -> "$on, \u2022\u2022$card"
            else -> "$on, $card"
        }
        val isCharge = charge.kind == ChargeKind.CHARGE
        FlowRow(
            title = charge.label,
            line = if (charge.pending) context.getString(R.string.money_cards_pending_row, where) else where,
            lineColor = colors.onSurfaceVariant,
            amount = MoneyFormat.cardRow(charge.amount, isCharge, hidden),
            // Green only for money that came back; a payment is neither spending nor a gain.
            amountColor = when {
                isCharge -> colors.onSurface
                charge.amount > 0 -> good
                else -> colors.onSurfaceVariant
            },
            under = when (charge.kind) {
                ChargeKind.PAYMENT -> context.getString(R.string.money_cards_payment)
                ChargeKind.REFUND -> context.getString(R.string.money_cards_refund)
                ChargeKind.CHARGE -> null
            },
            underColor = colors.onSurfaceVariant,
            open = open
        )
    }

    @Composable
    private fun ComingRow(row: HomeRow, minimum: Long?, hidden: Boolean, day: DateTimeFormatter, good: ColorProvider, open: Action) {
        val context = LocalContext.current
        val colors = GlanceTheme.colors
        val on = day.format(row.on)
        FlowRow(
            title = row.label,
            line = if (row.estimate) context.getString(R.string.money_home_estimate, on) else on,
            lineColor = colors.onSurfaceVariant,
            amount = if (row.amount > 0) MoneyFormat.change(row.amount, hidden) else MoneyFormat.amount(row.amount, hidden),
            amountColor = if (row.amount > 0) good else colors.onSurface,
            // The balance after it; with amounts hidden a second row of dots says nothing.
            under = row.balance?.takeIf { !hidden }?.let { MoneyFormat.amount(it) },
            underColor = if (minimum != null && (row.balance ?: minimum) < minimum) colors.error else colors.onSurfaceVariant,
            open = open
        )
    }

    @Composable
    private fun Heading(text: String) {
        FeedText(text, 12.sp, GlanceTheme.colors.primary, medium = true, modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp))
    }

    /** What it is with a line under it on the left, the amount with a line under it on the right. */
    @Composable
    private fun FlowRow(
        title: String, line: String?, lineColor: ColorProvider,
        amount: String, amountColor: ColorProvider, under: String?, underColor: ColorProvider, open: Action
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                FeedText(title, 14.sp, GlanceTheme.colors.onSurface, medium = true)
                if (line != null) FeedText(line, 12.sp, lineColor)
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                FeedText(amount, 14.sp, amountColor)
                if (under != null) FeedText(under, 12.sp, underColor)
            }
        }
    }

    private fun dayTime(at: Instant): String {
        val time = at.atZone(ZoneId.systemDefault())
        return DateTimeFormatter.ofPattern("MMM d").format(time) + ", " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(time)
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

    /**
     * The trend as a white mask that the widget tints; by day, so gaps keep their width. [floor] is drawn as a
     * dashed line and kept in view: for checking, how close the balance comes to its minimum.
     */
    private fun sparkline(points: List<Pair<LocalDate, Long>>, floor: Long? = null): Bitmap {
        val bitmap = Bitmap.createBitmap(SPARK_W, SPARK_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val first = points.first().first.toEpochDay()
        val span = (points.last().first.toEpochDay() - first).coerceAtLeast(1).toFloat()
        val low = minOf(points.minOf { it.second }, floor ?: Long.MAX_VALUE)
        val range = (maxOf(points.maxOf { it.second }, floor ?: Long.MIN_VALUE) - low).toFloat()
        val pad = 5f
        fun x(p: Pair<LocalDate, Long>) = pad + (p.first.toEpochDay() - first) / span * (SPARK_W - 2 * pad)
        fun y(value: Long) = if (range <= 0f) SPARK_H / 2f else SPARK_H - pad - (value - low) / range * (SPARK_H - 2 * pad)
        val line = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(p), y(p.second)) else lineTo(x(p), y(p.second)) }
        }
        val area = Path(line).apply {
            lineTo(x(points.last()), SPARK_H.toFloat())
            lineTo(x(points.first()), SPARK_H.toFloat())
            close()
        }
        canvas.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, SPARK_H.toFloat(), 0x55FFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP)
        })
        if (floor != null && range > 0f) {
            canvas.drawLine(pad, y(floor), SPARK_W - pad, y(floor), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFFFFF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2f
                pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
            })
        }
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
