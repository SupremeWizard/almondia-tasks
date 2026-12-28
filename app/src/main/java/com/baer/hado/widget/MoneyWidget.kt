package com.baer.hado.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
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
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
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
import com.baer.hado.feed.HomeArrival
import com.baer.hado.feed.HomeFeed
import com.baer.hado.feed.HomeRow
import com.baer.hado.feed.HomeTransfer
import com.baer.hado.feed.MoneyFormat
import com.baer.hado.feed.MoneyLook
import com.baer.hado.feed.MoneyPart
import com.baer.hado.feed.PortfolioFeed
import com.baer.hado.feed.PositionFeed
import com.baer.hado.feed.WorthFeed
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class MoneyView(val part: MoneyPart) {
    HOME(MoneyPart.HOME), NET_WORTH(MoneyPart.WORTH), PORTFOLIO(MoneyPart.PORTFOLIO), CARDS(MoneyPart.CARDS);

    companion object {
        /**
         * The tabs for an answer that keeps [hidden] from this person, in the person's own order and without the
         * tabs the person switched off ([look]); in the usual order when nothing was chosen.
         */
        fun shown(hidden: Set<MoneyPart>, look: MoneyLook = MoneyLook()): List<MoneyView> =
            look.tabs(hidden).map { part -> entries.first { it.part == part } }

        /**
         * The view to draw: the tab that was tapped, if it is still shown; else the first tab the person chose
         * in the settings; else, with the tabs in their usual order, Home as in Money itself once Money sends
         * it; else the first tab there is. Null when Money shows this person nothing.
         */
        fun pick(saved: String?, hasHome: Boolean, hidden: Set<MoneyPart>, look: MoneyLook = MoneyLook()): MoneyView? {
            val shown = shown(hidden, look)
            val usual = if (look.fullOrder == MoneyPart.entries) (if (hasHome) HOME else NET_WORTH).takeIf { it in shown } else null
            return shown.firstOrNull { it.name == saved }
                ?: shown.firstOrNull { it.part == look.first }
                ?: usual
                ?: shown.firstOrNull()
        }
    }
}

