package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.state.updateAppWidgetState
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baer.hado.R
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.feed.FeedAddress
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.material3.ColorProviders as M3ColorProviders

/** State shared by the People and Money widgets. Their data is in [FeedStore]; the stamp only asks for a redraw. */
internal object FeedWidgetKeys {
    val RENDER_STAMP_KEY = longPreferencesKey("feed_render_stamp")
    val MONEY_VIEW_KEY = stringPreferencesKey("money_view")
    /** Set by the refresh button, see [RefreshSpinner]. */
    val REFRESHING_UNTIL_KEY = longPreferencesKey("feed_refreshing_until")
}

private val publishLock = Mutex()

/** Draws [id] from the saved data at once, then lets Glance's session take over (see [TodoWidget.publish]). */
internal suspend fun publishFeedWidget(widget: GlanceAppWidget, context: Context, id: GlanceId) {
    try {
        // One at a time: a tap, a finished read and a resize can ask at the same moment, and two draws of one
        // widget at once do not get along.
        publishLock.withLock {
            updateAppWidgetState(context, id) { it[FeedWidgetKeys.RENDER_STAMP_KEY] = System.currentTimeMillis() }
            val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
            val manager = AppWidgetManager.getInstance(context)
            manager.updateAppWidget(appWidgetId, widget.compose(context, id, manager.getAppWidgetOptions(appWidgetId)))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("HAdo", "Direct widget render failed", e)
    }
    widget.update(context, id)
}

/** How much larger or smaller than usual a widget's text is drawn: the person's text size choice. */
internal val LocalFeedScale = androidx.compose.runtime.compositionLocalOf { 1f }

/**
 * The app's theme setting applied to a widget: follows the system, or the wallpaper's scheme for a forced mode.
 * [kind] brings that widget's own text size and background choice with it.
 */
@Composable
internal fun FeedWidgetTheme(kind: FeedKind? = null, content: @Composable () -> Unit) {
    // Saved settings and answers are not Compose state. Reading the widget's state here ties this to the render
    // stamp: without it a running session skips this and sends its old content over a fresh draw.
    currentState<Preferences>()
    val context = LocalContext.current
    val mode = AppPreferencesManager.loadThemeMode(context)
    val day = dynamicLightColorScheme(context)
    val night = dynamicDarkColorScheme(context)
    val forcedDark = if (mode == ThemeMode.SYSTEM) null else AppPreferencesManager.isDarkTheme(context)
    val forced: ColorScheme? = when (forcedDark) {
        null -> null
        true -> night
        false -> day
    }
    val store = FeedStore(context)
    val (background, scale) = when (kind) {
        FeedKind.PEOPLE -> store.peopleLook.let { it.background to it.textSize.scale }
        FeedKind.MONEY -> store.moneyLook.let { it.background to it.textSize.scale }
        null -> 1f to 1f
    }
    CompositionLocalProvider(
        LocalFeedColors provides FeedColors.from(day, night, forcedDark, background),
        LocalFeedScale provides scale
    ) {
        if (forced == null) GlanceTheme(content = content)
        else GlanceTheme(colors = M3ColorProviders(forced, forced), content = content)
    }
}

/** Green for a gain, in the shade that reads on the theme's surface. A loss uses the theme's error color. */
@Composable
internal fun changeColor(amount: Double): ColorProvider {
    if (amount < 0) return GlanceTheme.colors.error
    if (amount == 0.0) return GlanceTheme.colors.onSurfaceVariant
    currentState<Preferences>()
    val context = LocalContext.current
    val light = Color(0xFF1B6E33)
    val dark = Color(0xFF7FDA95)
    return when (AppPreferencesManager.loadThemeMode(context)) {
        ThemeMode.SYSTEM -> DayNightColorProvider(day = light, night = dark)
        else -> ColorProvider(if (AppPreferencesManager.isDarkTheme(context)) dark else light)
    }
}

/**
 * How wide the launcher says the widget is, in dp; 0 when it does not say. Read when the widget is drawn: a
 * resize shows at the next draw, which [FeedWidgetResize] asks for.
 */
@Composable
internal fun feedWidgetWidthDp(): Int {
    val context = LocalContext.current
    val id = LocalGlanceId.current
    return try {
        AppWidgetManager.getInstance(context)
            .getAppWidgetOptions(GlanceAppWidgetManager(context).getAppWidgetId(id))
            .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
    } catch (e: Exception) {
        0
    }
}

@Composable
internal fun FeedWidgetFrame(content: @Composable () -> Unit) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(LocalFeedColors.current.frame)
            .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            .padding(14.dp)
    ) { content() }
}

