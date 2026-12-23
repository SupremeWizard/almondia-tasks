package com.baer.hado

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.SizeF
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.baer.hado.almondia.Person
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.baer.hado.ui.MainActivity
import com.baer.hado.widget.ItemEditorActivity
import com.baer.hado.widget.ListIconManager
import com.baer.hado.widget.TodoWidget
import com.baer.hado.widget.TodoWidgetKeys
import com.baer.hado.widget.TodoWidgetReceiver
import com.baer.hado.widget.WidgetListData
import com.baer.hado.widget.WidgetSettings
import com.baer.hado.widget.WidgetSettingsActivity
import com.baer.hado.widget.WidgetSettingsManager
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/**
 * Not a real test: captures screenshots of the app's screens in demo mode (no server) for a visual
 * check before release. Each screen is its own test, and a problem is logged instead of failing.
 * Run by the "screenshots" CI job; images land in /sdcard/Download/almond5-shots.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ScreenshotTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val gson = Gson()

    @Before
    fun setUp() {
        safely("setUp") {
            TokenManager(context).isDemoMode = true
            seedDemoData(context)
            device.wakeUp()
            shell("wm dismiss-keyguard")
        }
    }

    // --- Home and settings ---

    @Test
    fun t01_homeLight() = mainActivityShot("01_home_light", ThemeMode.LIGHT) { }

    @Test
    fun t02_homeDark() = mainActivityShot("02_home_dark", ThemeMode.DARK) { }

    @Test
    fun t03_settingsLight() = mainActivityShot("03_settings_light", ThemeMode.LIGHT) { openSettings() }

    @Test
    fun t04_settingsLightScrolled() = mainActivityShot("04_settings_light_scrolled", ThemeMode.LIGHT) {
        openSettings()
        scrollDown(1)
    }

    @Test
    fun t05_settingsLightBottom() = mainActivityShot("05_settings_light_bottom", ThemeMode.LIGHT) {
        openSettings()
        scrollDown(4)
    }

    @Test
    fun t06_settingsDark() = mainActivityShot("06_settings_dark", ThemeMode.DARK) { openSettings() }

    @Test
    fun t07_settingsDarkScrolled() = mainActivityShot("07_settings_dark_scrolled", ThemeMode.DARK) {
        openSettings()
        scrollDown(1)
    }

    // --- Item editor ---

    @Test
    fun t10_editorAddLight() = editorShot("10_editor_add_light", ThemeMode.LIGHT, edit = false) { }

    @Test
    fun t11_editorAddDark() = editorShot("11_editor_add_dark", ThemeMode.DARK, edit = false) { }

    @Test
    fun t12_editorEditDark() = editorShot("12_editor_edit_dark", ThemeMode.DARK, edit = true) { }

    @Test
    fun t13_editorEditLight() = editorShot("13_editor_edit_light", ThemeMode.LIGHT, edit = true) { }

    @Test
    fun t14_editorEditLightDetails() = editorShot("14_editor_edit_light_details", ThemeMode.LIGHT, edit = true) {
        openDetails()
    }

    @Test
    fun t15_editorEditDarkDetails() = editorShot("15_editor_edit_dark_details", ThemeMode.DARK, edit = true) {
        openDetails()
    }

    // --- Home screen widget and its settings ---

    @Test
    fun t20_widgetAgendaLight() = widgetShot("20_widget_agenda_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA)

    @Test
    fun t21_widgetAgendaDark() = widgetShot("21_widget_agenda_dark", ThemeMode.DARK, WidgetSettings.Layout.AGENDA)

    @Test
    fun t22_widgetByListLight() = widgetShot("22_widget_bylist_light", ThemeMode.LIGHT, WidgetSettings.Layout.BY_LIST)

    @Test
    fun t23_widgetByListDark() = widgetShot("23_widget_bylist_dark", ThemeMode.DARK, WidgetSettings.Layout.BY_LIST)

    @Test
    fun t28_widgetNoTitleLight() =
        widgetShot("28_widget_notitle_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA, showTitle = false)

    @Test
    fun t29_widgetNoTitleDark() =
        widgetShot("29_widget_notitle_dark", ThemeMode.DARK, WidgetSettings.Layout.AGENDA, showTitle = false)

    // --- Row elements in a custom order ---

    @Test
    fun t30_widgetCustomOrderLight() = widgetShot(
        "30_widget_custom_order_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
        rowOrder = listOf(
            WidgetSettings.RowElement.CATEGORY_ICON, WidgetSettings.RowElement.TITLE,
            WidgetSettings.RowElement.HIGH_LABEL, WidgetSettings.RowElement.DUE, WidgetSettings.RowElement.CHECKBOX
        )
    )

    @Test
    fun t31_widgetCustomOrderDark() = widgetShot(
        "31_widget_custom_order_dark", ThemeMode.DARK, WidgetSettings.Layout.BY_LIST,
        rowOrder = listOf(
            WidgetSettings.RowElement.DUE, WidgetSettings.RowElement.CHECKBOX, WidgetSettings.RowElement.HIGH_LABEL,
            WidgetSettings.RowElement.CATEGORY_ICON, WidgetSettings.RowElement.TITLE
        )
    )

    @Test
    fun t32_widgetSettingsRowOrderLight() =
        widgetSettingsShot("32_widget_settings_row_order_light", ThemeMode.LIGHT, scrolls = 0, scrollToText = ROW_ORDER_RESET)

    @Test
    fun t33_widgetSettingsRowOrderDark() =
        widgetSettingsShot("33_widget_settings_row_order_dark", ThemeMode.DARK, scrolls = 0, scrollToText = ROW_ORDER_RESET)

    /**
     * End to end: move the checkbox to the end with the arrows, save with the check mark, then read the saved
     * order back and draw the widget with it. The result is logged as "rowOrder e2e".
     */
    @Test
    fun t34_rowOrderChangedInSettingsReachesTheWidget() = safely("34_row_order_e2e") {
        AppPreferencesManager.saveThemeMode(context, ThemeMode.LIGHT)
        val appWidgetId = boundWidgetId ?: if (bindAttempted) FAKE_WIDGET_ID else {
            try { bindWidget() } catch (t: Throwable) { Log.w(TAG, "bind failed", t); FAKE_WIDGET_ID }
        }
        saveWidgetSettings(appWidgetId, WidgetSettings.Layout.AGENDA)
        val intent = Intent(context, WidgetSettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        withActivity(intent) {
            settle()
            scrollToText(ROW_ORDER_RESET)
            // Bring the first row back into view when Reset order ended up near the top of the screen.
            var back = 0
            while (device.wait(Until.hasObject(By.desc("Move Checkbox down")), 1500) != true && back < 6) {
                swipeContent(down = false)
                back++
            }
            repeat(4) {
                val down = device.wait(Until.findObject(By.desc("Move Checkbox down")), 4000)
                    ?: error("Move Checkbox down not found")
                down.click()
                device.waitForIdle(1500)
                Thread.sleep(800)
            }
            settle()
            capture("34_widget_settings_row_order_moved_light")
            val save = device.findObject(By.desc(context.getString(com.baer.hado.R.string.cd_save)))
                ?: error("Save button not found")
            save.click()
            Thread.sleep(2500)
        }
        val saved = WidgetSettingsManager.load(context, appWidgetId).rowOrder
        val expected = listOf(
            WidgetSettings.RowElement.CATEGORY_ICON, WidgetSettings.RowElement.HIGH_LABEL,
            WidgetSettings.RowElement.TITLE, WidgetSettings.RowElement.DUE, WidgetSettings.RowElement.CHECKBOX
        )
        Log.i(TAG, "rowOrder e2e: saved=$saved expected=$expected " + if (saved == expected) "PASS" else "FAIL")
        widgetShot("35_widget_after_settings_change_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA, rowOrder = saved)
    }

    // --- A widget as full as a real household's: about 115 open items on 11 lists ---

    @Test
    fun t40_widgetLargeListsLight() = widgetShot(
        "40_widget_large_lists_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
        listsOverride = largeLists(),
        afterCapture = { tapFirstLargeItem("41_editor_from_large_widget_light") }
    )

    @Test
    fun t42_widgetLargeListsByListDark() = widgetShot(
        "42_widget_large_lists_bylist_dark", ThemeMode.DARK, WidgetSettings.Layout.BY_LIST,
        listsOverride = largeLists()
    )

    /** Three times that, about 350 items: how much room is left before a widget update gets too large. */
    @Test
    fun t44_widgetVeryLargeListsLight() = widgetShot(
        "44_widget_very_large_lists_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
        listsOverride = largeLists(scale = 3)
    )

    /**
     * The safety net: with the size model switched off (150 items allowed), publish() has to notice the
     * oversized update itself, redraw with fewer rows and remember the limit.
     */
    @Test
    fun t46_oversizedUpdateIsRedrawnSmaller() = safely("46_safety_net") {
        com.baer.hado.widget.RowBudget.modelItemsForTests = 150
        try {
            widgetShot(
                "46_widget_safety_net_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
                listsOverride = largeLists(),
                afterCapture = {
                    val id = boundWidgetId
                    val limit = if (id == null) null else runBlocking {
                        val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(id)
                        androidx.glance.appwidget.state.getAppWidgetState(
                            context, androidx.glance.state.PreferencesGlanceStateDefinition, glanceId
                        )[TodoWidgetKeys.ROW_LIMIT_KEY]
                    }
                    Log.i(TAG, "safety net: remembered limit=$limit " + if (limit != null && limit in 10..149) "PASS" else "FAIL")
                }
            )
        } finally {
            com.baer.hado.widget.RowBudget.modelItemsForTests = null
        }
    }

    /**
     * Taps the checkbox of the ladder item on the widget. It has to complete the item and must not open the
     * editor, although the whole row is tappable around it.
     */
    @Test
    fun t48_checkboxTapCompletesWithoutOpeningTheItem() = widgetShot(
        "48_widget_before_checkbox_tap_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
        afterCapture = { widgetView ->
            val store = LocalTodoStore(context)
            val home = store.getLists().first { it.attributes.friendlyName == HOME_LIST }.entityId
            fun ladder() = store.getItems(home).first { it.summary == LADDER_SUMMARY }
            // The row is looked up in the widget's own views: the app's main screen behind it lists the same item.
            var titleBox: android.graphics.Rect? = null
            var widgetLeft = 0
            instrumentation.runOnMainSync {
                titleBox = findText(widgetView, LADDER_SUMMARY)
                val at = IntArray(2)
                widgetView.getLocationOnScreen(at)
                widgetLeft = at[0]
            }
            val box = titleBox
            if (box == null) {
                Log.i(TAG, "checkbox tap: ladder row not on the widget FAIL")
            } else {
                val density = context.resources.displayMetrics.density
                // Checkbox first (default order): 14 dp widget padding, then the middle of its 36 dp box.
                val x = widgetLeft + ((14 + 18) * density).toInt()
                val before = ladder().isCompleted
                val openBefore = store.getItems(home).count { !it.isCompleted }
                val delivered = device.click(x, box.centerY())
                Thread.sleep(3500)
                val after = ladder().isCompleted
                val openAfter = store.getItems(home).count { !it.isCompleted }
                Log.i(TAG, "checkbox tap details: title=$box widgetLeft=$widgetLeft delivered=$delivered open items $openBefore -> $openAfter")
                val top = device.executeShellCommand("dumpsys activity activities")
                    .lineSequence().firstOrNull { it.contains("ResumedActivity") }.orEmpty()
                val editorOpen = top.contains("ItemEditorActivity")
                settle()
                capture("49_widget_after_checkbox_tap_light")
                Log.i(
                    TAG,
                    "checkbox tap: at ($x, ${box.centerY()}) completed $before -> $after, editor opened=$editorOpen " +
                        if (!before && after && !editorOpen) "PASS" else "FAIL"
                )
                store.updateItemStatus(home, ladder().uid, completed = false)
            }
        }
    )

    /**
     * Not a screenshot: logs how many bytes one widget update takes for different item counts and settings.
     * Android delivers an update to the launcher in one message of at most about 500 KB.
     */
    @Test
    fun t50_widgetUpdateSizes() = safely("50_update_sizes") {
        AppPreferencesManager.saveThemeMode(context, ThemeMode.LIGHT)
        val base = WidgetSettings(layout = WidgetSettings.Layout.AGENDA, assignedFilter = "ANYONE", mePersonId = "person.amit")
        val cases = listOf(
            "agenda" to base,
            "bylist" to base.copy(layout = WidgetSettings.Layout.BY_LIST),
            "agenda_no_icons" to base.copy(showListIcons = false),
            "agenda_row_toggles" to base.copy(checkboxOnly = false),
            "agenda_description" to base.copy(showDescription = true),
            "agenda_compact" to base.copy(compactMode = true)
        )
        val all = largeLists(scale = 3)
        val limit = com.baer.hado.widget.RowBudget.SHRINK_ABOVE_BYTES
        for ((label, settings) in cases) {
            for (count in listOf(0, 20, 60, 117, 351)) {
                val bytes = updateSize(settings, takeItems(all, count))
                Log.i(TAG, "update size $label items=$count: $bytes bytes " + if (bytes in 1..limit) "PASS" else "FAIL")
            }
        }
        // Without the item limit, to see what a row costs now.
        com.baer.hado.widget.RowBudget.modelItemsForTests = 150
        try {
            for ((label, settings) in cases.take(4)) {
                val bytes = updateSize(settings, takeItems(all, 117))
                Log.i(TAG, "update size unlimited $label items=117: $bytes bytes")
            }
        } finally {
            com.baer.hado.widget.RowBudget.modelItemsForTests = null
        }
    }

    /** The first [count] items of [lists], keeping the lists' order. */
    private fun takeItems(lists: List<WidgetListData>, count: Int): List<WidgetListData> {
        var left = count
        return lists.map { list ->
            val kept = list.items.take(left)
            left -= kept.size
            list.copy(items = kept)
        }
    }

    /** Parcel size in bytes of the widget drawn with [settings] and [lists], or -1 when it could not be drawn. */
    private fun updateSize(settings: WidgetSettings, lists: List<WidgetListData>): Int = try {
        val state = mutablePreferencesOf(
            TodoWidgetKeys.ALL_LISTS_KEY to gson.toJson(lists),
            TodoWidgetKeys.SETTINGS_JSON_KEY to gson.toJson(settings),
            TodoWidgetKeys.APP_WIDGET_ID_KEY to FAKE_WIDGET_ID.toString(),
            TodoWidgetKeys.SERVER_REMOVED_KEY to false,
            TodoWidgetKeys.RENDER_STAMP_KEY to System.currentTimeMillis()
        )
        val views = runBlocking {
            TodoWidget().compose(
                context, options = widgetOptions(),
                size = DpSize(WIDGET_WIDTH_DP.dp, WIDGET_HEIGHT_DP.dp), state = state
            )
        }
        val parcel = android.os.Parcel.obtain()
        try {
            views.writeToParcel(parcel, 0)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    } catch (t: Throwable) {
        Log.w(TAG, "updateSize failed", t)
        -1
    }

    @Test
    fun t24_widgetSettingsLight() = widgetSettingsShot("24_widget_settings_light", ThemeMode.LIGHT, scrolls = 0)

    @Test
    fun t25_widgetSettingsLightScrolled() =
        widgetSettingsShot("25_widget_settings_light_scrolled", ThemeMode.LIGHT, scrolls = 1)

    @Test
    fun t26_widgetSettingsDark() = widgetSettingsShot("26_widget_settings_dark", ThemeMode.DARK, scrolls = 0)

    @Test
    fun t27_widgetSettingsDarkScrolled() =
        widgetSettingsShot("27_widget_settings_dark_scrolled", ThemeMode.DARK, scrolls = 1)

    // --- Helpers ---

    private fun mainActivityShot(name: String, mode: ThemeMode, steps: () -> Unit) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        withActivity(intent) {
            settle()
            steps()
            settle()
            capture(name)
        }
    }

    private fun editorShot(name: String, mode: ThemeMode, edit: Boolean, steps: () -> Unit) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        val store = LocalTodoStore(context)
        val lists = store.getLists()
        val home = lists.first { it.attributes.friendlyName == HOME_LIST }
        val candidates = lists.take(2).map {
            mapOf(
                "entity_id" to it.entityId,
                "name" to (it.attributes.friendlyName ?: it.entityId),
                "supported_features" to LocalTodoStore.ALL_FEATURES
            )
        }
        val intent = Intent(context, ItemEditorActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(ItemEditorActivity.EXTRA_MODE, if (edit) ItemEditorActivity.MODE_EDIT else ItemEditorActivity.MODE_ADD)
            .putExtra(ItemEditorActivity.EXTRA_ENTITY_ID, home.entityId)
            .putExtra(ItemEditorActivity.EXTRA_LIST_NAME, HOME_LIST)
            .putExtra(ItemEditorActivity.EXTRA_SUPPORTED_FEATURES, LocalTodoStore.ALL_FEATURES)
            .putExtra(ItemEditorActivity.EXTRA_CANDIDATE_LISTS, gson.toJson(candidates))
        if (edit) {
            val item = store.getItems(home.entityId).first { it.summary == LADDER_SUMMARY }
            intent.putExtra(ItemEditorActivity.EXTRA_ITEM_JSON, gson.toJson(item))
        }
        withActivity(intent) {
            settle()
            steps()
            settle()
            capture(name)
        }
    }

    private fun widgetSettingsShot(name: String, mode: ThemeMode, scrolls: Int, scrollToText: String? = null) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        // The settings screen only needs an id; a fake one still shows it when binding is not possible.
        val appWidgetId = boundWidgetId ?: if (bindAttempted) FAKE_WIDGET_ID else {
            try { bindWidget() } catch (t: Throwable) { Log.w(TAG, "bind failed", t); FAKE_WIDGET_ID }
        }
        saveWidgetSettings(appWidgetId, WidgetSettings.Layout.AGENDA)
        val intent = Intent(context, WidgetSettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        withActivity(intent) {
            settle()
            scrollDown(scrolls)
            if (scrollToText != null) scrollToText(scrollToText)
            settle()
            capture(name)
        }
    }

    /**
     * Scrolls down in small steps until [text] is on screen, then back up if it was passed. Swipes stay in the
     * middle of the screen: a swipe that starts at the bottom edge is the system's "go home" gesture. The
     * accessibility tree can lag behind the screen, so each step waits for the text.
     */
    private fun scrollToText(text: String) {
        fun visible(): Boolean {
            device.waitForIdle(1500)
            return device.wait(Until.hasObject(By.text(text)), 1200) == true
        }
        for (down in listOf(true, false)) {
            var tries = 0
            while (tries < 24) {
                if (visible()) {
                    Log.i(TAG, "scrollToText($text): found after $tries steps, down=$down")
                    return
                }
                swipeContent(down)
                tries++
            }
            Log.i(TAG, "scrollToText($text): not found after $tries steps, down=$down")
        }
        error("\"$text\" not found after scrolling")
    }

    /** One short swipe in the middle of the screen; [down] moves the content toward its end. */
    private fun swipeContent(down: Boolean) {
        val x = device.displayWidth / 2
        val from = (device.displayHeight * 0.66).toInt()
        val to = (device.displayHeight * 0.46).toInt()
        if (down) device.swipe(x, from, x, to, 80) else device.swipe(x, to, x, from, 80)
        Thread.sleep(500)
    }

    /**
     * Renders the real TodoWidget (Glance) with demo lists through Glance's own compose(), the same call
     * TodoWidget.publish() uses, then applies the RemoteViews at 360x480dp in a window over the main screen.
     * A bound widget is tried first; when binding is not allowed, a detached render with the same state is used.
     */
    private fun widgetShot(
        name: String,
        mode: ThemeMode,
        layout: WidgetSettings.Layout,
        showTitle: Boolean = true,
        rowOrder: List<WidgetSettings.RowElement> = WidgetSettings.RowElement.DEFAULT_ORDER,
        listsOverride: List<WidgetListData>? = null,
        keepRowLimit: Boolean = false,
        afterCapture: ((android.view.View) -> Unit)? = null
    ) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        val appWidgetId = boundWidgetId ?: if (bindAttempted) null else {
            try { bindWidget() } catch (t: Throwable) { Log.w(TAG, "bind failed, rendering detached", t); null }
        }
        val settings = saveWidgetSettings(appWidgetId ?: FAKE_WIDGET_ID, layout, showTitle, rowOrder)

        val store = LocalTodoStore(context)
        val lists = listsOverride ?: store.getLists().map { list ->
            val resolved = ListIconManager.resolveIcon(context, list.entityId)
            WidgetListData(
                entityId = list.entityId,
                name = list.attributes.friendlyName ?: list.entityId,
                items = store.getItems(list.entityId),
                iconType = resolved?.type?.name?.lowercase(),
                iconValue = resolved?.value,
                supportedFeatures = list.attributes.supportedFeatures
            )
        }
        val listsJson = gson.toJson(lists)
        val settingsJson = gson.toJson(settings.copy(accountId = null))
        val idText = (appWidgetId ?: FAKE_WIDGET_ID).toString()

        val density = context.resources.displayMetrics.density
        val w = (WIDGET_WIDTH_DP * density).toInt()
        val h = (WIDGET_HEIGHT_DP * density).toInt()
        val options = widgetOptions()

        val size = DpSize(WIDGET_WIDTH_DP.dp, WIDGET_HEIGHT_DP.dp)
        // Bound: Glance state + publish(), shown by a real AppWidgetHostView (list rows come from Glance's
        // RemoteViewsService). Not bound: Glance compose() with the same state; its list stays empty because
        // a collection adapter needs a host view with a bound id.
        val detachedViews: RemoteViews? = runBlocking {
            if (appWidgetId != null) {
                val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[TodoWidgetKeys.ALL_LISTS_KEY] = listsJson
                    prefs[TodoWidgetKeys.SETTINGS_JSON_KEY] = settingsJson
                    prefs[TodoWidgetKeys.APP_WIDGET_ID_KEY] = idText
                    prefs[TodoWidgetKeys.SERVER_REMOVED_KEY] = false
                    prefs[TodoWidgetKeys.RENDER_STAMP_KEY] = System.currentTimeMillis()
                    if (!keepRowLimit) prefs.remove(TodoWidgetKeys.ROW_LIMIT_KEY)
                }
                TodoWidget().publish(context, glanceId)
                null
            } else {
                val state = mutablePreferencesOf(
                    TodoWidgetKeys.ALL_LISTS_KEY to listsJson,
                    TodoWidgetKeys.SETTINGS_JSON_KEY to settingsJson,
                    TodoWidgetKeys.APP_WIDGET_ID_KEY to idText,
                    TodoWidgetKeys.SERVER_REMOVED_KEY to false,
                    TodoWidgetKeys.RENDER_STAMP_KEY to System.currentTimeMillis()
                )
                TodoWidget().compose(context, options = options, size = size, state = state)
            }
        }
        if (appWidgetId != null) Thread.sleep(2000)

        // Attached to a real window (over the app's main screen) so list rows and rounded corners render
        // as on a launcher.
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        withActivity(intent) { activity ->
            settle()
            var failure: Throwable? = null
            var hosted: android.view.View? = null
            instrumentation.runOnMainSync {
                try {
                    val container = FrameLayout(activity).apply {
                        // A plain mid-tone "wallpaper" so both light and dark widgets stand out.
                        setBackgroundColor(Color.rgb(0x5B, 0x6B, 0x7A))
                        isClickable = true
                    }
                    val widgetView = if (detachedViews != null) {
                        detachedViews.apply(activity, container)
                    } else {
                        val manager = AppWidgetManager.getInstance(context)
                        widgetHost!!.createView(activity, appWidgetId!!, manager.getAppWidgetInfo(appWidgetId))
                    }
                    container.addView(widgetView, FrameLayout.LayoutParams(w, h, Gravity.CENTER))
                    hosted = widgetView
                    activity.addContentView(
                        container,
                        ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    )
                } catch (t: Throwable) {
                    failure = t
                }
            }
            failure?.let { throw it }
            settle()
            Thread.sleep(2000)
            capture(name)
            instrumentation.runOnMainSync {
                val root = activity.findViewById<ViewGroup>(android.R.id.content)
                val tree = dumpTree(root.getChildAt(root.childCount - 1), 0)
                Log.i(TAG, "$name view tree:\n" + tree)
                // One line that says whether the widget drew its list or fell back to Glance's error view.
                val rows = Regex("adapterCount=(\\d+)").find(tree)?.groupValues?.get(1)
                val failed = tree.contains("Can't show content")
                Log.i(TAG, "widget render $name: rows=$rows errorView=$failed " + if (rows != null && !failed) "PASS" else "FAIL")
            }
            hosted?.let { afterCapture?.invoke(it) }
        }
    }

    /** Taps the first item of [largeLists] on the widget and captures what opens (the item editor). */
    private fun tapFirstLargeItem(name: String) {
        val title = device.wait(Until.findObject(By.textStartsWith(LARGE_FIRST_TITLE)), 4000)
        if (title == null) {
            Log.i(TAG, "widget tap $name: title not on screen FAIL")
            return
        }
        title.click()
        val opened = device.wait(Until.hasObject(By.textContains(LARGE_FIRST_NOTE_MARK)), 8000) == true
        settle()
        capture(name)
        Log.i(TAG, "widget tap $name: editor shows the tapped item's notes=$opened " + if (opened) "PASS" else "CHECK SCREENSHOT")
        device.pressBack()
        Thread.sleep(800)
    }

    /**
     * Lists shaped like a busy real setup: 11 lists, about 115 open items, most with a due date, long notes
     * on some, every fifth high priority. Built in memory; the widget only reads its state.
     */
    private fun largeLists(scale: Int = 1): List<WidgetListData> {
        val today = LocalDate.now()
        val note = ("Tell Claude when you are at your desk. Claude opens the page in its browser and sends the " +
            "sign-in card, then finishes the remaining steps and writes the result into the docs. ").repeat(8)
        val shape = listOf(
            "Home" to 7, "Home Lab" to 21, "Personal" to 2, "Finance" to 8, "Microsoft" to 2, "People" to 28,
            "Crystal parking" to 37, "Ski resorts" to 4, "People test" to 0, "Deliveries" to 3, "Shopping" to 5
        )
        var n = 0
        return shape.map { (listName, count) ->
            val slug = listName.lowercase().replace(' ', '_')
            val items = (1..count * scale).map { i ->
                n++
                val first = n == 1
                val priority = if (first || n % 5 == 0) "High" else if (n % 7 == 0) "Low" else "Medium"
                val type = when (n % 4) { 0 -> "Reminder"; 1 -> "Task"; 2 -> "Task"; else -> "Alarm" }
                val noteChars = if (listName == "Home Lab") 650 else if (n % 3 == 0) 320 else 90
                TodoItem(
                    uid = "%08x-fbc6-11f1-b9c5-2ccf67bb3bd7".format(n),
                    summary = if (first) "$LARGE_FIRST_TITLE filter" else "$listName item $i with a title long enough to be cut",
                    status = TodoItemStatus.NEEDS_ACTION,
                    description = "Priority: $priority\nAdded: ${today.minusDays(3)}\nAssigned: person.amit\nType: $type\n" +
                        "Session: https://example.com/code/session_00000000000000000000000$n\n\n" +
                        (if (first) "$LARGE_FIRST_NOTE_MARK " else "") + note.take(noteChars),
                    // The first item is overdue so it leads the agenda; the rest spread over three months.
                    due = if (first) today.minusDays(2).toString()
                    else if (n % 9 == 0) null
                    else if (n % 6 == 0) "${today.plusDays((n % 40).toLong())}T15:30:00"
                    else today.plusDays((n % 90).toLong()).toString()
                )
            }
            WidgetListData(
                entityId = "todo.$slug",
                name = listName,
                items = items,
                iconType = "mdi",
                iconValue = "mdi:clipboard-list",
                supportedFeatures = LocalTodoStore.ALL_FEATURES
            )
        }
    }

    /** Class, size and adapter count of each view, to tell an empty widget from an unpopulated list. */
    /** Screen bounds of the first shown TextView under [view] whose text is exactly [text]. Main thread only. */
    private fun findText(view: android.view.View, text: String): android.graphics.Rect? {
        if (view is android.widget.TextView && view.isShown && view.text.toString() == text) {
            val at = IntArray(2)
            view.getLocationOnScreen(at)
            return android.graphics.Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findText(view.getChildAt(i), text)?.let { return it }
        }
        return null
    }

    private fun dumpTree(view: android.view.View, depth: Int): String = buildString {
        append("  ".repeat(depth)).append(view.javaClass.simpleName)
            .append(" ").append(view.width).append("x").append(view.height)
        if (view is android.widget.AdapterView<*>) append(" adapterCount=").append(view.adapter?.count)
        if (view is android.widget.TextView) append(" \"").append(view.text.take(40)).append("\"")
        append("\n")
        if (view is ViewGroup && depth < 14) {
            for (i in 0 until view.childCount) append(dumpTree(view.getChildAt(i), depth + 1))
        }
    }

    private fun widgetOptions() = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WIDGET_WIDTH_DP)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, WIDGET_WIDTH_DP)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, WIDGET_HEIGHT_DP)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, WIDGET_HEIGHT_DP)
        putParcelableArrayList(
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            arrayListOf(SizeF(WIDGET_WIDTH_DP.toFloat(), WIDGET_HEIGHT_DP.toFloat()))
        )
    }

    private fun saveWidgetSettings(
        appWidgetId: Int,
        layout: WidgetSettings.Layout,
        showTitle: Boolean = true,
        rowOrder: List<WidgetSettings.RowElement> = WidgetSettings.RowElement.DEFAULT_ORDER
    ): WidgetSettings {
        val settings = WidgetSettings(
            layout = layout,
            rowOrder = rowOrder,
            showTitle = showTitle,
            showWidgetMic = !showTitle,
            assignedFilter = "ANYONE",
            mePersonId = "person.amit",
            showDescription = false
        )
        WidgetSettingsManager.save(context, appWidgetId, settings)
        return settings
    }

    private fun bindWidget(): Int {
        bindAttempted = true
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        val host = widgetHost ?: AppWidgetHost(context, HOST_ID).also { widgetHost = it }
        instrumentation.runOnMainSync { host.startListening() }
        val appWidgetId = host.allocateAppWidgetId()
        val options = widgetOptions()
        val provider = ComponentName(context, TodoWidgetReceiver::class.java)
        val manager = AppWidgetManager.getInstance(context)
        var bound = manager.bindAppWidgetIdIfAllowed(appWidgetId, provider, options)
        if (!bound) {
            // "cmd appwidget grantbind" is not available on API 34; borrow the shell's BIND_APPWIDGET instead.
            val automation = instrumentation.uiAutomation
            try {
                automation.adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET")
                bound = manager.bindAppWidgetIdIfAllowed(appWidgetId, provider, options)
            } catch (t: Throwable) {
                Log.w(TAG, "bind with shell identity failed", t)
            } finally {
                automation.dropShellPermissionIdentity()
            }
        }
        Log.i(TAG, "bindAppWidgetIdIfAllowed($appWidgetId) = $bound")
        if (!bound) {
            host.deleteAppWidgetId(appWidgetId)
            error("bindAppWidgetIdIfAllowed returned false for ${context.opPackageName}")
        }
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(appWidgetId, options)
        boundWidgetId = appWidgetId
        Thread.sleep(1500)
        return appWidgetId
    }

    private fun openSettings() {
        val button = device.wait(Until.findObject(By.desc("Settings")), 8000)
            ?: error("Settings button not found")
        button.click()
        settle()
    }

    private fun openDetails() {
        var details = device.wait(Until.findObject(By.textStartsWith("Details")), 3000)
        var tries = 0
        while (details == null && tries < 4) {
            scrollDown(1)
            details = device.findObject(By.textStartsWith("Details"))
            tries++
        }
        details ?: error("Details section not found")
        details.click()
        Thread.sleep(800)
        // Bring the opened section into view.
        scrollDown(1)
    }

    private fun scrollDown(times: Int) {
        repeat(times) {
            val scrollable = device.findObject(By.scrollable(true))
            if (scrollable != null) {
                scrollable.scroll(Direction.DOWN, 0.8f)
            } else {
                val w = device.displayWidth
                val h = device.displayHeight
                device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.3).toInt(), 30)
            }
            Thread.sleep(700)
        }
    }

    private fun settle() {
        instrumentation.waitForIdleSync()
        device.waitForIdle(3000)
        Thread.sleep(2000)
    }

    private fun withActivity(intent: Intent, block: (Activity) -> Unit) {
        val activity = instrumentation.startActivitySync(intent)
        try {
            block(activity)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            // Anything the screen started on top (e.g. Settings is in the same activity) goes with it.
            Thread.sleep(800)
        }
    }

    private fun capture(name: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: error("takeScreenshot returned null")
        save(name, bitmap)
    }

    private fun save(name: String, bitmap: Bitmap) {
        val dir = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i(TAG, "Saved ${file.absolutePath}")
        // The app (and its external files dir) may be uninstalled after the run: keep a copy in Download.
        shell("mkdir -p $PUBLIC_DIR")
        shell("cp ${file.absolutePath} $PUBLIC_DIR/$name.png")
        if (!shell("ls $PUBLIC_DIR").contains("$name.png")) {
            try {
                File(PUBLIC_DIR).mkdirs()
                FileOutputStream(File(PUBLIC_DIR, "$name.png")).use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not copy $name to $PUBLIC_DIR", e)
            }
        }
    }

    /** Runs a shell command as the shell user and returns its output. */
    private fun shell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
            stream.bufferedReader().readText()
        }.also { if (it.isNotBlank()) Log.i(TAG, "$command -> ${it.trim()}") }
    }

    private fun safely(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // A screenshot problem is logged, never a failed job.
            Log.e(TAG, "Screenshot $name failed", t)
            try {
                File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
                    .resolve("$name.error.txt").writeText(Log.getStackTraceString(t))
                shell("mkdir -p $PUBLIC_DIR")
                shell("cp ${File(context.getExternalFilesDir(null), "shots/$name.error.txt").absolutePath} $PUBLIC_DIR/")
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val TAG = "A5Shots"
        private const val PUBLIC_DIR = "/sdcard/Download/almond5-shots"
        private const val HOST_ID = 0xA5A5
        private const val FAKE_WIDGET_ID = 424242
        private const val WIDGET_WIDTH_DP = 360
        private const val WIDGET_HEIGHT_DP = 480
        private const val HOME_LIST = "Home"
        private const val GROCERIES_LIST = "Groceries"
        private const val LAB_LIST = "Home Lab"
        private const val LADDER_SUMMARY = "Bring the ladder back"
        private const val ROW_ORDER_RESET = "Reset order"
        private const val LARGE_FIRST_TITLE = "Replace the furnace"
        private const val LARGE_FIRST_NOTE_MARK = "Filter size 20x25x4."

        private var widgetHost: AppWidgetHost? = null
        private var boundWidgetId: Int? = null
        private var bindAttempted = false

        /** Demo lists and items once per install; persons so "Assigned" shows names. */
        private fun seedDemoData(context: Context) {
            val store = LocalTodoStore(context)
            if (store.getLists().any { it.attributes.friendlyName == HOME_LIST }) return

            val today = LocalDate.now()
            val home = store.createList(HOME_LIST).entityId
            val groceries = store.createList(GROCERIES_LIST).entityId
            val lab = store.createList(LAB_LIST).entityId

            // addItem prepends by default, so add in reverse display order.
            val done = store.addItem(
                home, "Water the plants",
                "Priority: Low\nAdded: ${today.minusDays(3)}\nType: Task",
                due = today.minusDays(1).toString()
            )
            store.updateItemStatus(home, done.uid, completed = true)
            store.addItem(
                home, "Call the plumber about the basement drain",
                "Priority: Medium\nAdded: ${today.minusDays(1)}\nAssigned: person.sharon\nType: Reminder\n\nAsk about the sump pump too.",
                due = "${today}T15:30:00"
            )
            store.addItem(
                home, "Replace furnace filter",
                "Priority: High\nAdded: ${today.minusDays(10)}\nAssigned: person.amit\nType: Task\nRepeat: monthly",
                due = today.minusDays(2).toString()
            )
            store.addItem(
                home, LADDER_SUMMARY,
                "Priority: High\nAdded: 2026-12-10\nAssigned: person.amit\nType: Reminder\nRepeat: weekly\n\nBring the ladder back from the garage.",
                due = today.toString()
            )

            store.addItem(groceries, "Coffee beans", "Priority: Low\nType: Task", due = null)
            store.addItem(groceries, "Eggs (dozen)", null, due = today.plusDays(1).toString())
            store.addItem(groceries, "Milk", "Priority: Medium\nAssigned: person.sharon\nType: Task", due = today.toString())

            store.addItem(
                lab, "Renew the TLS certificate on whale before it expires next week",
                "Priority: High\nAdded: ${today.minusDays(5)}\nAssigned: person.amit\nType: Task",
                due = today.plusDays(3).toString()
            )
            store.addItem(lab, "Check Synology backup", "Priority: Medium\nType: Task\nRepeat: weekly", due = today.plusDays(1).toString())

            val persons = listOf(
                Person("person.amit", "Amit", null),
                Person("person.sharon", "Sharon", null)
            )
            context.getSharedPreferences("almondia_data", Context.MODE_PRIVATE).edit()
                .putString("persons", Gson().toJson(persons))
                .commit()
        }

        @JvmStatic
        @AfterClass
        fun tearDown() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            try {
                AppPreferencesManager.saveThemeMode(context, ThemeMode.SYSTEM)
                boundWidgetId?.let { id -> widgetHost?.deleteAppWidgetId(id) }
                instrumentation.runOnMainSync { widgetHost?.stopListening() }
            } catch (t: Throwable) {
                Log.w(TAG, "tearDown", t)
            }
        }
    }
}