/** Home (the checking account and what is coming up), Net worth, Portfolio and Cards, switched with the tabs at the top. */
class MoneyWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        FeedWidgetTheme(FeedKind.MONEY) { Content() }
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
        val hiddenParts = feed?.hidden.orEmpty()
        val look = store.moneyLook
        val tabs = MoneyView.shown(hiddenParts, look)
        val view = MoneyView.pick(saved, feed?.home != null, hiddenParts, look)
        val wide = feedWidgetWidthDp() >= WIDE_TABS_DP
        FeedWidgetFrame {
            FeedHeader(
                title = name,
                line = if (feed != null) updatedLine(context, store, FeedKind.MONEY) else null,
                open = if (store.isSetUp(FeedKind.MONEY)) openPage(address, "/")
                else actionStartActivity(FeedSettingsActivity.intent(context, FeedKind.MONEY)),
                logo = R.drawable.ic_logo_money
            ) {
                if (feed != null) {
                    FeedIconButton(
                        if (hidden) R.drawable.ic_line_eye_off else R.drawable.ic_line_eye,
                        if (hidden) R.string.money_show_amounts else R.string.money_hide_amounts,
                        actionRunCallback<ToggleAmountsAction>()
                    )
                }
                FeedRefreshButton()
            }
            if (feed == null) {
                FeedProblem(FeedKind.MONEY, store.status(FeedKind.MONEY), name)
            } else {
                // One tab is no choice: it is left out, and the view fills the widget.
                if (tabs.size > 1) {
                    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        tabs.forEachIndexed { i, tab ->
                            if (i > 0) Spacer(GlanceModifier.width(5.dp))
                            when (tab) {
                                MoneyView.HOME -> Tab(R.drawable.ic_line_home, R.string.money_home, tab, view, wide)
                                MoneyView.NET_WORTH -> Tab(R.drawable.ic_line_trend, R.string.money_net_worth, tab, view, wide)
                                MoneyView.PORTFOLIO -> Tab(R.drawable.ic_line_pie, R.string.money_portfolio, tab, view, wide)
                                MoneyView.CARDS -> Tab(R.drawable.ic_line_card, R.string.money_cards, tab, view, wide)
                            }
                        }
                    }
                }
                val refresh = actionRunCallback<RefreshFeedsAction>()
                val day = fetchDay(store, FeedKind.MONEY)
                // An older answer's change was that day's, not today's.
                val dayLabel = if (day == null || day == LocalDate.now()) context.getString(R.string.money_today)
                else context.getString(R.string.money_on_day, DateTimeFormatter.ofPattern("MMM d").format(day))
                when (view) {
                    MoneyView.HOME -> feed.home?.let {
                        Home(
                            it, hidden, look, openPage(address, "/"),
                            openPage(address, FeedAddress.ADD_CHECK), openPage(address, FeedAddress.CHECK_PHOTO)
                        )
                    } ?: FeedMessage(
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
                    null -> FeedMessage(context.getString(R.string.money_nothing_shown), null, refresh)
                }
            }
        }
    }

    /** On a wide widget the icon sits beside the word; on a narrow one above it, so four tabs always fit. */
    @Composable
    private fun RowScope.Tab(@DrawableRes icon: Int, label: Int, target: MoneyView, current: MoneyView?, wide: Boolean) {
        val colors = LocalFeedColors.current
        val selected = target == current
        val ink = if (selected) colors.onSelected else colors.muted
        val tab = GlanceModifier
            .defaultWeight()
            .background(if (selected) colors.selected else colors.chip)
            .clickable(actionRunCallback<MoneyViewAction>(actionParametersOf(MoneyViewAction.PARAM_VIEW to target.name)))
        val text = LocalContext.current.getString(label)
        if (wide) {
            Row(
                modifier = tab.height(34.dp).cornerRadius(17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(ImageProvider(icon), null, GlanceModifier.size(15.dp), colorFilter = ColorFilter.tint(ink))
                Spacer(GlanceModifier.width(5.dp))
                FeedText(text, 12.sp, ink, medium = selected)
            }
        } else {
            Column(
                modifier = tab.height(46.dp).cornerRadius(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(ImageProvider(icon), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(ink))
                FeedText(text, 11.sp, ink, medium = selected)
            }
        }
    }

    /** The title line of a view's first card: a tile, what the number under it is, and a badge. */
    @Composable
    private fun CardTitle(kind: TileKind, title: String, line: String?, badge: @Composable () -> Unit = {}) {
        val colors = LocalFeedColors.current
        Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FeedTile(kind, title)
            Spacer(GlanceModifier.width(10.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                FeedText(title, 13.sp, colors.text, medium = true)
                if (line != null) FeedText(line, 12.sp, colors.muted)
            }
            badge()
        }
    }

    @Composable
    private fun NetWorth(worth: WorthFeed, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val change = FeedParser.change(worth)
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                FeedCard(open) {
                    CardTitle(TileKind.PIE, context.getString(R.string.money_net_worth), null)
                    FeedText(MoneyFormat.amount(worth.net, hidden), 30.sp, colors.text, medium = true)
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
                            colorFilter = ColorFilter.tint(colors.accent)
                        )
                    }
                }
            }
            item {
                FeedCard {
                    FeedRow(
                        { FeedTile(TileKind.INCOME, "") }, context.getString(R.string.money_assets), null, colors.muted,
                        MoneyFormat.amount(worth.assets, hidden), colors.text, null, colors.muted, open
                    )
                    FeedRow(
                        { FeedTile(TileKind.TAX, "") }, context.getString(R.string.money_debts), null, colors.muted,
                        MoneyFormat.amount(-worth.debts, hidden), colors.text, null, colors.muted, open
                    )
                }
            }
            if (worth.groups.isNotEmpty()) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        FeedHeading(R.drawable.ic_line_pie, context.getString(R.string.money_breakdown))
                        FeedCard {
                            FeedRows(worth.groups) {
                                FeedRow(
                                    { FeedTile(TileLooks.ofGroup(it.name), it.name) }, it.name, null, colors.muted,
                                    MoneyFormat.amount(if (it.owed) -it.value else it.value, hidden), colors.text, null, colors.muted, open
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Home(home: HomeFeed, hidden: Boolean, look: MoneyLook, open: Action, addCheck: Action, checkPhoto: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val weekDay = DateTimeFormatter.ofPattern("EEE, MMM d")
        val shortDay = DateTimeFormatter.ofPattern("MMM d")
        val checks = home.checks
        // The person's own choices: sections that are switched off, and how far ahead Coming up looks.
        val checkButtons = checks != null && look.checkButtons
        val coming = look.coming(home.coming, LocalDate.now())
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item { HomeHero(home, hidden, shortDay, open) }
            if (checkButtons || home.attention > 0) {
                item {
                    Row(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        if (checkButtons) {
                            FeedChip(
                                R.drawable.ic_line_plus, context.getString(R.string.money_check_add), colors.selected, colors.onSelected,
                                GlanceModifier.defaultWeight(), addCheck
                            )
                            Spacer(GlanceModifier.width(6.dp))
                            FeedChip(
                                R.drawable.ic_line_camera, context.getString(R.string.money_check_photo), colors.chip, colors.text,
                                GlanceModifier.defaultWeight(), checkPhoto
                            )
                        }
                        if (home.attention > 0) {
                            if (checkButtons) Spacer(GlanceModifier.width(6.dp))
                            FeedChip(
                                R.drawable.ic_line_alert,
                                context.resources.getQuantityString(R.plurals.money_home_look, home.attention, home.attention),
                                colors.warnBack, colors.warn, action = open
                            )
                        }
                    }
                }
            }
            if (look.transfers && home.transfers.isNotEmpty()) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        FeedHeading(R.drawable.ic_line_transfer, context.getString(R.string.money_home_transfers))
                        FeedCard { FeedRows(home.transfers) { TransferRow(it, hidden, weekDay, shortDay, open) } }
                    }
                }
            }
            if (look.onTheWay && home.onTheWay.isNotEmpty()) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        FeedHeading(R.drawable.ic_line_transfer, context.getString(R.string.money_home_on_the_way))
                        FeedCard { FeedRows(home.onTheWay) { ArrivalRow(it, hidden, weekDay, open) } }
                    }
                }
            }
            // Checks before the payments ahead, as on Money's own Home: that list can be long.
            if (look.checks && checks != null) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        FeedHeading(
                            R.drawable.ic_line_cheque, context.getString(R.string.money_checks),
                            when {
                                checks.count <= 0 -> context.getString(R.string.money_checks_none)
                                hidden -> context.resources.getQuantityString(R.plurals.money_checks_out_hidden, checks.count, checks.count)
                                else -> context.resources.getQuantityString(
                                    R.plurals.money_checks_out, checks.count, checks.count, MoneyFormat.amount(checks.total)
                                )
                            }
                        )
                        if (checks.out.isEmpty()) {
                            Spacer(GlanceModifier.height(6.dp))
                        } else {
                            FeedCard {
                                FeedRows(checks.out) { CheckRow(it, hidden, weekDay, shortDay, open) }
                                if (checks.count > checks.out.size) More(checks.count - checks.out.size, open)
                            }
                        }
                    }
                }
            }
            if (look.coming) item {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    FeedHeading(
                        R.drawable.ic_line_calendar, context.getString(R.string.money_home_coming),
                        // Says what the small number under each amount is.
                        if (!hidden && coming.any { it.balance != null }) context.getString(R.string.money_home_balance_after) else null
                    )
                    FeedCard {
                        if (coming.isEmpty()) {
                            FeedText(
                                context.getString(R.string.money_home_nothing), 13.sp, colors.muted,
                                modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp)
                            )
                        } else {
                            FeedRows(comingByDay(coming)) { entry ->
                                val row = entry.row
                                if (row == null) {
                                    FeedText(
                                        weekDay.format(entry.on), 12.sp, colors.muted, medium = true,
                                        modifier = GlanceModifier.padding(top = 4.dp)
                                    )
                                } else {
                                    ComingRow(row, home.minimum, hidden, open)
                                }
                            }
                        }
                        // Rows past the person's own number of days are left out on purpose, so not counted as more.
                        if (home.more > 0 && coming.size == home.coming.size) More(home.more, open)
                    }
                }
            }
        }
    }

    /** The checking account: what it holds, whether the days ahead are covered, and its lowest point. */
    @Composable
    private fun HomeHero(home: HomeFeed, hidden: Boolean, shortDay: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val lowest = home.lowest
        val horizon = home.horizon
        FeedCard(open) {
            CardTitle(
                TileKind.BANK, home.checking ?: context.getString(R.string.money_checking),
                home.at?.let { context.getString(R.string.money_as_of, dayTime(it)) }
            ) {
                if (lowest != null && home.needsTransfer) {
                    Spacer(GlanceModifier.width(6.dp))
                    FeedChip(
                        R.drawable.ic_line_alert, context.getString(R.string.money_home_transfer_needed),
                        colors.badBack, colors.bad, height = 26.dp
                    )
                } else if (lowest != null && horizon != null) {
                    Spacer(GlanceModifier.width(6.dp))
                    FeedChip(
                        R.drawable.ic_line_check, context.resources.getQuantityString(R.plurals.money_home_covered_days, horizon, horizon),
                        colors.goodBack, colors.good, height = 26.dp
                    )
                }
            }
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                FeedText(
                    MoneyFormat.amount(home.balance, hidden), 30.sp, colors.text, medium = true,
                    modifier = GlanceModifier.defaultWeight()
                )
                if (lowest != null) {
                    Column(horizontalAlignment = Alignment.End, modifier = GlanceModifier.padding(bottom = 4.dp)) {
                        FeedText(context.getString(R.string.money_home_lowest), 11.sp, colors.muted)
                        FeedText(
                            if (hidden) shortDay.format(lowest.on)
                            else context.getString(R.string.money_home_lowest_on, MoneyFormat.amount(lowest.amount), shortDay.format(lowest.on)),
                            13.sp, if (home.needsTransfer) colors.bad else colors.text, medium = true
                        )
                    }
                }
            }
            if (home.points.size > 1) {
                Image(
                    provider = ImageProvider(sparkline(home.points.map { it.on to it.amount }, home.minimum, lowest?.on)),
                    contentDescription = context.getString(R.string.money_home_trend),
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(64.dp).padding(top = 6.dp),
                    colorFilter = ColorFilter.tint(if (home.needsTransfer) colors.bad else colors.accent)
                )
            }
        }
    }

    @Composable
    private fun TransferRow(t: HomeTransfer, hidden: Boolean, weekDay: DateTimeFormatter, shortDay: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val needed = t.neededOn
        val send = t.sendOn
        val line = when {
            t.late && needed != null -> context.getString(R.string.money_home_send_late, shortDay.format(needed))
            send != null -> context.getString(R.string.money_home_send_by, weekDay.format(send))
            else -> null
        }
        FeedRow(
            { FeedTile(TileKind.TRANSFER, "") }, context.getString(R.string.money_home_from, t.from), line,
            if (t.late) colors.bad else colors.muted, MoneyFormat.amount(t.amount, hidden), colors.text, null, colors.muted, open
        )
    }

    @Composable
    private fun ArrivalRow(t: HomeArrival, hidden: Boolean, weekDay: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val line = t.expectedOn?.let {
            context.getString(if (t.overdue) R.string.money_home_expected_late else R.string.money_home_expected, weekDay.format(it))
        }
        FeedRow(
            { FeedTile(TileKind.TRANSFER, "") }, context.getString(R.string.money_home_from, t.from), line,
            if (t.overdue) colors.bad else colors.muted, MoneyFormat.amount(t.amount, hidden), colors.text, null, colors.muted, open
        )
    }

    @Composable
    private fun More(count: Int, open: Action) {
        FeedText(
            LocalContext.current.getString(R.string.money_more, count), 13.sp, LocalFeedColors.current.accent, medium = true,
            modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 6.dp)
        )
    }

    /**
     * "1042 to Dana" with the account it was written from, and under the amount when it should clear or was written.
     * Without an account the day has the line to itself. The tile says that it is a check.
     */
    @Composable
    private fun CheckRow(check: CheckFeed, hidden: Boolean, weekDay: DateTimeFormatter, shortDay: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val payee = check.payee
        val number = check.number
        val title = when {
            number != null && payee != null -> context.getString(R.string.money_check_number_to, number, payee)
            payee != null -> payee
            number != null -> context.getString(R.string.money_check_number, number)
            else -> context.getString(R.string.money_check)
        }
        val expected = check.expectedOn?.takeIf { !it.isBefore(LocalDate.now()) }
        val written = check.writtenOn
        val account = check.account
        val day = when {
            check.stale && written != null ->
                context.getString(if (account != null) R.string.money_check_since else R.string.money_check_stale, shortDay.format(written))
            expected != null ->
                if (account != null) context.getString(R.string.money_check_clears_short, shortDay.format(expected))
                else context.getString(R.string.money_check_clears, weekDay.format(expected))
            written != null -> context.getString(R.string.money_check_written, shortDay.format(written))
            else -> null
        }
        val dayColor = if (check.stale) colors.bad else colors.muted
        FeedRow(
            { FeedTile(TileKind.CHECK, "") }, title, account ?: day, if (account != null) colors.muted else dayColor,
            MoneyFormat.amount(check.amount, hidden), colors.text, day.takeIf { account != null }, dayColor, open
        )
    }

    @Composable
    private fun Cards(cards: CardsFeed, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val weekDay = DateTimeFormatter.ofPattern("EEE, MMM d")
        val shortDay = DateTimeFormatter.ofPattern("MMM d")
        val today = LocalDate.now()
        val due = cards.cards.mapNotNull { it.dueOn }.minOrNull()
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                FeedCard(open) {
                    CardTitle(TileKind.CARD, context.getString(R.string.money_cards_owed), null) {
                        if (due != null) {
                            Spacer(GlanceModifier.width(6.dp))
                            // A statement whose day has passed is still unpaid in Money.
                            if (due < today) {
                                FeedChip(
                                    R.drawable.ic_line_alert, context.getString(R.string.money_cards_past_due),
                                    colors.badBack, colors.bad, height = 26.dp
                                )
                            } else {
                                FeedChip(
                                    R.drawable.ic_line_calendar, context.getString(R.string.money_cards_next_due, shortDay.format(due)),
                                    colors.warnBack, colors.warn, height = 26.dp
                                )
                            }
                        }
                    }
                    FeedText(MoneyFormat.amount(cards.owed, hidden), 30.sp, colors.text, medium = true)
                    val month = cards.month
                    val lastMonth = cards.lastMonth
                    if (month != null && !hidden) {
                        FeedText(context.getString(R.string.money_cards_month, MoneyFormat.amount(month)), 13.sp, colors.text)
                        if (lastMonth != null) {
                            FeedText(context.getString(R.string.money_cards_last_month, MoneyFormat.amount(lastMonth)), 12.sp, colors.muted)
                        }
                    }
                    if (cards.pendingCount > 0) {
                        FeedText(
                            if (hidden) context.resources.getQuantityString(R.plurals.money_cards_pending_hidden, cards.pendingCount, cards.pendingCount)
                            else context.resources.getQuantityString(
                                R.plurals.money_cards_pending, cards.pendingCount, MoneyFormat.amount(cards.pending), cards.pendingCount
                            ),
                            12.sp, colors.muted
                        )
                    }
                }
            }
            if (cards.cards.isNotEmpty()) {
                item {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        FeedHeading(R.drawable.ic_line_card, context.getString(R.string.money_cards))
                        FeedCard { FeedRows(cards.cards) { CardRow(it, hidden, weekDay, today, open) } }
                    }
                }
            }
            item {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    FeedHeading(R.drawable.ic_line_receipt, context.getString(R.string.money_cards_recent))
                    FeedCard {
                        if (cards.recent.isEmpty()) {
                            FeedText(
                                context.getString(R.string.money_cards_nothing), 13.sp, colors.muted,
                                modifier = GlanceModifier.fillMaxWidth().clickable(open).padding(vertical = 4.dp)
                            )
                        } else {
                            FeedRows(cards.recent) { ChargeRow(it, hidden, weekDay, open) }
                        }
                        if (cards.more > 0) More(cards.more, open)
                    }
                }
            }
        }
    }

    @Composable
    private fun CardRow(card: CardFeed, hidden: Boolean, day: DateTimeFormatter, today: LocalDate, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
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
        FeedRow(
            // Each card in a color of its own, so the same card is found at a glance.
            tile = { FeedTile(TileKind.CARD, card.name, hue = TileLooks.hueOf(card.name + last4.orEmpty())) },
            title = if (last4 != null && last4 != card.name) "${card.name} \u2022\u2022$last4" else card.name,
            line = line,
            lineColor = if (due != null && due < today) colors.bad else colors.muted,
            amount = card.balance?.let { MoneyFormat.amount(it, hidden) },
            amountColor = colors.text,
            under = card.pending.takeIf { it > 0 && !hidden }?.let { context.getString(R.string.money_cards_card_pending, MoneyFormat.amount(it)) },
            underColor = colors.muted,
            open = open
        )
    }

    @Composable
    private fun ChargeRow(charge: ChargeFeed, hidden: Boolean, day: DateTimeFormatter, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val on = day.format(charge.on)
        val card = charge.card
        val where = when {
            card == null -> on
            card.all { it.isDigit() } -> "$on, \u2022\u2022$card"
            else -> "$on, $card"
        }
        val isCharge = charge.kind == ChargeKind.CHARGE
        val kind = when (charge.kind) {
            ChargeKind.PAYMENT -> TileKind.TRANSFER
            ChargeKind.REFUND -> TileKind.INCOME
            ChargeKind.CHARGE -> TileLooks.ofName(charge.label)
        }
        FeedRow(
            tile = { FeedTile(kind, charge.label) },
            title = charge.label,
            line = if (charge.pending) context.getString(R.string.money_cards_pending_row, where) else where,
            lineColor = colors.muted,
            amount = MoneyFormat.cardRow(charge.amount, isCharge, hidden),
            // Green only for money that came back; a payment is neither spending nor a gain.
            amountColor = when {
                isCharge -> colors.text
                charge.amount > 0 -> colors.good
                else -> colors.muted
            },
            under = when (charge.kind) {
                ChargeKind.PAYMENT -> context.getString(R.string.money_cards_payment)
                ChargeKind.REFUND -> context.getString(R.string.money_cards_refund)
                ChargeKind.CHARGE -> null
            },
            underColor = colors.muted,
            open = open
        )
    }

    /** A day's heading ([row] is null) or one payment of that day. */
    private class ComingEntry(val on: LocalDate, val row: HomeRow?)

    /** The payments in the order Money sent them, with a heading wherever the day changes. */
    private fun comingByDay(rows: List<HomeRow>): List<ComingEntry> {
        val out = ArrayList<ComingEntry>(rows.size * 2)
        var day: LocalDate? = null
        for (row in rows) {
            if (row.on != day) {
                day = row.on
                out += ComingEntry(row.on, null)
            }
            out += ComingEntry(row.on, row)
        }
        return out
    }

    @Composable
    private fun ComingRow(row: HomeRow, minimum: Long?, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val kind = when {
            row.transfer -> TileKind.TRANSFER
            row.amount > 0 -> TileKind.INCOME
            else -> TileLooks.ofName(row.label)
        }
        FeedRow(
            tile = { FeedTile(kind, row.label) },
            title = row.label,
            line = if (row.estimate) context.getString(R.string.money_home_estimate) else null,
            lineColor = colors.muted,
            amount = if (row.amount > 0) MoneyFormat.change(row.amount, hidden) else MoneyFormat.amount(row.amount, hidden),
            amountColor = if (row.amount > 0) colors.good else colors.text,
            // The balance after it; with amounts hidden a second row of dots says nothing.
            under = row.balance?.takeIf { !hidden }?.let { MoneyFormat.amount(it) },
            underColor = if (minimum != null && (row.balance ?: minimum) < minimum) colors.bad else colors.muted,
            open = open
        )
    }

    private fun dayTime(at: Instant): String {
        val time = at.atZone(ZoneId.systemDefault())
        return DateTimeFormatter.ofPattern("MMM d").format(time) + ", " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(time)
    }

    @Composable
    private fun Portfolio(portfolio: PortfolioFeed, dayLabel: String, hidden: Boolean, open: Action) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            item {
                FeedCard(open) {
                    CardTitle(TileKind.INVESTING, context.getString(R.string.money_portfolio), null)
                    FeedText(MoneyFormat.amount(portfolio.value, hidden), 30.sp, colors.text, medium = true)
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
            if (portfolio.positions.isNotEmpty() || portfolio.more > 0) {
                item {
                    FeedCard {
                        FeedRows(portfolio.positions) { PositionRow(it, hidden, open) }
                        if (portfolio.more > 0) More(portfolio.more, open)
                    }
                }
            }
        }
    }

    @Composable
    private fun PositionRow(position: PositionFeed, hidden: Boolean, open: Action) {
        val colors = LocalFeedColors.current
        val ticker = position.ticker
        FeedRow(
            tile = { FeedTile(null, ticker ?: position.name) },
            title = ticker ?: position.name,
            line = position.name.takeIf { ticker != null && it != ticker },
            lineColor = colors.muted,
            amount = MoneyFormat.amount(position.value, hidden),
            amountColor = colors.text,
            under = position.dayPct?.let(MoneyFormat::percent),
            underColor = position.dayPct?.let { changeColor(it) } ?: colors.muted,
            open = open
        )
    }

    private fun changeText(amount: Long, pct: Double?, hidden: Boolean): String = when {
        // With amounts hidden the percentage still says how it is going.
        hidden -> pct?.let(MoneyFormat::percent) ?: MoneyFormat.HIDDEN
        pct == null -> MoneyFormat.change(amount)
        else -> "${MoneyFormat.change(amount)} (${MoneyFormat.percent(pct)})"
    }

    /**
     * The trend as a white mask that the widget tints; by day, so gaps keep their width. [floor] is drawn as a
     * dashed line and kept in view: for checking, how close the balance comes to its minimum. [mark] gets a dot:
     * the day of the lowest point.
     */
    private fun sparkline(points: List<Pair<LocalDate, Long>>, floor: Long? = null, mark: LocalDate? = null): Bitmap {
        val bitmap = Bitmap.createBitmap(SPARK_W, SPARK_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val first = points.first().first.toEpochDay()
        val span = (points.last().first.toEpochDay() - first).coerceAtLeast(1).toFloat()
        val low = minOf(points.minOf { it.second }, floor ?: Long.MAX_VALUE)
        val range = (maxOf(points.maxOf { it.second }, floor ?: Long.MIN_VALUE) - low).toFloat()
        val pad = 8f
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
        points.firstOrNull { it.first == mark }?.let {
            canvas.drawCircle(x(it), y(it.second), 7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        }
        return bitmap
    }

    private companion object {
        // Small on purpose: the picture travels inside the widget update (see RowBudget).
        const val SPARK_W = 480
        const val SPARK_H = 96

        /** From this width on, a tab has room for its icon beside its word. */
        const val WIDE_TABS_DP = 372
    }
}

class MoneyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoneyWidget()

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        FeedWidgetWorker.schedule(context)
    }

    // The tabs and rows are laid out for the width the launcher reports, so a resize is drawn again.
    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        FeedWidgets.requestRedraw(context, FeedKind.MONEY)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        FeedWidgetWorker.cancelIfUnused(context)
    }
}