@Composable
internal fun FeedText(
    text: String,
    size: TextUnit,
    color: ColorProvider,
    medium: Boolean = false,
    maxLines: Int = 1,
    align: TextAlign? = null,
    modifier: GlanceModifier = GlanceModifier
) = Text(
    text = text,
    style = TextStyle(
        fontWeight = if (medium) FontWeight.Medium else FontWeight.Normal,
        fontSize = (size.value * LocalFeedScale.current).sp,
        color = color,
        textAlign = align
    ),
    maxLines = maxLines,
    modifier = modifier
)

/** Logo, title with a line under it, then [buttons]. */
@Composable
internal fun FeedHeader(
    title: String, line: String?, open: Action, @androidx.annotation.DrawableRes logo: Int, buttons: @Composable () -> Unit
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.defaultWeight().clickable(open),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The app's own logo, in its own colors.
            Image(
                provider = ImageProvider(logo),
                contentDescription = null,
                modifier = GlanceModifier.size(28.dp)
            )
            Spacer(GlanceModifier.width(8.dp))
            Column {
                FeedText(title, 18.sp, GlanceTheme.colors.onSurface, medium = true)
                if (line != null) FeedText(line, 12.sp, GlanceTheme.colors.onSurfaceVariant)
            }
        }
        buttons()
    }
}

@Composable
internal fun FeedIconButton(@DrawableRes icon: Int, @StringRes description: Int, action: Action, size: Dp = 36.dp) {
    Box(
        modifier = GlanceModifier.size(size).cornerRadius(size / 2).clickable(action),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = LocalContext.current.getString(description),
            modifier = GlanceModifier.size(size * 0.56f),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant)
        )
    }
}

/** The refresh button, or the turning circle while the read it started is under way. */
@Composable
internal fun FeedRefreshButton() {
    if (RefreshSpinner.isOn(currentState<Preferences>(), FeedWidgetKeys.REFRESHING_UNTIL_KEY)) RefreshSpinnerBox(36.dp)
    else FeedIconButton(R.drawable.ic_line_refresh, R.string.cd_refresh, actionRunCallback<RefreshFeedsAction>())
}

/** Shown in place of data: what is missing, and a tap that leads to the fix. */
@Composable
internal fun FeedMessage(text: String, button: String?, action: Action) {
    Column(
        modifier = GlanceModifier.fillMaxSize().clickable(action),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FeedText(text, 14.sp, GlanceTheme.colors.onSurfaceVariant, maxLines = 4, align = TextAlign.Center)
        if (button != null) {
            Spacer(GlanceModifier.height(10.dp))
            Box(
                modifier = GlanceModifier
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(18.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                FeedText(button, 14.sp, GlanceTheme.colors.onPrimaryContainer, medium = true)
            }
        }
    }
}

/** The message for a feed with nothing saved to show. */
@Composable
internal fun FeedProblem(kind: FeedKind, status: FeedStatus, appName: String) {
    val context = LocalContext.current
    val setUp = actionStartActivity(FeedSettingsActivity.intent(context, kind))
    when (status) {
        FeedStatus.NOT_SET_UP ->
            FeedMessage(context.getString(R.string.feed_not_set_up, appName), context.getString(R.string.feed_set_up), setUp)
        FeedStatus.BAD_TOKEN ->
            FeedMessage(context.getString(R.string.feed_bad_token, appName), context.getString(R.string.feed_open_settings), setUp)
        FeedStatus.NO_FEED ->
            FeedMessage(context.getString(R.string.feed_no_feed, appName), context.getString(R.string.feed_open_settings), setUp)
        FeedStatus.UNREACHABLE ->
            FeedMessage(context.getString(R.string.feed_unreachable, appName), context.getString(R.string.cd_refresh), actionRunCallback<RefreshFeedsAction>())
        FeedStatus.OK ->
            FeedMessage(context.getString(R.string.widget_loading), null, actionRunCallback<RefreshFeedsAction>())
    }
}

/** Opens a page of the web app. [address] is the saved https address; [path] is fixed or a checked id. */
internal fun openPage(address: String, path: String): Action = actionStartActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse(FeedAddress.page(address, path))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

/** The day of the last good read. */
internal fun fetchDay(store: FeedStore, kind: FeedKind): LocalDate? = store.fetchedAt(kind).takeIf { it > 0 }
    ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

/**
 * "Updated Dec 24, 8:15 AM", or "Can't update, from Dec 24, 8:15 AM" when the last read failed. Always with the
 * day: a widget drawn before midnight is still on the screen the next morning.
 */
internal fun updatedLine(context: Context, store: FeedStore, kind: FeedKind): String? {
    val at = store.fetchedAt(kind).takeIf { it > 0 } ?: return null
    return context.getString(
        if (store.status(kind) == FeedStatus.OK) R.string.feed_updated else R.string.feed_stale, feedTimeText(at)
    )
}

/** "Dec 24, 8:15 AM" for a moment in time, the way every widget's header writes it. */
internal fun feedTimeText(at: Long): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("MMM d").format(time) + ", " +
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(time)
}
