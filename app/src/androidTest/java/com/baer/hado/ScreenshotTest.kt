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
import com.baer.hado.data.api.HaApiService
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.HaState
import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.baer.hado.data.repository.TodoRepository
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import com.baer.hado.feed.FeedTextSize
import com.baer.hado.feed.MoneyLook
import com.baer.hado.feed.MoneyPart
import com.baer.hado.feed.PeopleLook
import com.baer.hado.notifications.OverdueNotificationItem
import com.baer.hado.notifications.OverdueNotificationScheduler
import com.baer.hado.notifications.OverdueNotificationSettings
import com.baer.hado.notifications.OverdueNotificationSettingsManager
import com.baer.hado.notifications.OverdueNotifier
import com.baer.hado.ui.MainActivity
import com.baer.hado.ui.settings.SettingsNav
import com.baer.hado.ui.settings.SettingsPageId
import com.baer.hado.almondia.QuickFilter
import com.baer.hado.almondia.WidgetFilter
import com.baer.hado.widget.FeedSettingsActivity
import com.baer.hado.widget.FeedWidgetKeys
import com.baer.hado.widget.ItemEditorActivity
import com.baer.hado.widget.ListIconManager
import com.baer.hado.widget.MoneyView
import com.baer.hado.widget.MoneyWidget
import com.baer.hado.widget.MoneyWidgetReceiver
import com.baer.hado.widget.PeopleWidget
import com.baer.hado.widget.PeopleWidgetReceiver
import com.baer.hado.widget.TodoWidget
import com.baer.hado.widget.TodoWidgetKeys
import com.baer.hado.widget.TodoWidgetReceiver
import com.baer.hado.widget.WidgetListData
import com.baer.hado.widget.WidgetSettings
import com.baer.hado.widget.WidgetSettingsActivity
import com.baer.hado.widget.WidgetSettingsManager
import com.baer.hado.widget.publishFeedWidget
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.AfterClass
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import retrofit2.Response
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
            closeNotRespondingDialog()
        }
    }

    /** On a slow emulator the system puts "... isn't responding" over the screen, and every tap and look then lands on it. */
    private fun closeNotRespondingDialog() {
        if (device.hasObject(By.textContains("isn't responding"))) {
            Log.i(TAG, "closing a not-responding dialog")
            device.findObject(By.text("Wait"))?.click()
            device.waitForIdle(2000)
        }
    }

    // --- The release build ---

    /**
     * The release build (shrunk and optimized, as it is published) from the outside: installed next to this debug
     * build, connected through its own settings screen to a made-up feed served here over https, and its widgets
     * drawn in a widget host. Runs only in the "Release build widgets" CI job, which passes the server's key and
     * puts its made-up certificate authority on the emulator. Logged as "release build ...".
     */
    @Test
    fun r01_releaseBuildWidgets() {
        val key = InstrumentationRegistry.getArguments().getString("serverKey")
        if (key == null) {
            Log.i(TAG, "release build: skipped, this run has no test server key")
            return
        }
        safely("r01_release_build") {
            val pack = shell("dumpsys package $RELEASE_ID", log = false)
            val version = Regex("versionName=(\\S+)").find(pack)?.groupValues?.get(1)
            // Obtainium compares the release tag with this; it can only do that for a plain x.y.z.
            Log.i(TAG, "release build version: $version " + if (version != null && Regex("[0-9]+\\.[0-9]+\\.[0-9]+").matches(version)) "PASS" else "FAIL")
            Log.i(TAG, "release build is not debuggable: " + if (pack.contains("versionName=") && !Regex("flags=\\[[^\\]]*DEBUGGABLE").containsMatchIn(pack)) "PASS" else "FAIL")
            val server = FeedServer(
                android.util.Base64.decode(key, android.util.Base64.DEFAULT),
                mapOf(MONEY_PORT to sampleMoney(12, checks = "some"), PEOPLE_PORT to samplePeople(5))
            )
            try {
                connectRelease(FeedKind.MONEY, MONEY_PORT)
                connectRelease(FeedKind.PEOPLE, PEOPLE_PORT)
                device.pressHome()
                settle()
                releaseWidget("r10_release_money_home", "MoneyWidgetReceiver",
                    listOf("Sample Checking", "$8,412", "Covered 45 days", "Checks", "3 checks not cashed, $1,875", "1042 to Sample Plumber", "Sample credit line", "Check photo")) { view ->
                    val tabs = listOf("Cards" to "Owed on cards", "Net worth" to "Assets", "Portfolio" to "total gain", "Home" to "Sample Checking")
                    tabs.forEachIndexed { i, (tab, sign) ->
                        tapText(view, tab)
                        val switched = waitForText(view, sign)
                        Log.i(TAG, "release build tab $tab: " + if (switched) "PASS" else "FAIL")
                        // The views change a moment before the screen does.
                        Thread.sleep(1000)
                        capture("r1${i + 1}_release_money_" + tab.lowercase().replace(' ', '_'))
                    }
                    releaseWidgetComesBack("r15_release_money_reset", view, "Sample Checking")
                    capture("r15_release_money_reset")
                }
                releaseWidget("r20_release_people", "PeopleWidgetReceiver", listOf("Dana Levin", "The book from October", "Updated")) { }
                Log.i(TAG, "release build feed reads: money=${server.served(MONEY_PORT)} people=${server.served(PEOPLE_PORT)} refused=${server.refused} " +
                    if (server.served(MONEY_PORT) > 0 && server.served(PEOPLE_PORT) > 0) "PASS" else "FAIL")
            } finally {
                server.close()
                shell("am force-stop $RELEASE_ID")
            }
        }
    }

    /** Types the test server's address and token into the release build's own settings screen. */
    private fun connectRelease(kind: FeedKind, port: Int) {
        // A fresh screen each time: a second start would otherwise land on the screen that is already open.
        shell("am start -W --activity-clear-task -n $RELEASE_ID/com.baer.hado.widget.FeedSettingsActivity --es feed_kind ${kind.name}")
        val title = if (kind == FeedKind.PEOPLE) "People widget" else "Money widget"
        closeNotRespondingDialog()
        val opened = device.wait(Until.hasObject(By.pkg(RELEASE_ID).text(title)), 20_000) == true
        Log.i(TAG, "release build settings screen for ${kind.host}: " + if (opened) "PASS" else "FAIL")
        if (!opened) {
            capture("r0${port % 10}_release_${kind.host}_not_opened")
            Log.i(TAG, "release build screen texts: " + device.findObjects(By.pkg(RELEASE_ID)).mapNotNull { it.text }.take(30))
        }
        val field = By.pkg(RELEASE_ID).clazz("android.widget.EditText")
        device.wait(Until.hasObject(field), 20_000)
        // The first field is the search box; address and token are the last two.
        device.findObjects(field).let { it[it.size - 2] }.text = "https://127.0.0.1:$port"
        device.waitForIdle(2000)
        device.findObjects(field).last().text = SERVER_TOKEN
        device.waitForIdle(2000)
        device.findObject(By.pkg(RELEASE_ID).text("Save and check")).click()
        val connected = device.wait(Until.hasObject(By.pkg(RELEASE_ID).text("Connected")), 30_000) == true
        Thread.sleep(1000)
        capture("r0${port % 10}_release_${kind.host}_settings")
        Log.i(TAG, "release build connect ${kind.host}: " + if (connected) "PASS" else "FAIL")
        // No Home press here: on a slow emulator it lands after the next screen has opened.
    }

    /** One of the release build's widgets in this build's widget host. */
    private fun releaseWidget(name: String, receiver: String, expect: List<String>, afterCapture: (android.view.View) -> Unit) {
        val appWidgetId = bindProvider(ComponentName(RELEASE_ID, "com.baer.hado.widget.$receiver"))
        val density = context.resources.displayMetrics.density
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        withActivity(intent) { activity ->
            settle()
            var hosted: android.view.View? = null
            instrumentation.runOnMainSync {
                val container = FrameLayout(activity).apply {
                    setBackgroundColor(Color.rgb(0x5B, 0x6B, 0x7A))
                    isClickable = true
                }
                val manager = AppWidgetManager.getInstance(context)
                val widgetView = widgetHost!!.createView(activity, appWidgetId, manager.getAppWidgetInfo(appWidgetId))
                container.addView(
                    widgetView,
                    FrameLayout.LayoutParams((WIDGET_WIDTH_DP * density).toInt(), (WIDGET_HEIGHT_DP * density).toInt(), Gravity.CENTER)
                )
                hosted = widgetView
                activity.addContentView(
                    container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
            }
            // The release build draws it in its own process; on a slow emulator its turn can take a while.
            val started = System.currentTimeMillis()
            var tries = 0
            var nudges = 0
            while (!onWidget(hosted!!, expect.first()) && System.currentTimeMillis() - started < 90_000) {
                Thread.sleep(500)
                if (++tries % 60 == 0) {
                    // Still on its first layout after 30 s: say what the system holds for it, then give it a new
                    // size, as a launcher does when the widget is resized.
                    val state = shell("dumpsys appwidget", log = false).lines().filter { it.contains("$RELEASE_ID/") || it.contains("views=") }
                    Log.i(TAG, "release build $name not drawn yet; the system holds: " + state.take(12).joinToString(" | ") { it.trim().take(160) })
                    nudges++
                    AppWidgetManager.getInstance(context).updateAppWidgetOptions(
                        appWidgetId, widgetOptions().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, WIDGET_HEIGHT_DP + nudges) }
                    )
                }
            }
            Log.i(TAG, "release build $name drawn after ${(System.currentTimeMillis() - started) / 1000} s, new sizes given: $nudges")
            // The first time the app queues background work, Android sends its widgets back to their first layout for
            // a moment, about ten seconds later. Look only once the widget has stayed drawn for a while.
            waitUntilSteady(name, hosted!!, expect.first(), 12_000)
            settle()
            capture(name)
            val missing = expect.filterNot { onWidget(hosted!!, it) }
            var tree = ""
            instrumentation.runOnMainSync { tree = dumpTree(hosted!!, 0) }
            val failed = tree.contains("can't show", ignoreCase = true)
            if (missing.isNotEmpty()) Log.i(TAG, "release build tree $name:\n" + tree.take(3000))
            Log.i(TAG, "release build widget $name: missing=$missing errorView=$failed " + if (missing.isEmpty() && !failed) "PASS" else "FAIL")
            afterCapture(hosted!!)
        }
    }

    /** Waits until [text] has been on the widget for [steadyMs] without a break, and says when it went away and came back. */
    private fun waitUntilSteady(name: String, view: android.view.View, text: String, steadyMs: Long): Boolean {
        val started = System.currentTimeMillis()
        var since = started
        var goneAt = 0L
        while (System.currentTimeMillis() - started < 120_000) {
            val now = System.currentTimeMillis()
            if (onWidget(view, text)) {
                if (goneAt > 0) {
                    Log.i(TAG, "release build $name was back on its first layout for ${now - goneAt} ms, then drew itself again")
                    goneAt = 0
                    since = now
                }
                if (now - since >= steadyMs) return true
            } else if (goneAt == 0L) {
                goneAt = now
                Log.i(TAG, "release build $name went back to its first layout ${now - started} ms after it was drawn")
            }
            Thread.sleep(250)
        }
        Log.i(TAG, "release build $name did not stay drawn")
        return false
    }

    /**
     * Changes one of the release build's parts from outside, which makes Android send its widgets back to their
     * first layout, as it does when the app first queues background work. The widget has to draw itself again.
     */
    private fun releaseWidgetComesBack(name: String, view: android.view.View, text: String) {
        val part = "$RELEASE_ID/androidx.work.impl.background.systemalarm.RescheduleReceiver"
        shell("su 0 pm disable $part")
        shell("su 0 pm enable $part")
        val until = System.currentTimeMillis() + 30_000
        while (onWidget(view, text) && System.currentTimeMillis() < until) Thread.sleep(100)
        val left = !onWidget(view, text)
        val steady = waitUntilSteady(name, view, text, 12_000)
        Log.i(TAG, "release build $name sent back to its first layout: $left, drawn again: " + if (steady) "PASS" else "FAIL")
    }

    /** A feed over https on this device, one port per app. Answers GET /api/widget for the test token only. */
    private class FeedServer(key: ByteArray, bodies: Map<Int, String>) : AutoCloseable {
        private val sockets = mutableListOf<java.net.ServerSocket>()
        private val counts = java.util.concurrent.ConcurrentHashMap<Int, Int>()
        @Volatile var refused = 0

        init {
            val pass = SERVER_KEY_PASS.toCharArray()
            val keys = java.security.KeyStore.getInstance("PKCS12").apply { load(java.io.ByteArrayInputStream(key), pass) }
            val managers = javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, pass) }
            val tls = javax.net.ssl.SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
            bodies.forEach { (port, body) ->
                val socket = tls.serverSocketFactory.createServerSocket(port, 16, java.net.InetAddress.getByName("127.0.0.1"))
                sockets += socket
                Thread {
                    while (!socket.isClosed) {
                        try {
                            socket.accept().use { answer(it, port, body) }
                        } catch (e: Exception) {
                            if (!socket.isClosed) Log.i(TAG, "release build server on $port: $e")
                        }
                    }
                }.apply { isDaemon = true }.start()
            }
        }

        fun served(port: Int): Int = counts[port] ?: 0

        private fun answer(client: java.net.Socket, port: Int, body: String) {
            client.soTimeout = 10_000
            val reader = client.getInputStream().bufferedReader()
            val request = reader.readLine() ?: return
            var token: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("authorization:", ignoreCase = true)) token = line.substringAfter(':').trim()
            }
            val good = request.startsWith("GET /api/widget ") && token == "Bearer $SERVER_TOKEN"
            if (good) counts[port] = (counts[port] ?: 0) + 1 else refused++
            val bytes = (if (good) body else "{}").toByteArray()
            val head = "HTTP/1.1 " + (if (good) "200 OK" else "401 Unauthorized") +
                "\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            client.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
        }

        override fun close() = sockets.forEach { runCatching { it.close() } }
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

    // --- Settings home, section pages and search ---

    private fun settingsCheck(label: String, ok: Boolean) {
        Log.i(TAG, "settings $label: " + if (ok) "PASS" else "FAIL")
    }

    /**
     * The test reads the screen through a description of it, and the system keeps a copy of that description.
     * A Compose screen that changes in place does not always tell the system, so the copy can be out of date
     * for many seconds while the screen itself is right. Setting the reader's options again drops the copy.
     */
    @Suppress("DEPRECATION")
    private fun freshTree() {
        try {
            device.setCompressedLayoutHeirarchy(false)
        } catch (t: Throwable) {
            Log.w(TAG, "freshTree failed", t)
        }
    }

    /** Finds [selector] on the screen as it is now, looking again until [waitMs] have passed. */
    private fun look(selector: androidx.test.uiautomator.BySelector, waitMs: Long = 5000): androidx.test.uiautomator.UiObject2? {
        val end = System.currentTimeMillis() + waitMs
        var first = true
        while (true) {
            val before = if (first) try { device.hasObject(selector) } catch (t: Throwable) { false } else false
            freshTree()
            val found = try {
                device.findObject(selector)
            } catch (e: androidx.test.uiautomator.StaleObjectException) {
                null
            }
            if (first && before != (found != null)) Log.i(TAG, "tree: the saved copy was out of date for $selector")
            first = false
            if (found != null) return found
            if (System.currentTimeMillis() >= end) return null
            Thread.sleep(250)
        }
    }

    private fun onScreen(text: String, waitMs: Long = 5000): Boolean = look(By.text(text), waitMs) != null

    /** True once [text] is gone from the screen as it is now. */
    private fun offScreen(text: String, waitMs: Long = 5000): Boolean {
        val end = System.currentTimeMillis() + waitMs
        while (true) {
            freshTree()
            if (!device.hasObject(By.text(text))) return true
            if (System.currentTimeMillis() >= end) return false
            Thread.sleep(250)
        }
    }

    /** Taps [text]. The screen may be redrawn between finding it and the tap, so a stale find is looked up again. */
    private fun tapOnScreen(text: String) {
        var tries = 0
        while (true) {
            val found = look(By.text(text), 6000) ?: error("\"$text\" not found")
            try {
                found.click()
                break
            } catch (e: androidx.test.uiautomator.StaleObjectException) {
                if (++tries >= 4) throw e
                Thread.sleep(500)
            }
        }
        device.waitForIdle(2000)
        Thread.sleep(900)
    }

    /** Types into the first text field on screen, which on the settings screens is the search box. */
    private fun typeSearch(text: String) {
        val field = look(By.clazz("android.widget.EditText"), 8000)
            ?: error("Search field not found")
        field.text = text
        device.waitForIdle(2000)
        Thread.sleep(1200)
    }

    /**
     * Signs in as [person] for [block], the way Home Assistant links a user to a person, with [shared] as the
     * shared lists. Everything is put back after, since the other tests run with nobody known.
     */
    private fun signedInAs(person: String, shared: Set<String>?, block: () -> Unit) {
        val data = context.getSharedPreferences("almondia_data", Context.MODE_PRIVATE)
        val app = context.getSharedPreferences("hado_app_prefs", Context.MODE_PRIVATE)
        val personsBefore = data.getString("persons", null)
        val linked = listOf(Person("person.amit", "Amit", "user-1"), Person("person.sharon", "Sharon", "user-2"))
        try {
            data.edit().putString("persons", Gson().toJson(linked))
                .putString("me_user_id", linked.first { it.entityId == person }.userId).commit()
            if (shared != null) AppPreferencesManager.saveSharedLists(context, null, shared)
            block()
        } finally {
            data.edit().putString("persons", personsBefore).remove("me_user_id").commit()
            app.edit().remove("shared_list_ids").remove("app_only_my_items").commit()
        }
    }

    private fun listId(name: String) =
        LocalTodoStore(context).getLists().first { it.attributes.friendlyName == name }.entityId

    /** The app's own list page shows a person their items only, says how many it leaves out, and a shared list whole. */
    @Test
    fun t16_onlyMyItemsInTheApp() {
        val plumber = "Call the plumber about the basement drain"
        val filter = "Replace furnace filter"
        signedInAs("person.sharon", shared = null) {
            mainActivityShot("16_only_my_items", ThemeMode.LIGHT) {
                settingsCheck("a list page shows only one's own items", onScreen(plumber) && offScreen(filter) && offScreen(LADDER_SUMMARY))
                settingsCheck("a list page says how many items it leaves out", onScreen("3 items of other people aren't shown"))
                settingsCheck("the counts above a list leave them out too", offScreen("1/4 done") && offScreen("1 overdue"))
            }
        }
        signedInAs("person.sharon", shared = setOf(listId(HOME_LIST))) {
            mainActivityShot("16a_shared_list", ThemeMode.DARK) {
                settingsCheck("a shared list shows everyone's items", onScreen(plumber) && onScreen(filter) && onScreen(LADDER_SUMMARY))
                settingsCheck("a shared list leaves nothing out", offScreen("3 items of other people aren't shown"))
                settingsCheck("the counts above a shared list hold everything", onScreen("1/4 done") && onScreen("1 overdue"))
            }
        }
        signedInAs("person.sharon", shared = null) {
            AppPreferencesManager.saveOnlyMyItems(context, false)
            mainActivityShot("16b_everyones_items", ThemeMode.LIGHT) {
                settingsCheck("switched off, a list page shows everyone's items", onScreen(plumber) && onScreen(filter))
            }
        }
    }

    /** The two new settings: the switch, and the picker of shared lists, which saves what is ticked. */
    @Test
    fun t17_whoseItemsSettings() = signedInAs("person.sharon", shared = null) {
        mainActivityShot("17_whose_items_settings", ThemeMode.LIGHT) {
            openSettings()
            tapOnScreen("Lists and items")
            settle()
            settingsCheck("the lists page holds the new settings", onScreen("Only my items") && onScreen("Shared lists"))
            capture("17a_whose_items_page")
            tapOnScreen("Shared lists")
            settle()
            tapOnScreen(GROCERIES_LIST)
            settle()
            capture("17b_shared_lists_dialog")
            tapOnScreen("Save")
            settle()
            val saved = AppPreferencesManager.loadSharedLists(context, null)
            settingsCheck("the picked list is saved as shared", listId(GROCERIES_LIST) in saved)
            tapOnScreen("Only my items")
            settle()
            settingsCheck("the switch is saved", !AppPreferencesManager.loadOnlyMyItems(context))
        }
    }

    /** A list's icon in Home Assistant shows on the app's own pages, from the read of the lists to the page. */
    @Test
    fun t20_listIconsFromHomeAssistant() {
        val icons = context.getSharedPreferences("hado_list_icons", Context.MODE_PRIVATE)
        val names = listOf(
            "parking", "truck-delivery-outline", "bank-outline", "food-apple-outline", "home-outline", "server",
            "chef-hat", "microsoft", "bag-suitcase-outline", "tshirt-crew-outline", "passport", "ski",
            "account-group-outline", "flask-outline", "account-heart-outline", "cart-outline", "gondola"
        )
        safely("20_icons_draw") {
            val blank = names.filterNot { name ->
                val drawn = ListIconManager.renderMdiBitmap(context, "mdi:$name", 48, android.graphics.Color.BLACK)
                drawn != null && (0 until 48 * 48).any { android.graphics.Color.alpha(drawn.getPixel(it % 48, it / 48)) > 200 }
            }
            settingsCheck("every list icon draws (not drawn: $blank)", blank.isEmpty())
        }
        safely("20_icons_read") {
            val tokens = TokenManager(context)
            try {
                tokens.isDemoMode = false
                tokens.addOrUpdateAccount("https://home.example.com", "not-a-token", null, 0L)
                val repository = TodoRepository(StatesOnlyApi { statesWith("mdi:gondola") }, gson, tokens, context)
                runBlocking { repository.getTodoLists() }
                val read = ListIconManager.resolveIcon(context, "todo.sample_slopes")?.value
                val none = ListIconManager.resolveIcon(context, "todo.sample_plain")?.value
                settingsCheck("a list's Home Assistant icon is kept when the app reads the lists ($read)", read == "mdi:gondola")
                settingsCheck("a list without one has the clipboard ($none)", none == "mdi:clipboard-list")
                ListIconManager.setMdi(context, "todo.sample_slopes", "mdi:star")
                val own = ListIconManager.resolveIcon(context, "todo.sample_slopes")?.value
                ListIconManager.clearIcon(context, "todo.sample_slopes")
                settingsCheck("an icon picked on the phone still wins ($own)", own == "mdi:star")
                val cleared = TodoRepository(StatesOnlyApi { statesWith(null) }, gson, tokens, context)
                runBlocking { cleared.getTodoLists() }
                val after = ListIconManager.resolveIcon(context, "todo.sample_slopes")?.value
                settingsCheck("an icon taken off in Home Assistant goes at the next read ($after)", after == "mdi:clipboard-list")
            } finally {
                tokens.clearAll()
                tokens.isDemoMode = true
            }
        }
        try {
            ListIconManager.rememberHaIcons(
                context,
                mapOf(
                    listId(HOME_LIST) to "mdi:home-outline",
                    listId(GROCERIES_LIST) to "mdi:cart-outline",
                    listId(LAB_LIST) to "mdi:server"
                )
            )
            mainActivityShot("20_list_icon_in_the_app", ThemeMode.DARK) {
                settingsCheck("the list page opens with a Home Assistant icon", onScreen(LADDER_SUMMARY))
            }
            mainActivityShot("20a_list_icon_move_dialog", ThemeMode.LIGHT) {
                // A tap would complete the item; holding it opens the item, which has the move button.
                val row = look(By.text(LADDER_SUMMARY), 6000)?.visibleCenter ?: error("ladder row not found")
                device.swipe(row.x, row.y, row.x, row.y, 200)
                settle()
                tapOnScreen("Move to list")
                settle()
                settingsCheck("the move dialog lists the other lists", onScreen(GROCERIES_LIST) && onScreen(LAB_LIST))
            }
            val ladder = LocalTodoStore(context).getItems(listId(HOME_LIST)).first { it.summary == LADDER_SUMMARY }
            settingsCheck("opening the move dialog leaves the item open", ladder.status == TodoItemStatus.NEEDS_ACTION)
            safely("20b_list_icon_from_the_widget") {
                AppPreferencesManager.saveThemeMode(context, ThemeMode.DARK)
                val intent = Intent(context, com.baer.hado.widget.AddItemActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra("entity_id", listId(GROCERIES_LIST))
                    .putExtra("list_name", GROCERIES_LIST)
                    .putExtra("supported_features", LocalTodoStore.ALL_FEATURES)
                withActivity(intent) {
                    settle()
                    settingsCheck("the page a widget opens names its list", onScreen(GROCERIES_LIST))
                    capture("20b_list_icon_from_the_widget")
                }
            }
        } finally {
            icons.edit().apply { icons.all.keys.filter { it.startsWith("ha_icon_") }.forEach { remove(it) } }.commit()
        }
    }

    private fun shownAlerts() =
        context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.toList()

    /** Titles of the item alerts showing, without the header they are folded under. */
    private fun alertTitles(): Set<String> = shownAlerts()
        .filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
        .mapNotNull { it.notification.extras.getCharSequence("android.title")?.toString() }.toSet()

    private fun alertHeader(): String? = shownAlerts()
        .firstOrNull { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0 }
        ?.notification?.extras?.getCharSequence("android.text")?.toString()

    /** Waits until exactly [titles] are showing, then looks again a little later: too many must not go either. */
    private fun alertsSettleOn(titles: Set<String>): Boolean {
        val end = System.currentTimeMillis() + 30_000
        while (alertTitles() != titles && System.currentTimeMillis() < end) Thread.sleep(250)
        Thread.sleep(2500)
        return alertTitles() == titles
    }

    /** Done and Remind later on one alert take that alert away and no other. */
    @Test
    fun t21_alertButtonsClearOnlyTheirOwn() = safely("21_alerts") {
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val store = LocalTodoStore(context)
        val home = listId(HOME_LIST)
        val items = store.getItems(home).filter { !it.isCompleted }.take(3)
        val names = items.map { it.summary }
        val alerts = items.mapIndexed { i, item ->
            OverdueNotificationItem(
                9100 + i, null, home, HOME_LIST, item.uid, item.summary, item.due.orEmpty(),
                OverdueNotificationSettings.NotificationTiming.WHEN_OVERDUE
            )
        }
        fun press(name: String, button: Int) = shownAlerts()
            .first { it.notification.extras.getCharSequence("android.title")?.toString() == name }
            .notification.actions[button].actionIntent.send()
        try {
            manager.cancelAll()
            OverdueNotifier.notify(context, alerts)
            settingsCheck("three alerts show", alertsSettleOn(names.toSet()))
            device.openNotification()
            settle()
            capture("21_alerts_before_done")
            press(names[0], 1)
            settingsCheck("Done on one alert leaves the other two (${alertTitles().size})", alertsSettleOn(names.drop(1).toSet()))
            settingsCheck("the header counts the two left (${alertHeader()})", alertHeader()?.startsWith("2 ") == true)
            capture("21a_alerts_after_done")
            settingsCheck("Done completes the item", store.getItems(home).first { it.uid == items[0].uid }.isCompleted)
            press(names[1], 0)
            settingsCheck("Remind later on one alert leaves the last", alertsSettleOn(setOf(names[2])))
            settingsCheck("Remind later does not complete the item", !store.getItems(home).first { it.uid == items[1].uid }.isCompleted)
            press(names[2], 1)
            settingsCheck("the last alert takes the header along", alertsSettleOn(emptySet()) && alertHeader() == null)
        } finally {
            // The tests after this one find the items open, as they were.
            items.forEach { store.updateItemStatus(home, it.uid, completed = false) }
            manager.cancelAll()
            device.pressHome()
            context.getSharedPreferences("hado_overdue_notification_state", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /** With a stand-in Home Assistant: the app is quiet about what Home Assistant alerts to, and only about that. */
    @Test
    fun t22_alertsLeftToHomeAssistant() = safely("22_alerts_left") {
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val tokens = TokenManager(context)
        val data = context.getSharedPreferences("almondia_data", Context.MODE_PRIVATE)
        val hourAgo = java.time.OffsetDateTime.now().minusHours(2).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()
        val twoDaysAgo = LocalDate.now().minusDays(2).toString()
        fun item(name: String, due: String, notes: String = "") = mapOf(
            "uid" to name, "summary" to name, "status" to "needs_action", "due" to due, "description" to notes
        )
        val lists = mapOf(
            "todo.home" to listOf(
                item("Timed, mine", hourAgo), item("All day, mine", twoDaysAgo),
                item("Timed, hers", hourAgo, "Created: person.sharon\nAssigned: person.sharon"),
                item("All day, hers", twoDaysAgo, "Created: person.sharon")
            ),
            "todo.deliveries" to listOf(item("A package", twoDaysAgo))
        )
        val server = StandInHomeAssistant(gson, lists)
        fun signIn(userId: String) {
            data.edit().putString("me_user_id", userId).putLong("me_checked_at", System.currentTimeMillis()).commit()
            context.getSharedPreferences("hado_overdue_notification_state", Context.MODE_PRIVATE).edit().clear().commit()
            manager.cancelAll()
        }
        fun check(leave: Boolean) {
            OverdueNotificationSettingsManager.save(context, OverdueNotificationSettings(enabled = true, leaveToHomeAssistant = leave))
            OverdueNotificationScheduler.reschedule(context)
        }
        try {
            tokens.isDemoMode = false
            tokens.addOrUpdateAccount(server.url, "not-a-token", null, System.currentTimeMillis() + 3_600_000)
            signIn("user-1")
            check(leave = false)
            settingsCheck("switched off, the app alerts to all of one's items", alertsSettleOn(setOf("Timed, mine", "All day, mine", "A package")))
            check(leave = true)
            settingsCheck("left to Home Assistant, only what it leaves out stays (${alertTitles()})", alertsSettleOn(setOf("A package")))
            signIn("user-2")
            check(leave = true)
            settingsCheck("someone Home Assistant sends no morning list to still gets it here (${alertTitles()})", alertsSettleOn(setOf("All day, hers", "A package")))
            server.automations = "off"
            signIn("user-1")
            check(leave = true)
            settingsCheck("with Home Assistant's reminders off, the app alerts again", alertsSettleOn(setOf("Timed, mine", "All day, mine", "A package")))
            Log.i(TAG, "alerts now: ${alertTitles()}")
        } finally {
            OverdueNotificationSettingsManager.clear(context)
            OverdueNotificationScheduler.reschedule(context)
            server.close()
            manager.cancelAll()
            tokens.clearAll()
            tokens.isDemoMode = true
            data.edit().remove("me_user_id").remove("me_checked_at").remove("persons").remove("ha_alerts_timed").remove("ha_alerts_daily").commit()
            context.getSharedPreferences("hado_overdue_notification_state", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun t23_alertSettings() = mainActivityShot("23_alert_settings", ThemeMode.LIGHT) {
        try {
            openSettings()
            tapOnScreen("Notifications")
            settle()
            val row = "Leave alerts to Home Assistant"
            settingsCheck("the notifications page has the new setting", onScreen(row))
            tapOnScreen(row)
            settle()
            settingsCheck("the new setting is on at first, and a tap switches it off", !OverdueNotificationSettingsManager.load(context).leaveToHomeAssistant)
            tapOnScreen(row)
        } finally {
            OverdueNotificationSettingsManager.clear(context)
        }
    }

    /** Answers the two calls the alerts make, on this phone only. */
    private class StandInHomeAssistant(private val gson: Gson, private val lists: Map<String, List<Map<String, String>>>) {
        @Volatile var automations = "on"
        private val socket = java.net.ServerSocket(0, 20, java.net.InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}"

        init {
            kotlin.concurrent.thread(isDaemon = true) {
                while (!socket.isClosed) {
                    try { socket.accept().use(::answer) } catch (_: java.io.IOException) { }
                }
            }
        }

        fun close() = socket.close()

        private fun answer(connection: java.net.Socket) {
            connection.soTimeout = 5000
            val input = connection.getInputStream().bufferedReader()
            val path = input.readLine()?.split(" ")?.getOrNull(1) ?: return
            var length = 0
            while (true) {
                val line = input.readLine().orEmpty()
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) length = line.substringAfter(":").trim().toInt()
            }
            val body = CharArray(length).also { var read = 0; while (read < length) { val n = input.read(it, read, length - read); if (n < 0) break; read += n } }
            val reply = when {
                path.startsWith("/api/states") -> gson.toJson(states())
                path.startsWith("/api/services/todo/get_items") -> {
                    val list = gson.fromJson(String(body), Map::class.java)["entity_id"].toString()
                    gson.toJson(mapOf("service_response" to mapOf(list to mapOf("items" to lists[list].orEmpty()))))
                }
                else -> null
            }
            val bytes = reply.orEmpty().toByteArray()
            val head = if (reply != null) "200 OK" else "404 Not Found"
            connection.getOutputStream().apply {
                write("HTTP/1.1 $head\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(bytes)
                flush()
            }
        }

        private fun states(): List<Map<String, Any>> {
            fun state(id: String, value: String, attributes: Map<String, Any>) = mapOf("entity_id" to id, "state" to value, "attributes" to attributes)
            return lists.keys.map { state(it, "1", mapOf("friendly_name" to it, "supported_features" to 127)) } +
                listOf("tasks_dispatch_due_items", "tasks_notify_due_items", "reminders_daily_due_and_overdue_to_do_items")
                    .map { state("automation.$it", automations, emptyMap()) } +
                state("person.amit", "home", mapOf("friendly_name" to "Amit", "user_id" to "user-1")) +
                state("person.sharon", "home", mapOf("friendly_name" to "Sharon", "user_id" to "user-2"))
        }
    }

    private fun statesWith(icon: String?): List<HaState> {
        val shown = if (icon == null) "" else ",\"icon\":\"$icon\""
        val json = """[{"entity_id":"todo.sample_slopes","state":"1","attributes":{"friendly_name":"Slopes"$shown}},
            {"entity_id":"todo.sample_plain","state":"0","attributes":{"friendly_name":"Plain"}}]"""
        return gson.fromJson(json, Array<HaState>::class.java).toList()
    }

    /** Home Assistant for the one call that reads the lists. */
    private class StatesOnlyApi(private val states: () -> List<HaState>) : HaApiService {
        override suspend fun getStates() = states()
        override suspend fun getTodoItems(body: Map<String, String>) : Response<ResponseBody> = error("not used")
        override suspend fun addTodoItem(body: Map<String, String>) : Response<ResponseBody> = error("not used")
        override suspend fun updateTodoItem(body: Map<String, String>) : Response<ResponseBody> = error("not used")
        override suspend fun taskAction(body: Map<String, String>) : Response<ResponseBody> = error("not used")
        override suspend fun removeTodoItem(body: Map<String, String>) : Response<ResponseBody> = error("not used")
    }

    /** A phone that changes hands: signing out, or in again, forgets who was signed in before. */
    @Test
    fun t19_signInForgetsThePersonBefore() = safely("19_person_forgotten") {
        val store = com.baer.hado.widget.AlmondiaStore
        val tokens = TokenManager(context)
        try {
            signedInAs("person.amit", shared = null) {
                val before = store.mePersonId(context, null)
                tokens.clearAll()
                val after = store.mePersonId(context, null)
                settingsCheck("signing out forgets who was signed in ($before, then $after)", before == "person.amit" && after == null)
            }
            signedInAs("person.amit", shared = null) {
                val before = store.mePersonId(context, null)
                tokens.addOrUpdateAccount("https://home.example.com", "not-a-token", null, 0L)
                val after = store.mePersonId(context, null)
                settingsCheck("a new sign-in forgets who was signed in ($before, then $after)", before == "person.amit" && after == null)
            }
        } finally {
            tokens.clearAll()
            tokens.isDemoMode = true
        }
    }

    /** The ToDo widget set to Me: one's own items, and all of a shared list. */
    @Test
    fun t18_widgetMineAndShared() = signedInAs("person.sharon", shared = setOf(listId(GROCERIES_LIST))) {
        widgetShot("18_widget_mine_and_shared", ThemeMode.LIGHT, WidgetSettings.Layout.BY_LIST, assigned = "ME") { widgetView ->
            val mine = onWidget(widgetView, "Call the plumber")
            val shared = onWidget(widgetView, "Coffee beans") && onWidget(widgetView, "Milk")
            val others = onWidget(widgetView, "Replace furnace filter") || onWidget(widgetView, LADDER_SUMMARY) ||
                onWidget(widgetView, "Check Synology backup")
            Log.i(TAG, "widget look mine and shared: mine=$mine shared=$shared others=$others " + if (mine && shared && !others) "PASS" else "FAIL")
        }
    }

    @Test
    fun t08_settingsHomeAndSections() = mainActivityShot("08_settings_section_appearance", ThemeMode.LIGHT) {
        openSettings()
        val home = listOf("Widgets", "ToDo widget", "People widget", "Money widget", "Appearance", "Notifications")
        settingsCheck("home lists the widgets and the app's sections", home.all { onScreen(it) } && offScreen("Theme"))
        tapOnScreen("Appearance")
        settle()
        settingsCheck(
            "a section opens as a page of its own",
            onScreen("Theme") && onScreen("App language") && offScreen("Money widget")
        )
    }

    @Test
    fun t09_settingsSearch() = mainActivityShot("09_settings_home_dark", ThemeMode.DARK) {
        openSettings()
        typeSearch("text size")
        val found = onScreen("Font Size") && look(By.textContains("ToDo widget"), 3000) != null && offScreen("Appearance")
        capture("09_settings_search_results_dark")
        settingsCheck("search finds a widget's setting by other words for it", found)
        typeSearch("zebra crossing")
        settingsCheck("search says when nothing matches", look(By.textContains("No setting matches"), 4000) != null)
        typeSearch("language")
        tapOnScreen("App language")
        Thread.sleep(700)
        capture("09_settings_search_jump_dark")
        settingsCheck(
            "a search result opens its page",
            onScreen("Theme") && onScreen("App language") && offScreen("Widgets")
        )
        device.pressBack()
        settle()
        settingsCheck("back returns to the settings home", onScreen("Widgets") && onScreen("Money widget"))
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

    /** The last read failed: the header says from when the lists are. */
    @Test
    fun t29a_widgetCantUpdateDark() =
        widgetShot("29a_widget_cant_update_dark", ThemeMode.DARK, WidgetSettings.Layout.BY_LIST, syncFailed = true)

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
        widgetSettingsShot("32_widget_settings_row_order_light", ThemeMode.LIGHT, scrolls = 0, scrollToText = ROW_ORDER_RESET, page = SettingsPageId.TODO_LOOK)

    @Test
    fun t33_widgetSettingsRowOrderDark() =
        widgetSettingsShot("33_widget_settings_row_order_dark", ThemeMode.DARK, scrolls = 0, scrollToText = ROW_ORDER_RESET, page = SettingsPageId.TODO_LOOK)

    /**
     * End to end: move the checkbox to the end with the arrows, which saves it, then read the saved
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
            .putExtra(SettingsNav.EXTRA_PAGE, SettingsPageId.TODO_LOOK.name)
        withActivity(intent) {
            settle()
            scrollToText(ROW_ORDER_RESET)
            // Bring the first row back into view when Reset order ended up near the top of the screen.
            var back = 0
            while (look(By.desc("Move Checkbox down"), 1500) == null && back < 6) {
                swipeContent(down = false)
                back++
            }
            repeat(4) {
                // Each move takes the row one place down, which can be past the bottom of the screen.
                var tries = 0
                while (true) {
                    var down = look(By.desc("Move Checkbox down"), 3000)
                    var nudges = 0
                    while (down == null && nudges < 4) {
                        swipeContent(down = true)
                        down = look(By.desc("Move Checkbox down"), 1500)
                        nudges++
                    }
                    try {
                        (down ?: error("Move Checkbox down not found")).click()
                        break
                    } catch (e: androidx.test.uiautomator.StaleObjectException) {
                        if (++tries >= 4) throw e
                    }
                }
                device.waitForIdle(1500)
                Thread.sleep(800)
            }
            settle()
            capture("34_widget_settings_row_order_moved_light")
            settingsCheck("the ToDo widget's settings have no Save button", device.findObject(By.desc("Save")) == null)
        }
        val saved = WidgetSettingsManager.load(context, appWidgetId).rowOrder
        val expected = listOf(
            WidgetSettings.RowElement.CATEGORY_ICON, WidgetSettings.RowElement.HIGH_LABEL,
            WidgetSettings.RowElement.TITLE, WidgetSettings.RowElement.DUE, WidgetSettings.RowElement.CHECKBOX
        )
        Log.i(TAG, "rowOrder e2e: saved=$saved expected=$expected " + if (saved == expected) "PASS" else "FAIL")
        widgetShot("35_widget_after_settings_change_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA, rowOrder = saved)
    }

    // --- Filters in the ToDo widget's header ---

    private val furnace = "Replace furnace filter"
    private val synology = "Check Synology backup"

    private fun hasDescription(view: android.view.View, description: String): Boolean {
        var found = false
        instrumentation.runOnMainSync { found = findDescription(view, description) != null }
        return found
    }

    private fun tapDescription(view: android.view.View, description: String) {
        var box: android.graphics.Rect? = null
        instrumentation.runOnMainSync { box = findDescription(view, description) }
        val at = box ?: error("$description not on the widget")
        device.click(at.centerX(), at.centerY())
    }

    /** True once the widget shows all of [shown] and none of [gone]. */
    private fun widgetSettles(view: android.view.View, shown: List<String>, gone: List<String>, waitMs: Long = 12_000): Boolean {
        val end = System.currentTimeMillis() + waitMs
        while (true) {
            if (shown.all { onWidget(view, it) } && gone.none { onWidget(view, it) }) return true
            if (System.currentTimeMillis() >= end) return false
            Thread.sleep(400)
        }
    }

    private fun savedFilter(): WidgetFilter? = boundWidgetId?.let { id ->
        runBlocking {
            TodoWidgetKeys.filter(
                androidx.glance.appwidget.state.getAppWidgetState(
                    context, androidx.glance.state.PreferencesGlanceStateDefinition,
                    GlanceAppWidgetManager(context).getGlanceIdBy(id)
                )
            )
        }
    }

    /** Each counter filters by a tap, a second tap or the clear button shows everything again. */
    @Test
    fun t35a_quickFilters() = widgetShot("35a_widget_filters_off_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA) { widget ->
        settingsCheck("the clear button hides while nothing is filtered", !hasDescription(widget, "Clear filters"))
        tapText(widget, "1 overdue")
        settingsCheck("a tap on overdue shows only the late item", widgetSettles(widget, listOf(furnace), listOf(LADDER_SUMMARY, "Milk", synology)))
        settingsCheck("the counters keep their numbers under a filter", onWidget(widget, "3 today") && onWidget(widget, "8 open"))
        settingsCheck("the clear button shows", hasDescription(widget, "Clear filters"))
        settle()
        capture("35a1_widget_filter_overdue_light")
        tapText(widget, "3 today")
        settingsCheck("a tap on today takes over from overdue", widgetSettles(widget, listOf(LADDER_SUMMARY, "Milk"), listOf(furnace, synology)))
        settle()
        capture("35a2_widget_filter_today_light")
        // A refresh redraws the widget from a new read of the lists; the filter has to stay.
        tapDescription(widget, "Refresh")
        Thread.sleep(6000)
        settingsCheck("the filter stays on after a refresh", widgetSettles(widget, listOf(LADDER_SUMMARY, "Milk"), listOf(furnace, synology)) && savedFilter()?.quick == QuickFilter.TODAY)
        tapText(widget, "3 today")
        settingsCheck("a second tap shows everything again", widgetSettles(widget, listOf(furnace, LADDER_SUMMARY, "Milk"), emptyList()))
        settingsCheck("the clear button goes with the filter", !hasDescription(widget, "Clear filters"))
        tapText(widget, "8 open")
        settingsCheck("a tap on open is a filter too", waitForDescription(widget, "Clear filters") && savedFilter()?.quick == QuickFilter.OPEN)
        settingsCheck("open keeps every open item", widgetSettles(widget, listOf(furnace, LADDER_SUMMARY, "Milk"), emptyList()))
        tapDescription(widget, "Clear filters")
        // The rows are the same with and without this filter, so the button itself says when the redraw is there.
        settingsCheck("the clear button takes the filter off", noDescription(widget, "Clear filters") && savedFilter()?.isOn == false)
        settingsCheck("everything still shows after that", widgetSettles(widget, listOf(furnace, LADDER_SUMMARY), emptyList()))
    }

    private fun waitForDescription(view: android.view.View, description: String): Boolean {
        repeat(24) {
            if (hasDescription(view, description)) return true
            Thread.sleep(400)
        }
        return false
    }

    private fun noDescription(view: android.view.View, description: String): Boolean {
        repeat(24) {
            if (!hasDescription(view, description)) return true
            Thread.sleep(400)
        }
        return false
    }

    /** The category button opens the lists to tick; two of them filter the widget, together with a counter. */
    @Test
    fun t35b_categoryFilter() = widgetShot("35b_widget_categories_off_dark", ThemeMode.DARK, WidgetSettings.Layout.BY_LIST) { widget ->
        tapDescription(widget, "Filter by category")
        settingsCheck("the category button opens the lists", onScreen("Categories") && onScreen("All categories") && onScreen(GROCERIES_LIST) && onScreen(LAB_LIST))
        tapOnScreen(GROCERIES_LIST)
        tapOnScreen(LAB_LIST)
        settle()
        capture("35b1_category_window_dark")
        tapOnScreen("Done")
        settingsCheck("the window closes", offScreen("All categories"))
        settingsCheck("two categories are picked", savedFilter()?.lists == setOf(listId(GROCERIES_LIST), listId(LAB_LIST)))
        settingsCheck("only the picked categories show", widgetSettles(widget, listOf("Milk", synology), listOf(furnace, LADDER_SUMMARY)))
        settingsCheck("the counters follow the categories", widgetSettles(widget, listOf("1 today"), listOf("1 overdue", "8 open")))
        settle()
        capture("35b2_widget_two_categories_dark")
        tapText(widget, "1 today")
        settingsCheck("a counter and the categories work together", widgetSettles(widget, listOf("Milk"), listOf(synology, furnace, LADDER_SUMMARY)))
        settle()
        capture("35b3_widget_category_and_today_dark")
        tapDescription(widget, "Clear filters")
        settingsCheck("the clear button takes both off", widgetSettles(widget, listOf(furnace, LADDER_SUMMARY, "8 open"), emptyList()) && savedFilter()?.isOn == false)
        tapDescription(widget, "Filter by category")
        tapOnScreen(LAB_LIST)
        tapOnScreen("Clear")
        tapOnScreen("Done")
        settingsCheck("Clear in the window takes the categories off", widgetSettles(widget, listOf(furnace, "8 open"), emptyList()) && savedFilter()?.isOn == false)
    }

    /** With every filter on, the row still fits: narrow, narrow without a title, and at the usual width. */
    @Test
    fun t35c_filterRowFits() {
        val on = WidgetFilter(QuickFilter.TODAY, setOf(listId(GROCERIES_LIST), listId(HOME_LIST)))
        fun check(width: Int): (android.view.View) -> Unit = { widget ->
            var whole = false
            var details = ""
            instrumentation.runOnMainSync {
                fun find(view: android.view.View): android.view.View? {
                    if (view.isShown && view.contentDescription?.toString() == "Clear filters") return view
                    if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                    return null
                }
                val button = find(widget)
                // What is really visible of it, and the room left to the widget's edge.
                val seen = android.graphics.Rect()
                val all = android.graphics.Rect()
                if (button != null && button.getGlobalVisibleRect(seen) && widget.getGlobalVisibleRect(all)) {
                    val density = context.resources.displayMetrics.density
                    val toEdge = (all.right - seen.right) / density
                    details = "${seen.width()} of ${button.width}, $toEdge dp to the edge"
                    // The X is 14 dp in the middle of a 26 dp button; the widget pads 14 dp, the host 8.
                    whole = seen.width() == button.width && button.width >= 13 * density && toEdge >= 14 + 8 + 5
                }
            }
            settingsCheck("the clear button is whole on a $width dp widget ($details)", whole)
        }
        widgetShot("35c_widget_filters_narrow_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA, widthDp = 260, filter = on, afterCapture = check(260))
        widgetShot("35c3_widget_filters_smallest_light", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA, widthDp = 200, filter = on, afterCapture = check(200))
        widgetShot("35c1_widget_filters_notitle_dark", ThemeMode.DARK, WidgetSettings.Layout.AGENDA, showTitle = false, filter = on, afterCapture = check(WIDGET_WIDTH_DP))
        widgetShot("35c2_widget_filters_all_on_light", ThemeMode.LIGHT, WidgetSettings.Layout.BY_LIST, filter = on, afterCapture = check(WIDGET_WIDTH_DP))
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
                // Checkbox first (default order): 14 dp widget padding, 6 dp card padding, then the middle of its
                // 36 dp box.
                val x = widgetLeft + ((14 + 6 + 18) * density).toInt()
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

    /** The texts named [names], from the top of the screen down or from left to right. */
    private fun inOrder(names: List<String>, across: Boolean): Boolean {
        val at = names.map { name ->
            val bounds = look(By.text(name), 4000)?.visibleBounds ?: return false
            if (across) bounds.left else bounds.top
        }
        return at == at.sorted() && at.toSet().size == at.size
    }

    /** The chips as they stand, left to right, and the three rows every Look page starts with. */
    private fun lookPageCheck(widget: String, chips: List<String>) {
        settingsCheck("$widget's tabs are in the same order as the others ($chips)", inOrder(chips, across = true))
        tapOnScreen("Look")
        settle()
        settingsCheck(
            "$widget's Look page starts with theme, text size and background",
            inOrder(listOf("Theme", "Font Size", "Background Opacity"), across = false) &&
                inOrder(listOf("Light", "Dark", "System"), across = true)
        )
    }

    @Test
    fun t36_widgetSettingsPages() = widgetSettingsShot("36_widget_settings_look_light", ThemeMode.LIGHT, scrolls = 0) {
        settingsCheck("the ToDo widget opens on Content", onScreen("Lists to Show") && offScreen("Font Size"))
        lookPageCheck("the ToDo widget", listOf("Content", "Look", "Actions", "Connection"))
        settingsCheck("the ToDo widget's Look page", onScreen("Font Size") && offScreen("Lists to Show"))
        tapOnScreen("Actions")
        settle()
        capture("36_widget_settings_actions_light")
        settingsCheck("the ToDo widget's Actions page", onScreen("Open items in") && offScreen("Font Size"))
        tapOnScreen("Connection")
        settle()
        capture("36_widget_settings_connection_light")
        settingsCheck("the ToDo widget's Connection page", onScreen("Refresh Interval") && offScreen("Open items in"))
        tapOnScreen("Look")
    }

    /** A tap on a widget's Look page changes the theme there, in the app, and on a widget; the ToDo page saves by itself. */
    @Test
    fun t39_themeAndSavingOnTheLookPage() {
        try {
            widgetSettingsShot("39_after_back", ThemeMode.LIGHT, scrolls = 0, page = SettingsPageId.TODO_LOOK) {
                val id = boundWidgetId ?: FAKE_WIDGET_ID
                val before = screenBrightness()
                tapOnScreen("Dark")
                Thread.sleep(1200)
                val after = screenBrightness()
                settingsCheck("Dark on the Look page is saved", AppPreferencesManager.loadThemeMode(context) == ThemeMode.DARK)
                settingsCheck("and darkens the page at once ($before to $after)", before > 150 && after < 90)
                capture("39_widget_settings_dark_after_tap")
                tapOnScreen("Large")
                Thread.sleep(1200)
                settingsCheck(
                    "the ToDo widget's text size is saved without a Save button",
                    WidgetSettingsManager.load(context, id).fontSize == WidgetSettings.FontSize.LARGE
                )
                // The newest change right before leaving is kept too.
                tapOnScreen("Small")
                device.pressBack()
                Thread.sleep(1500)
                settingsCheck(
                    "a change right before Back is saved",
                    WidgetSettingsManager.load(context, id).fontSize == WidgetSettings.FontSize.SMALL
                )
            }
            safely("39_app_follows") {
                val open = Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                AppPreferencesManager.saveThemeMode(context, ThemeMode.DARK)
                withActivity(open) { activity ->
                    settle()
                    val dark = screenBrightness()
                    // Another screen of the app on top, as from the app's settings, and back.
                    activity.startActivity(FeedSettingsActivity.intent(context, FeedKind.PEOPLE, SettingsPageId.PEOPLE_LOOK))
                    settle()
                    tapOnScreen("Light")
                    Thread.sleep(1000)
                    capture("39_people_settings_light_after_tap")
                    device.pressBack()
                    settle()
                    val light = screenBrightness()
                    settingsCheck("the app follows a theme picked on a widget's page ($dark to $light)", dark < 90 && light > 150)
                }
            }
        } finally {
            AppPreferencesManager.saveThemeMode(context, ThemeMode.LIGHT)
        }
    }

    /** How light the middle of the screen is on average, 0 to 255. */
    private fun screenBrightness(): Int {
        device.waitForIdle(1500)
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: error("no screenshot")
        var sum = 0L
        var count = 0
        for (x in shot.width / 10 until shot.width step shot.width / 20) {
            for (y in shot.height / 5 until shot.height * 4 / 5 step shot.height / 40) {
                val pixel = shot.getPixel(x, y)
                sum += (android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)) / 3
                count++
            }
        }
        return (sum / count).toInt()
    }

    @Test
    fun t37_widgetSettingsSearch() = widgetSettingsShot("37_widget_settings_after_jump_dark", ThemeMode.DARK, scrolls = 0) {
        typeSearch("voice")
        val found = onScreen("Voice button") && offScreen("Lists to Show")
        capture("37_widget_settings_search_dark")
        // A widget's own screen searches only that widget.
        typeSearch("language")
        val onlyOwn = look(By.textContains("No setting matches"), 4000) != null
        typeSearch("voice")
        tapOnScreen("Voice button")
        Thread.sleep(600)
        capture("37_widget_settings_marked_dark")
        settingsCheck(
            "the ToDo widget's search finds, stays in the widget, and jumps",
            found && onlyOwn && onScreen("Open items in") && onScreen("Voice button")
        )
    }

    @Test
    fun t38_feedSettingsPages() = safely("38_money_settings_look") {
        AppPreferencesManager.saveThemeMode(context, ThemeMode.LIGHT)
        // Just set up, nothing read yet.
        FeedKind.entries.forEach { FeedStore(context).disconnect(it) }
        FeedStore(context).save(FeedKind.MONEY, "https://money.example.com", "test")
        withActivity(FeedSettingsActivity.intent(context, FeedKind.MONEY).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)) {
            settle()
            val first = onScreen("Save and check") && onScreen("Money widget") && offScreen("Hide amounts")
            lookPageCheck("the Money widget", listOf("Content", "Look", "Actions", "Connection"))
            capture("38_money_settings_look")
            settingsCheck("Money's settings open on Connection until it has data", first && onScreen("Hide amounts") && offScreen("Save and check"))
            tapOnScreen("Large")
            Thread.sleep(600)
            settingsCheck("Money's text size is saved", FeedStore(context).moneyLook.textSize == FeedTextSize.LARGE)

            tapOnScreen("Content")
            settle()
            val views = onScreen("Tabs on the widget") && onScreen("First tab") && onScreen("Net worth")
            repeat(3) {
                look(By.desc("Move Cards up"), 4000)?.click()
                device.waitForIdle(1500)
                Thread.sleep(700)
            }
            capture("38_money_settings_content")
            settingsCheck(
                "Money's Content page reorders the tabs",
                views && FeedStore(context).moneyLook.fullOrder.first() == MoneyPart.CARDS
            )

            scrollToText("Coming up")
            val home = onScreen("Sections on Home") && onScreen("Checks")
            tapOnScreen("Checks")
            Thread.sleep(600)
            capture("38_money_settings_home")
            settingsCheck("Money's Content page switches a section of Home off", home && !FeedStore(context).moneyLook.checks)

            tapOnScreen("Actions")
            settle()
            tapOnScreen("Check buttons")
            Thread.sleep(600)
            capture("38_money_settings_actions")
            settingsCheck("Money's Actions page switches the check buttons off", !FeedStore(context).moneyLook.checkButtons)
        }
        FeedStore(context).moneyLook = MoneyLook()
        // The way a search result opens it: on the page, with the setting marked.
        val marked = FeedSettingsActivity
            .intent(context, FeedKind.MONEY, SettingsPageId.MONEY_LOOK, com.baer.hado.R.string.money_hide_amounts)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        withActivity(marked) {
            Thread.sleep(1800)
            capture("38_money_settings_marked")
            settingsCheck("a search result opens Money's page with the setting", onScreen("Hide amounts") && offScreen("Save and check"))
        }
        FeedStore(context).save(FeedKind.PEOPLE, "https://people.example.com", "test")
        withActivity(FeedSettingsActivity.intent(context, FeedKind.PEOPLE).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)) {
            settle()
            val first = onScreen("Save and check") && onScreen("People widget")
            lookPageCheck("the People widget", listOf("Content", "Look", "Connection"))
            capture("38_people_settings_look")
            tapOnScreen("Content")
            settle()
            val content = onScreen("Lines on each person") && onScreen("People shown") && offScreen("Save and check")
            tapOnScreen("What to know")
            Thread.sleep(600)
            capture("38_people_settings_content")
            settingsCheck("People's Content page switches a kind of line off", first && content && !FeedStore(context).peopleLook.know)
        }
        FeedStore(context).peopleLook = PeopleLook()
        // With data it opens on Content, as the ToDo widget does.
        FeedStore(context).saveAnswer(FeedKind.PEOPLE, samplePeople(5))
        withActivity(FeedSettingsActivity.intent(context, FeedKind.PEOPLE).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)) {
            settle()
            settingsCheck("a connected widget's settings open on Content", onScreen("Lines on each person") && offScreen("Save and check"))
        }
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

    // --- People and Money widgets (made-up data) ---

    @Test
    fun t60_peopleLight() = feedShot("60_people_light", ThemeMode.LIGHT, FeedKind.PEOPLE, samplePeople(5), expect = listOf("Dana Levin", "The book from October", "Updated"))

    @Test
    fun t61_peopleDark() = feedShot("61_people_dark", ThemeMode.DARK, FeedKind.PEOPLE, samplePeople(5), expect = listOf("Dana Levin"))

    @Test
    fun t62_peopleNobody() = feedShot("62_people_nobody", ThemeMode.LIGHT, FeedKind.PEOPLE, samplePeople(0), expect = listOf("Nobody on today"), reject = listOf("Dana Levin"))

    @Test
    fun t63_peopleOldDay() =
        feedShot("63_people_old_day", ThemeMode.LIGHT, FeedKind.PEOPLE, samplePeople(3, LocalDate.now().minusDays(1)), FeedStatus.UNREACHABLE,
            expect = listOf("These are from", "Can't update"))

    @Test
    fun t64_peopleNotSetUp() = feedShot("64_people_not_set_up", ThemeMode.LIGHT, FeedKind.PEOPLE, null, FeedStatus.NOT_SET_UP, expect = listOf("Set up"), reject = listOf("Dana Levin"))

    @Test
    fun t65_netWorthLight() = feedShot("65_net_worth_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.NET_WORTH)

    @Test
    fun t66_netWorthDark() = feedShot("66_net_worth_dark", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12), view = MoneyView.NET_WORTH)

    @Test
    fun t67_portfolioLight() = feedShot("67_portfolio_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.PORTFOLIO)

    @Test
    fun t68_portfolioDarkHidden() =
        feedShot("68_portfolio_dark_hidden", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12), view = MoneyView.PORTFOLIO, hide = true,
            expect = listOf(com.baer.hado.feed.MoneyFormat.HIDDEN), reject = listOf("$632,145"))

    @Test
    fun t69_moneyRefusedToken() = feedShot("69_money_bad_token", ThemeMode.DARK, FeedKind.MONEY, null, FeedStatus.BAD_TOKEN,
        expect = listOf("accept the widget token"), reject = listOf("$632,145"))

    /** The tabs and the eye, tapped on the placed widget. Logged as "feed tap". */
    @Test
    fun t70_moneyTaps() = feedShot(
        "70_money_before_taps", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.NET_WORTH,
        afterCapture = { widgetView ->
            tapText(widgetView, "Portfolio")
            val switched = waitForText(widgetView, "total gain")
            Log.i(TAG, "feed tap portfolio tab: " + if (switched) "PASS" else "FAIL")
            capture("71_money_after_tab")
            device.findObject(By.desc("Hide amounts"))?.click()
            var hidden = waitForText(widgetView, com.baer.hado.feed.MoneyFormat.HIDDEN)
            // And they stay hidden once Glance's own session has drawn too.
            Thread.sleep(4000)
            hidden = hidden && !onWidget(widgetView, "$632,145")
            Log.i(TAG, "feed tap hide amounts: " + if (hidden && FeedStore(context).hideAmounts) "PASS" else "FAIL")
            capture("72_money_after_eye")
            FeedStore(context).hideAmounts = false
        }
    )

    @Test
    fun t76_homeLight() = feedShot("76_home_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME,
        expect = listOf("Sample Checking", "$8,412", "Covered 45 days", "Lowest point", "$2,513 on", "Coming up", "Balance after", "Sample Electric"), reject = listOf("Transfers to make", "to look at", "Add a check"))

    @Test
    fun t77_homeDarkNeedsTransfer() = feedShot("77_home_dark_transfer", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12, home = "short"), view = MoneyView.HOME,
        expect = listOf("Transfer needed", "-$1,240 on", "2 to look at", "Transfers to make", "From Sample Savings", "On the way"), reject = listOf("Covered"))

    @Test
    fun t78_homeHidden() = feedShot("78_home_hidden", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME, hide = true,
        expect = listOf(com.baer.hado.feed.MoneyFormat.HIDDEN, "Covered 45 days", "Lowest point", "Sample Electric"), reject = listOf("$8,412", "$2,513", "Balance after"))

    @Test
    fun t79_homeFromOlderMoney() = feedShot("79_home_older_money", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, home = "absent"), view = MoneyView.HOME,
        expect = listOf("send the Home view yet"), reject = listOf("Coming up"))

    /** No tab picked yet: Home when Money sends it, Net worth from a Money without it. */
    @Test
    fun t80_homeIsTheFirstView() {
        feedShot("80_first_view_home", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = null, expect = listOf("Coming up"), reject = listOf("Breakdown"))
        feedShot("81_first_view_older_money", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, home = "absent"), view = null, expect = listOf("Assets"), reject = listOf("Coming up"))
    }

    @Test
    fun t82_homeTab() = feedShot(
        "82_before_home_tab", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.PORTFOLIO,
        afterCapture = { widgetView ->
            tapText(widgetView, "Home")
            val switched = waitForText(widgetView, "Coming up")
            Log.i(TAG, "feed tap home tab: " + if (switched) "PASS" else "FAIL")
            capture("83_after_home_tab")
        }
    )

    /** Checks written and not cashed, as Money 0.40.0 sends them, and the way to add one. */
    @Test
    fun t96_checksLight() = feedShot("96_checks_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = MoneyView.HOME,
        expect = listOf("Checks", "3 checks not cashed, $1,875", "1042 to Sample Plumber", "Sample Bank checking", "Clears ", "$425", "Sample School", "Sample credit line", "Out since ", "$1,200", "Written ", "Add a check", "Check photo"),
        reject = listOf("Dana", "Expected to clear", "not cashed yet"))

    /** A Money that does not say which account a check is written from keeps the longer line about the day. */
    @Test
    fun t96a_checksWithoutAccountsLight() = feedShot("96a_checks_without_accounts_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "older"), view = MoneyView.HOME,
        expect = listOf("1042 to Sample Plumber", "Expected to clear", "Sample School", "not cashed yet"),
        reject = listOf("Sample credit line", "Clears ", "Out since "))

    @Test
    fun t97_checksDarkHidden() = feedShot("97_checks_dark_hidden", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = MoneyView.HOME, hide = true,
        expect = listOf("3 checks not cashed", "1042 to Sample Plumber", "Sample credit line", com.baer.hado.feed.MoneyFormat.HIDDEN, "Add a check", "Check photo"), reject = listOf("$1,875", "$425", "$1,200"))

    /** No check is out: only the heading and the way to add one. A Money from before checks shows neither. */
    @Test
    fun t98_checksNoneAndOlderMoney() {
        feedShot("98_checks_none", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "none"), view = MoneyView.HOME,
            expect = listOf("Checks", "None out", "Add a check", "Check photo", "Coming up"), reject = listOf("not cashed"),
            afterCapture = { widgetView ->
                // The tap hands Money's address to the browser. Which page it asks for is checked in FeedTest;
                // the system only tells the site here.
                val before = shell("dumpsys activity activities", log = false).contains("dat=https://money.example.com")
                tapText(widgetView, "Add a check")
                var opened = false
                repeat(20) {
                    if (!opened) {
                        Thread.sleep(500)
                        opened = shell("dumpsys activity activities", log = false).contains("dat=https://money.example.com")
                    }
                }
                Log.i(TAG, "feed tap add check: before=$before opened=$opened " + if (!before && opened) "PASS" else "FAIL")
                device.pressBack()
                device.pressHome()
            })
        feedShot("99_checks_older_money", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME,
            expect = listOf("Coming up"), reject = listOf("Add a check", "Check photo", "Checks"))
    }

    /** A widget wide enough for the icon beside each tab's word, and the tap on the button for a picture of a check. */
    @Test
    fun t9a_wideTabsAndCheckPhoto() = feedShot("9a_home_wide", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = MoneyView.HOME,
        widthDp = 400, expect = listOf("Home", "Net worth", "Portfolio", "Cards", "Add a check", "Check photo", "Covered 45 days"),
        afterCapture = { widgetView ->
            // Which page the tap asks for is checked in FeedTest; here, that Money opens inside this app.
            val before = viewStarts()
            tapText(widgetView, "Check photo")
            var after = before
            repeat(20) {
                if (after == before) {
                    Thread.sleep(500)
                    after = viewStarts()
                }
            }
            Log.i(TAG, "feed tap check photo: starts before=$before after=$after " + if (after > before) "PASS" else "FAIL")
            var inApp = false
            repeat(20) {
                if (!inApp) {
                    Thread.sleep(500)
                    inApp = pageWindow().let { it.size > 1 && it.any { a -> !a.startsWith(context.packageName) } }
                }
            }
            Thread.sleep(3000)
            Log.i(TAG, "feed tap page window: ${pageWindow()} " + if (inApp) "PASS" else "FAIL")
            capture("9a2_page_window")
            var presses = 0
            while (pageWindow().isNotEmpty() && presses < 3) {
                device.pressBack()
                presses++
                Thread.sleep(1500)
            }
            Log.i(TAG, "feed tap back from the page: presses=$presses left=${pageWindow()} " + if (pageWindow().isEmpty()) "PASS" else "FAIL")
            device.pressHome()
        })

    /** The activities in the task of the app's page window, top first, as package/class. Empty when it is closed. */
    private fun pageWindow(): List<String> {
        val records = Regex("Hist\\s+#\\d+: ActivityRecord\\{\\S+ u\\d+ (\\S+) t(\\d+)")
            .findAll(shell("dumpsys activity activities", log = false)).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val task = records.firstOrNull { it.first.contains("FeedPageActivity") }?.second ?: return emptyList()
        return records.filter { it.second == task }.map { it.first }
    }

    /** How often the system was asked to show a page of the sample Money address. */
    private fun viewStarts(): Int =
        Regex("START u0 \\{act=android\\.intent\\.action\\.VIEW dat=https://money\\.example\\.com")
            .findAll(shell("logcat -d -s ActivityTaskManager:I", log = false)).count()

    /** A viewer's answer: Money keeps Net worth and Portfolio back, and the widget has no tabs for them. */
    @Test
    fun t9b_viewerSeesHomeAndCardsOnly() {
        feedShot("9b_viewer_home", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "some", viewer = true), view = null,
            expect = listOf("Home", "Cards", "Sample Checking", "$8,412", "Checks"), reject = listOf("Net worth", "Portfolio", "$1,241,376", "$632,145"),
            afterCapture = { widgetView ->
                tapText(widgetView, "Cards")
                val switched = waitForText(widgetView, "Owed on cards")
                Thread.sleep(1000)
                capture("9c_viewer_cards")
                val clean = !onWidget(widgetView, "Net worth") && !onWidget(widgetView, "Portfolio")
                Log.i(TAG, "feed tap viewer cards tab: switched=$switched clean=$clean " + if (switched && clean) "PASS" else "FAIL")
            })
        // A tab picked before the views were taken away does not bring them back.
        feedShot("9d_viewer_after_portfolio", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12, viewer = true), view = MoneyView.PORTFOLIO,
            expect = listOf("Home", "Cards", "Sample Checking"), reject = listOf("Net worth", "Portfolio", "total gain", "No portfolio"))
    }

    /** The person's own choices for the Money widget: the tabs, their order, what Home holds, and the look. */
    @Test
    fun t9e_moneyOwnChoices() {
        val tabs = MoneyLook(
            order = listOf(MoneyPart.CARDS, MoneyPart.HOME, MoneyPart.WORTH, MoneyPart.PORTFOLIO),
            off = setOf(MoneyPart.PORTFOLIO), textSize = FeedTextSize.LARGE, background = 0.5f
        )
        // Cards was put first, so a widget nobody tapped opens on it; Portfolio is switched off.
        feedShot("9e_money_own_tabs", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = null, moneyLook = tabs,
            expect = listOf("Cards", "Home", "Net worth", "Owed on cards"), reject = listOf("Portfolio", "Sample Checking"))
        // A tab switched off does not come back through an old tap on it.
        feedShot("9f_money_own_tabs_old_tap", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = MoneyView.PORTFOLIO, moneyLook = tabs,
            expect = listOf("Owed on cards"), reject = listOf("Portfolio", "total gain"))
        // Home without the checks section and the check buttons, small text.
        feedShot("9g_money_own_home", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12, checks = "some"), view = MoneyView.HOME,
            moneyLook = MoneyLook(checks = false, checkButtons = false, textSize = FeedTextSize.SMALL),
            expect = listOf("Sample Checking", "Coming up"), reject = listOf("Add a check", "Check photo", "1042 to Sample Plumber"))
        // The first tab chosen in the settings, on a widget nobody tapped.
        feedShot("9h_money_first_tab", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = null,
            moneyLook = MoneyLook(first = MoneyPart.PORTFOLIO),
            expect = listOf("Home", "Net worth", "Portfolio", "Cards", "total gain"), reject = listOf("Sample Checking"))
    }

    /** The person's own choices for the People widget: which lines, how many people, and the look. */
    @Test
    fun t9i_peopleOwnChoices() = feedShot("9i_people_own_choices", ThemeMode.LIGHT, FeedKind.PEOPLE, samplePeople(5),
        peopleLook = PeopleLook(know = false, owe = false, maxPeople = 2, textSize = FeedTextSize.LARGE, background = 0.6f),
        expect = listOf("Dana Levin", "How the move to the new place went", "Sam Ortiz", "3 more people in People"),
        reject = listOf("Starts a new role on Monday", "The book from October", "Priya Raman"))

    @Test
    fun t84_cardsLight() = feedShot("84_cards_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.CARDS,
        expect = listOf("Owed on cards", "$4,318", "$2,340 spent this month", "$2,105 by this day last month", "$311 pending in 4 charges", "Next due", "Sample Travel \u2022\u20221234", "Sample Store"))

    @Test
    fun t85_cardsDarkHidden() = feedShot("85_cards_dark_hidden", ThemeMode.DARK, FeedKind.MONEY, sampleMoney(12), view = MoneyView.CARDS, hide = true,
        expect = listOf(com.baer.hado.feed.MoneyFormat.HIDDEN, "4 charges pending", "Sample Travel \u2022\u20221234"), reject = listOf("$4,318", "spent this month", "$2,518"))

    /** A short widget's worth of cards, so the payment and the refund rows are in the picture. */
    @Test
    fun t95_cardPaymentAndRefund() = feedShot("95_cards_payment_refund", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, oneCard = true), view = MoneyView.CARDS,
        expect = listOf("Recent", "Sample Card Payment", "$1,500", "Payment", "Sample Returns", "+$46", "Refund"), reject = listOf("-$1,500", "+$1,500"))

    @Test
    fun t86_cardsFromOlderMoney() = feedShot("86_cards_older_money", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12, cards = false), view = MoneyView.CARDS,
        expect = listOf("send the Cards view yet"), reject = listOf("Owed on cards"))

    /** The Cards tab, then the refresh button: the circle turns while the read runs, and the button comes back. */
    @Test
    fun t87_cardsTabAndRefreshSpinner() = feedShot(
        "87_before_cards_tab", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME,
        afterCapture = { widgetView ->
            tapText(widgetView, "Cards")
            val switched = waitForText(widgetView, "Owed on cards")
            Log.i(TAG, "feed tap cards tab: " + if (switched) "PASS" else "FAIL")
            capture("88_after_cards_tab")
            spinnerCheck("money", widgetView, "89_money_refreshing")
        }
    )

    /** How the turning circle sits in the header, light and dark. */
    @Test
    fun t92_spinnerLook() {
        feedShot("92_money_turning_light", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME, turning = true,
            afterCapture = { v -> Log.i(TAG, "refresh spinner look light: " + if (onWidget(v, "ProgressBar")) "PASS" else "FAIL") })
        feedShot("93_people_turning_dark", ThemeMode.DARK, FeedKind.PEOPLE, samplePeople(5), turning = true,
            afterCapture = { v -> Log.i(TAG, "refresh spinner look dark: " + if (onWidget(v, "ProgressBar")) "PASS" else "FAIL") })
        // And it is gone on the next plain draw.
        feedShot("94_money_not_turning", ThemeMode.LIGHT, FeedKind.MONEY, sampleMoney(12), view = MoneyView.HOME,
            afterCapture = { v -> Log.i(TAG, "refresh spinner look none: " + if (!onWidget(v, "ProgressBar")) "PASS" else "FAIL") })
    }

    @Test
    fun t90_todoRefreshSpinner() = widgetShot(
        "90_widget_before_refresh", ThemeMode.LIGHT, WidgetSettings.Layout.AGENDA,
        afterCapture = { widgetView -> spinnerCheck("todo", widgetView, "91_todo_refreshing") }
    )

    private fun spinnerCheck(label: String, widgetView: android.view.View, shot: String) {
        fun button(): android.graphics.Rect? {
            var box: android.graphics.Rect? = null
            instrumentation.runOnMainSync { box = findDescription(widgetView, "Refresh") }
            return box
        }
        val at = button()
        if (at == null) {
            Log.i(TAG, "refresh spinner $label: no refresh button on the widget FAIL")
            return
        }
        device.click(at.centerX(), at.centerY())
        var shown = false
        for (i in 0 until 80) {
            Thread.sleep(75)
            if (onWidget(widgetView, "ProgressBar")) { shown = true; break }
        }
        val buttonWhileTurning = button() != null
        if (shown) capture(shot)
        var gone = false
        for (i in 0 until 120) {
            if (!onWidget(widgetView, "ProgressBar")) { gone = true; break }
            Thread.sleep(500)
        }
        Thread.sleep(1500)
        val back = button() != null && !onWidget(widgetView, "ProgressBar")
        Log.i(
            TAG,
            "refresh spinner $label: shown=$shown buttonWhileTurning=$buttonWhileTurning gone=$gone buttonBack=$back " +
                "after=${listOf("Can't update", "Updated").firstOrNull { onWidget(widgetView, it) }} " +
                if (shown && !buttonWhileTurning && gone && back) "PASS" else "FAIL"
        )
    }

    private fun findDescription(view: android.view.View, description: String): android.graphics.Rect? {
        if (view.isShown && view.contentDescription?.toString() == description) {
            val at = IntArray(2)
            view.getLocationOnScreen(at)
            return android.graphics.Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) findDescription(view.getChildAt(i), description)?.let { return it }
        }
        return null
    }

    @Test
    fun t73_moneySettingsLight() = feedSettingsShot("73_money_settings_light", ThemeMode.LIGHT, FeedKind.MONEY)

    @Test
    fun t74_peopleSettingsDark() = feedSettingsShot("74_people_settings_dark", ThemeMode.DARK, FeedKind.PEOPLE)

    /** The fullest feeds the app accepts, against the size limit of one widget update. */
    @Test
    fun t75_feedWidgetSizes() = safely("75_feed_sizes") {
        val store = FeedStore(context)
        store.save(FeedKind.PEOPLE, "https://people.example.com", "test")
        store.save(FeedKind.MONEY, "https://money.example.com", "test")
        store.saveAnswer(FeedKind.PEOPLE, samplePeople(60, long = true))
        store.saveAnswer(FeedKind.MONEY, sampleMoney(60, home = "short", coming = 60))
        val limit = com.baer.hado.widget.RowBudget.SHRINK_ABOVE_BYTES
        val cases = listOf(
            Triple("people", PeopleWidget(), null), Triple("net worth", MoneyWidget(), MoneyView.NET_WORTH),
            Triple("portfolio", MoneyWidget(), MoneyView.PORTFOLIO), Triple("home", MoneyWidget(), MoneyView.HOME),
            Triple("cards", MoneyWidget(), MoneyView.CARDS)
        )
        for ((label, widget, view) in cases) {
            val state = mutablePreferencesOf(FeedWidgetKeys.RENDER_STAMP_KEY to 1L)
            if (view != null) state[FeedWidgetKeys.MONEY_VIEW_KEY] = view.name
            val views = runBlocking {
                widget.compose(context, options = widgetOptions(), size = DpSize(WIDGET_WIDTH_DP.dp, WIDGET_HEIGHT_DP.dp), state = state)
            }
            val parcel = android.os.Parcel.obtain()
            views.writeToParcel(parcel, 0)
            val bytes = parcel.dataSize()
            parcel.recycle()
            Log.i(TAG, "update size feed $label full: $bytes bytes " + if (bytes in 1..limit) "PASS" else "FAIL")
        }
    }

    private fun feedSettingsShot(name: String, mode: ThemeMode, kind: FeedKind) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        FeedStore(context).save(kind, "https://${kind.host}.example.com", "test")
        withActivity(FeedSettingsActivity.intent(context, kind).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)) {
            settle()
            capture(name)
        }
    }

    private fun feedShot(
        name: String, mode: ThemeMode, kind: FeedKind, json: String?, status: FeedStatus = FeedStatus.OK,
        view: MoneyView? = null, hide: Boolean = false, expect: List<String> = emptyList(), reject: List<String> = emptyList(),
        turning: Boolean = false, widthDp: Int = WIDGET_WIDTH_DP,
        peopleLook: PeopleLook = PeopleLook(), moneyLook: MoneyLook = MoneyLook(),
        afterCapture: ((android.view.View) -> Unit)? = null
    ) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        val store = FeedStore(context)
        // Every picture says how the widget is set, so one test's choices never reach the next.
        store.peopleLook = peopleLook
        store.moneyLook = moneyLook
        store.disconnect(kind)
        if (status != FeedStatus.NOT_SET_UP) store.save(kind, "https://${kind.host}.example.com", "test")
        if (json != null) store.saveAnswer(kind, json)
        if (status != FeedStatus.OK && status != FeedStatus.NOT_SET_UP) store.saveFailure(kind, status)
        store.hideAmounts = hide
        val placed = kind in feedWidgetIds
        val appWidgetId = feedWidgetIds.getOrPut(kind) {
            bindProvider(if (kind == FeedKind.PEOPLE) PeopleWidgetReceiver::class.java else MoneyWidgetReceiver::class.java)
        }
        // Binding starts a real read of the made-up address; put the sample back after it has failed.
        if (!placed) Thread.sleep(8000)
        // The widget lays its tabs out for the width the launcher reports.
        AppWidgetManager.getInstance(context).updateAppWidgetOptions(appWidgetId, widgetOptions(widthDp))
        if (json != null) store.saveAnswer(kind, json)
        if (status != FeedStatus.OK && status != FeedStatus.NOT_SET_UP) store.saveFailure(kind, status)
        val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
        runBlocking {
            if (view != null) updateAppWidgetState(context, glanceId) { it[FeedWidgetKeys.MONEY_VIEW_KEY] = view.name }
            // No view asked for: as on a widget whose tabs were never tapped.
            else if (kind == FeedKind.MONEY) updateAppWidgetState(context, glanceId) { it.remove(FeedWidgetKeys.MONEY_VIEW_KEY) }
            // As right after a tap on refresh, without a read: the circle stays for the picture.
            if (turning) com.baer.hado.widget.RefreshSpinner.start(context, glanceId, FeedWidgetKeys.REFRESHING_UNTIL_KEY)
            else updateAppWidgetState(context, glanceId) { it.remove(FeedWidgetKeys.REFRESHING_UNTIL_KEY) }
            publishFeedWidget(if (kind == FeedKind.PEOPLE) PeopleWidget() else MoneyWidget(), context, glanceId)
        }
        Thread.sleep(2000)
        val density = context.resources.displayMetrics.density
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        withActivity(intent) { activity ->
            settle()
            var hosted: android.view.View? = null
            instrumentation.runOnMainSync {
                val container = FrameLayout(activity).apply {
                    setBackgroundColor(Color.rgb(0x5B, 0x6B, 0x7A))
                    isClickable = true
                }
                val manager = AppWidgetManager.getInstance(context)
                val widgetView = widgetHost!!.createView(activity, appWidgetId, manager.getAppWidgetInfo(appWidgetId))
                container.addView(
                    widgetView,
                    FrameLayout.LayoutParams((widthDp * density).toInt(), (WIDGET_HEIGHT_DP * density).toInt(), Gravity.CENTER)
                )
                hosted = widgetView
                activity.addContentView(
                    container, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
            }
            settle()
            Thread.sleep(2000)
            capture(name)
            instrumentation.runOnMainSync {
                val tree = dumpTree(hosted!!, 0)
                val rows = Regex("adapterCount=(\\d+)").find(tree)?.groupValues?.get(1)
                val failed = tree.contains("Can't show content") || tree.contains("can't show", ignoreCase = true)
                Log.i(TAG, "widget render $name: rows=$rows errorView=$failed " + if (!failed) "PASS" else "FAIL")
            }
            val missing = expect.filterNot { onWidget(hosted!!, it) }
            val left = reject.filter { onWidget(hosted!!, it) }
            // The widget's own background, above the header: the host adds 8 dp around the widget itself.
            var x = 0
            var y = 0
            instrumentation.runOnMainSync {
                val at = IntArray(2)
                hosted!!.getLocationOnScreen(at)
                x = at[0] + hosted!!.width / 2
                y = at[1] + (14 * density).toInt()
            }
            val dark = instrumentation.uiAutomation.takeScreenshot()?.let { Color.luminance(it.getPixel(x, y)) < 0.4f }
            val themed = dark == (mode == ThemeMode.DARK)
            Log.i(TAG, "feed content $name: missing=$missing left=$left dark=$dark " + if (missing.isEmpty() && left.isEmpty() && themed) "PASS" else "FAIL")
            afterCapture?.invoke(hosted!!)
        }
    }

    private fun tapText(view: android.view.View, text: String) {
        var box: android.graphics.Rect? = null
        instrumentation.runOnMainSync { box = findText(view, text) }
        val at = box ?: error("$text not on the widget")
        device.click(at.centerX(), at.centerY())
    }

    private fun onWidget(view: android.view.View, text: String): Boolean {
        var found = false
        instrumentation.runOnMainSync { found = dumpTree(view, 0).contains(text) }
        return found
    }

    private fun waitForText(view: android.view.View, text: String): Boolean {
        repeat(20) {
            Thread.sleep(500)
            if (onWidget(view, text)) return true
        }
        return false
    }

    /** People nobody knows, with the kinds of lines the feed has. */
    private fun samplePeople(count: Int, day: LocalDate = LocalDate.now(), long: Boolean = false): String {
        val names = listOf("Dana Levin", "Sam Ortiz", "Priya Raman", "Theo Lindqvist", "Marguerite Van der Hoeven-Castellanos")
        val events = listOf("Coffee", "Trail planning", "Weekly sync", null, "Lunch at the harbor")
        val filler = if (long) " and a good deal more detail that keeps going".repeat(4) else ""
        val people = (0 until count).map { i ->
            mapOf<String, Any?>(
                "id" to java.util.UUID(0, i + 1L).toString(),
                "name" to names[i % names.size] + if (i >= names.size) " ${i + 1}" else "",
                "at" to if (i % 5 == 3) null else day.atTime(9 + i % 9, 30).atZone(java.time.ZoneId.systemDefault()).toOffsetDateTime().toString(),
                "event" to events[i % events.size],
                "ask" to when (i % 5) {
                    0 -> listOf(mapOf<String, Any?>("kind" to "ask", "text" to "How the move to the new place went$filler"), mapOf<String, Any?>("kind" to "owe", "text" to "The book from October$filler"))
                    1 -> listOf(mapOf<String, Any?>("kind" to "owe", "text" to "The trail map and the list of what everyone brings on the trip in June$filler"))
                    2 -> listOf(mapOf<String, Any?>("kind" to "reply", "text" to "Re: agenda for Thursday$filler"))
                    else -> emptyList<Map<String, Any?>>()
                },
                "know" to when {
                    long -> (1..3).map { mapOf<String, Any?>("text" to "Something worth knowing, number $it$filler") }
                    i % 5 == 0 -> listOf(mapOf<String, Any?>("text" to "Starts a new role on Monday"), mapOf<String, Any?>("text" to "Birthday in 3 days"))
                    i % 5 == 4 -> listOf(mapOf<String, Any?>("text" to "Prefers a quiet table"))
                    else -> emptyList<Map<String, Any?>>()
                },
                "private" to if (i % 5 == 1) 1 else 0
            )
        }
        return gson.toJson(mapOf<String, Any?>("v" to 1, "date" to day.toString(), "people" to people))
    }

    /** [home]: "covered", "short" (a transfer is needed) or "absent" (a Money from before the Home view). */
    private fun sampleMoney(
        positions: Int, home: String = "covered", coming: Int = 9, cards: Boolean = true, oneCard: Boolean = false, checks: String = "absent",
        viewer: Boolean = false
    ): String {
        val today = LocalDate.now()
        val short = home == "short"
        val names = listOf("Sample Electric", "Sample Mortgage", "Sample Card", "Sample Water", "Sample Insurance", "Sample Internet")
        var balance = 841_200L
        val rows = (1..coming).map { i ->
            val pay = i % 4 == 0
            val amount = if (pay) 520_000L else -(60_000L + 37_000L * (i % 5)) * (if (short) 3 else 1)
            balance += amount
            mapOf<String, Any?>(
                "on" to today.plusDays(1L + i * 2).toString(), "label" to if (pay) "Sample Paycheck" else names[(i - 1) % names.size],
                "amount" to amount, "balance" to balance, "kind" to if (pay) "item" else "bill", "estimate" to (i % 3 == 0)
            )
        }
        val homePart: Map<String, Any?>? = if (home == "absent") null else mapOf<String, Any?>(
            "checking" to mapOf<String, Any?>("name" to "Sample Checking", "balance" to 841_200, "at" to java.time.OffsetDateTime.now().minusHours(2).toString()),
            "horizon" to 45, "minimum" to 100_000,
            "lowest" to mapOf<String, Any?>("on" to today.plusDays(9).toString(), "amount" to if (short) -124_000 else 251_300),
            "needsTransfer" to short,
            "points" to (0..45).map { i ->
                val dip = if (short) 965_200 else 589_900
                mapOf<String, Any?>("on" to today.plusDays(i.toLong()).toString(), "low" to 841_200 - (dip * Math.abs(Math.sin(i / 5.7))).toLong() + (if (i > 14) 300_000 else 0))
            },
            "transfers" to (if (short) (1..(if (coming > 20) 5 else 1)).map {
                mapOf<String, Any?>("from" to "Sample Savings", "amount" to 300_000 * it, "sendOn" to today.plusDays(5L + it).toString(), "neededOn" to today.plusDays(8L + it).toString(), "late" to (it == 2))
            } else emptyList<Map<String, Any?>>()),
            "onTheWay" to (if (short) (1..(if (coming > 20) 5 else 1)).map {
                mapOf<String, Any?>("from" to "Sample Brokerage", "amount" to 150_000 * it, "expectedOn" to today.plusDays(it.toLong()).toString(), "overdue" to (it == 2))
            } else emptyList<Map<String, Any?>>()),
            "coming" to rows, "more" to 6, "attention" to if (short) 2 else 0
        ) + when (checks) {
            // As Money sends them: positive amounts, a first name for who entered it, which the widget does not show.
            // "some": Money 0.47.0, with the account each check is written from. "older": before that.
            "some", "older" -> mapOf<String, Any?>("checks" to mapOf<String, Any?>("total" to 187_500, "checkingTotal" to 67_500, "count" to 3, "out" to listOf(
                mapOf<String, Any?>("payee" to "Sample Plumber", "amount" to 42_500, "writtenOn" to today.minusDays(2).toString(), "expectedOn" to today.plusDays(3).toString(), "number" to "1042", "by" to "Dana", "stale" to false, "account" to "Sample Bank checking"),
                mapOf<String, Any?>("payee" to "Sample School", "amount" to 120_000, "writtenOn" to today.minusDays(70).toString(), "expectedOn" to null, "number" to null, "by" to "Dana", "stale" to true, "account" to "Sample credit line"),
                mapOf<String, Any?>("payee" to "Sample Gardener", "amount" to 25_000, "writtenOn" to today.minusDays(1).toString(), "expectedOn" to null, "number" to "1043", "by" to null, "stale" to false, "account" to "Sample Bank checking")
            ).map { if (checks == "older") it - "account" else it }))
            "none" -> mapOf<String, Any?>("checks" to mapOf<String, Any?>("total" to 0, "count" to 0, "out" to emptyList<Any?>()))
            else -> emptyMap()
        }
        val points = (0..89).map { i ->
            val wave = Math.sin(i / 7.0) * 900_000 + i * 45_000
            mapOf<String, Any?>("on" to today.minusDays(89L - i).toString(), "net" to 120_000_000 + wave.toLong())
        }
        val net = points.last()["net"] as Long
        val all = gson.toJson(
            (if (homePart == null) emptyMap<String, Any?>() else mapOf<String, Any?>("home" to homePart)) +
                (if (cards) mapOf<String, Any?>("cards" to sampleCards(today, full = coming > 20, oneCard = oneCard)) else emptyMap<String, Any?>()) + mapOf<String, Any?>(
                "v" to 1,
                "worth" to mapOf<String, Any?>(
                    "net" to net, "assets" to net + 41_250_000, "debts" to 41_250_000, "points" to points,
                    "groups" to listOf("Cash", "Investments", "Retirement", "Property").mapIndexed { i, n -> mapOf<String, Any?>("name" to n, "value" to 9_000_000L * (i + 1)) } +
                        listOf(mapOf<String, Any?>("name" to "Cards", "value" to 1_250_000, "owed" to true), mapOf<String, Any?>("name" to "Mortgage", "value" to 40_000_000, "owed" to true))
                ),
                "portfolio" to mapOf<String, Any?>(
                    "value" to 63_214_500, "dayChange" to -412_300, "dayPct" to -0.0065, "gain" to 9_120_000, "gainPct" to 0.1686,
                    "positions" to (1..positions).map {
                        mapOf<String, Any?>("ticker" to "TST$it", "name" to "Sample Total Market Index Fund $it", "value" to 9_000_000L / it, "dayPct" to if (it % 3 == 0) -0.011 else 0.004 * it)
                    },
                    "more" to 7
                )
            )
        )
        if (!viewer) return all
        // As Money answers a viewer: the two parts as null, and named in "hidden".
        val answer = com.google.gson.JsonParser.parseString(all).asJsonObject
        answer.add("worth", com.google.gson.JsonNull.INSTANCE)
        answer.add("portfolio", com.google.gson.JsonNull.INSTANCE)
        answer.add("hidden", com.google.gson.JsonArray().apply { add("worth"); add("portfolio") })
        return answer.toString()
    }

    private fun sampleCards(today: LocalDate, full: Boolean, oneCard: Boolean = false): Map<String, Any?> {
        val shops = listOf("Sample Bakery", "Sample Grocer", "Sample Fuel", "Sample Books", "Sample Diner", "Sample Hardware")
        val list = listOf(
            mapOf<String, Any?>("name" to "Sample Travel", "last4" to "1234", "balance" to 251_800, "pending" to 21_050, "statement" to 198_000, "dueOn" to today.plusDays(9).toString(), "month" to 140_000),
            mapOf<String, Any?>("name" to "Sample Cashback", "last4" to "5678", "balance" to 180_000, "pending" to 10_000, "month" to 94_000),
            mapOf<String, Any?>("name" to "Sample Store", "balance" to 0, "pending" to 0, "month" to 0)
        )
        return mapOf(
            "asOf" to today.toString(), "owed" to 431_800, "pending" to 31_050, "pendingCount" to 4, "month" to 234_000, "lastMonth" to 210_500,
            "cards" to if (full) (1..12).map { list[it % 3] + mapOf<String, Any?>("name" to "Sample Card Number $it With A Long Name") } else if (oneCard) list.take(1) else list,
            "recent" to (1..(if (full) 60 else 9)).map { i ->
                mapOf<String, Any?>(
                    "on" to today.minusDays((i / 3).toLong()).toString(),
                    "label" to if (i == 2) "Sample Card Payment" else if (i == 3) "Sample Returns" else shops[i % shops.size] + " #" + (100 + i),
                    // A payment carries a minus, as Money sends it.
                    "amount" to if (i == 2) -150_000 else if (i == 3) 4_599 else -(1_250 + 3_700 * i),
                    "kind" to if (i == 2) "payment" else if (i == 3) "refund" else "charge",
                    "pending" to (i <= 1), "card" to if (i % 2 == 0) "1234" else "5678"
                )
            },
            "more" to 31
        )
    }

    private fun bindProvider(receiver: Class<*>): Int = bindProvider(ComponentName(context, receiver))

    private fun bindProvider(provider: ComponentName): Int {
        val receiver = provider.className
        val host = widgetHost ?: AppWidgetHost(context, HOST_ID).also { widgetHost = it }
        instrumentation.runOnMainSync { host.startListening() }
        val id = host.allocateAppWidgetId()
        val manager = AppWidgetManager.getInstance(context)
        var bound = manager.bindAppWidgetIdIfAllowed(id, provider, widgetOptions())
        if (!bound) {
            val automation = instrumentation.uiAutomation
            try {
                automation.adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET")
                bound = manager.bindAppWidgetIdIfAllowed(id, provider, widgetOptions())
            } finally {
                automation.dropShellPermissionIdentity()
            }
        }
        if (!bound) {
            host.deleteAppWidgetId(id)
            error("could not bind $receiver")
        }
        manager.updateAppWidgetOptions(id, widgetOptions())
        Thread.sleep(1500)
        return id
    }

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

    private fun widgetSettingsShot(
        name: String, mode: ThemeMode, scrolls: Int, scrollToText: String? = null,
        page: SettingsPageId? = null, steps: (() -> Unit)? = null
    ) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        // The settings screen only needs an id; a fake one still shows it when binding is not possible.
        val appWidgetId = boundWidgetId ?: if (bindAttempted) FAKE_WIDGET_ID else {
            try { bindWidget() } catch (t: Throwable) { Log.w(TAG, "bind failed", t); FAKE_WIDGET_ID }
        }
        saveWidgetSettings(appWidgetId, WidgetSettings.Layout.AGENDA)
        val intent = Intent(context, WidgetSettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        if (page != null) intent.putExtra(SettingsNav.EXTRA_PAGE, page.name)
        withActivity(intent) {
            settle()
            steps?.invoke()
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
            return look(By.text(text), 1200) != null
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
        syncFailed: Boolean = false,
        assigned: String = "ANYONE",
        widthDp: Int = WIDGET_WIDTH_DP,
        filter: WidgetFilter = WidgetFilter(),
        afterCapture: ((android.view.View) -> Unit)? = null
    ) = safely(name) {
        AppPreferencesManager.saveThemeMode(context, mode)
        val appWidgetId = boundWidgetId ?: if (bindAttempted) null else {
            try { bindWidget() } catch (t: Throwable) { Log.w(TAG, "bind failed, rendering detached", t); null }
        }
        val settings = saveWidgetSettings(appWidgetId ?: FAKE_WIDGET_ID, layout, showTitle, rowOrder, assigned)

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
        val w = (widthDp * density).toInt()
        val h = (WIDGET_HEIGHT_DP * density).toInt()
        val options = widgetOptions(widthDp)
        if (appWidgetId != null) AppWidgetManager.getInstance(context).updateAppWidgetOptions(appWidgetId, options)

        val size = DpSize(widthDp.dp, WIDGET_HEIGHT_DP.dp)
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
                    prefs[TodoWidgetKeys.LAST_SYNC_KEY] = System.currentTimeMillis() - 25 * 60_000L
                    prefs[TodoWidgetKeys.SYNC_FAILED_KEY] = syncFailed
                    TodoWidgetKeys.putFilter(prefs, filter)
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
                    TodoWidgetKeys.RENDER_STAMP_KEY to System.currentTimeMillis(),
                    TodoWidgetKeys.LAST_SYNC_KEY to System.currentTimeMillis() - 25 * 60_000L,
                    TodoWidgetKeys.SYNC_FAILED_KEY to syncFailed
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
                // The shared look: the header says when the lists were read, the counters carry on, and the
                // picture calendar and warning signs of the old rows are gone.
                val line = if (syncFailed) "Can't update, from " else "Updated "
                val look = mapOf(
                    "update line" to (!showTitle || tree.contains("\"$line")),
                    "counters" to (tree.contains(" open\"") || !showTitle || widthDp < WIDGET_WIDTH_DP),
                    "no picture signs" to (!tree.contains("\uD83D\uDCC5") && !tree.contains("\u26A0"))
                )
                Log.i(TAG, "widget look $name: $look " + if (look.values.all { it }) "PASS" else "FAIL")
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
        if (view is android.widget.TextView) append(" \"").append(view.text.take(80)).append("\"")
        append("\n")
        if (view is ViewGroup && depth < 26) {
            for (i in 0 until view.childCount) append(dumpTree(view.getChildAt(i), depth + 1))
        }
    }

    private fun widgetOptions(widthDp: Int = WIDGET_WIDTH_DP) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, WIDGET_HEIGHT_DP)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, WIDGET_HEIGHT_DP)
        putParcelableArrayList(
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            arrayListOf(SizeF(widthDp.toFloat(), WIDGET_HEIGHT_DP.toFloat()))
        )
    }

    private fun saveWidgetSettings(
        appWidgetId: Int,
        layout: WidgetSettings.Layout,
        showTitle: Boolean = true,
        rowOrder: List<WidgetSettings.RowElement> = WidgetSettings.RowElement.DEFAULT_ORDER,
        assigned: String = "ANYONE"
    ): WidgetSettings {
        val settings = WidgetSettings(
            layout = layout,
            rowOrder = rowOrder,
            showTitle = showTitle,
            showWidgetMic = !showTitle,
            assignedFilter = assigned,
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
    private fun shell(command: String, log: Boolean = true): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
            stream.bufferedReader().readText()
        }.also { if (log && it.isNotBlank()) Log.i(TAG, "$command -> ${it.trim()}") }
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
        private const val RELEASE_ID = "com.almond5.tasks"
        private const val MONEY_PORT = 8443
        private const val PEOPLE_PORT = 8444
        // Made up for the run; the key they go with is made by the CI job and lives for that job only.
        private const val SERVER_TOKEN = "ci-test-token"
        private const val SERVER_KEY_PASS = "ci-only"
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
        private val feedWidgetIds = mutableMapOf<FeedKind, Int>()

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
                // The end of the day: whatever hour the tests run at, this one is not late yet.
                due = "${today}T23:59:00"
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
                feedWidgetIds.values.forEach { id -> widgetHost?.deleteAppWidgetId(id) }
                instrumentation.runOnMainSync { widgetHost?.stopListening() }
            } catch (t: Throwable) {
                Log.w(TAG, "tearDown", t)
            }
        }
    }
}
