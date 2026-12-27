package com.baer.hado.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.baer.hado.R
import com.baer.hado.feed.FeedAddress
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedParser
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import com.baer.hado.ui.components.LocalSettingsHighlight
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.SettingsLogo
import com.baer.hado.ui.components.SettingsPageChips
import com.baer.hado.ui.components.SettingsSearchField
import com.baer.hado.ui.components.SettingsSearchResults
import com.baer.hado.ui.components.SettingsSwitchRow
import com.baer.hado.ui.components.settingsHighlight
import com.baer.hado.ui.settings.SettingsArea
import com.baer.hado.ui.settings.SettingsNav
import com.baer.hado.ui.settings.SettingsPageId
import com.baer.hado.ui.settings.ThemeModeHost
import com.baer.hado.ui.settings.logo
import com.baer.hado.ui.settings.pageChips
import com.baer.hado.ui.settings.searchSettings
import com.baer.hado.ui.theme.HadoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Address and token for the People or Money widget. Opened from the widget, its settings, or the app's settings. */
class FeedSettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val placed = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        val kind = if (placed) {
            val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider?.className
            if (provider == MoneyWidgetReceiver::class.java.name) FeedKind.MONEY else FeedKind.PEOPLE
        } else {
            FeedKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) } ?: FeedKind.PEOPLE
        }
        // Leaving without saving must not remove a widget that is being placed: it shows its own Set up button.
        if (placed) setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        val area = kind.area
        val page = SettingsPageId.named(intent.getStringExtra(SettingsNav.EXTRA_PAGE))?.takeIf { it.area == area }
        val highlight = intent.getIntExtra(SettingsNav.EXTRA_HIGHLIGHT, 0).takeIf { it != 0 }
        setContent {
            ThemeModeHost {
                HadoTheme { FeedSettingsScreen(kind, page, highlight, onBack = { finish() }) }
            }
        }
    }

    companion object {
        private const val EXTRA_KIND = "feed_kind"

        /** [page] and [highlight] open one page with one setting marked, as a search result does. */
        fun intent(context: Context, kind: FeedKind, page: SettingsPageId? = null, highlight: Int? = null): Intent =
            Intent(context, FeedSettingsActivity::class.java)
                // The action keeps the People and Money intents apart: extras alone don't.
                .setAction("feed_settings_${kind.name}")
                .putExtra(EXTRA_KIND, kind.name)
                .apply {
                    if (page != null) putExtra(SettingsNav.EXTRA_PAGE, page.name)
                    if (highlight != null) putExtra(SettingsNav.EXTRA_HIGHLIGHT, highlight)
                }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Where the widget's settings live in the settings index. */
internal val FeedKind.area: SettingsArea
    get() = if (this == FeedKind.PEOPLE) SettingsArea.PEOPLE else SettingsArea.MONEY

private val FeedKind.connectionPage: SettingsPageId
    get() = if (this == FeedKind.PEOPLE) SettingsPageId.PEOPLE_CONNECTION else SettingsPageId.MONEY_CONNECTION

private val FeedKind.contentPage: SettingsPageId
    get() = if (this == FeedKind.PEOPLE) SettingsPageId.PEOPLE_CONTENT else SettingsPageId.MONEY_CONTENT

/** The first page, as on the ToDo widget; a widget that has never read anything, or can't any more, opens where that is fixed. */
private fun FeedStore.startPage(kind: FeedKind): SettingsPageId {
    val connected = isSetUp(kind) && fetchedAt(kind) > 0 && status(kind) in setOf(FeedStatus.OK, FeedStatus.UNREACHABLE)
    return if (connected) kind.contentPage else kind.connectionPage
}

@Composable
internal fun feedName(kind: FeedKind): String =
    stringResource(if (kind == FeedKind.PEOPLE) R.string.widget_people_name else R.string.widget_money_name)

@Composable
internal fun feedStatusText(kind: FeedKind, status: FeedStatus): String {
    val name = feedName(kind)
    return when (status) {
        FeedStatus.OK -> stringResource(R.string.feed_status_ok)
        FeedStatus.NOT_SET_UP -> stringResource(R.string.feed_status_not_set_up)
        FeedStatus.UNREACHABLE -> stringResource(R.string.feed_unreachable, name)
        FeedStatus.BAD_TOKEN -> stringResource(R.string.feed_bad_token, name)
        FeedStatus.NO_FEED -> stringResource(R.string.feed_no_feed, name)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedSettingsScreen(kind: FeedKind, initialPage: SettingsPageId?, initialHighlight: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { FeedStore(context) }
    val name = feedName(kind)
    var address by rememberSaveable { mutableStateOf(store.address(kind)) }
    // Not saveable: a token should not be written to the saved instance state.
    var token by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(store.hasToken(kind)) }
    var hide by remember { mutableStateOf(store.hideAmounts) }
    var busy by remember { mutableStateOf(false) }
    var addressError by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(if (store.isSetUp(kind) && store.fetchedAt(kind) > 0) store.status(kind) else null) }

    // Short pages with chips when the widget has more than one; search finds a setting on any of them.
    val area = kind.area
    val pages = remember { pageChips(context, area) }
    var page by rememberSaveable { mutableStateOf(initialPage ?: store.startPage(kind)) }
    var query by rememberSaveable { mutableStateOf("") }
    var highlight by remember {
        mutableStateOf(initialHighlight?.let { id -> runCatching { context.getString(id) }.getOrNull() })
    }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(4500)
            highlight = null
        }
    }
    fun showing(wanted: SettingsPageId) = query.isBlank() && page == wanted

    // The widget's own choices: saved and drawn at once, there is no Save button for them.
    var peopleLook by remember { mutableStateOf(store.peopleLook) }
    var moneyLook by remember { mutableStateOf(store.moneyLook) }
    val keptByMoney = remember { store.json(FeedKind.MONEY)?.let(FeedParser::money)?.hidden.orEmpty() }
    fun savePeople(look: com.baer.hado.feed.PeopleLook) {
        peopleLook = look
        store.peopleLook = look
        FeedWidgets.requestRedraw(context, FeedKind.PEOPLE)
    }
    fun saveMoney(look: com.baer.hado.feed.MoneyLook, firstTabChanged: Boolean = false) {
        moneyLook = look
        store.moneyLook = look
        if (firstTabChanged) FeedWidgets.resetMoneyTabs(context) else FeedWidgets.requestRedraw(context, FeedKind.MONEY)
    }

    // Every page starts at its top.
    val scrollState = rememberScrollState()
    LaunchedEffect(page, query.isBlank()) { scrollState.scrollTo(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        area.logo?.let { SettingsLogo(it, sizeDp = 32) }
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.feed_settings_title, name))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
        SettingsSearchField(
            query = query,
            onQueryChange = { query = it },
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        if (query.isBlank() && pages.size > 1) {
            SettingsPageChips(
                pages = pages,
                selected = page.name,
                onSelect = { key -> SettingsPageId.named(key)?.let { page = it } }
            )
        }
        CompositionLocalProvider(LocalSettingsHighlight provides highlight) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (query.isNotBlank()) {
                val found = remember(query) { searchSettings(context, query, setOf(area)) }
                SettingsSearchResults(query = query, hits = found.map { it.hit }) { hit ->
                    found.firstOrNull { it.hit.key == hit.key }?.entry?.let { entry ->
                        page = entry.page
                        highlight = context.getString(entry.title)
                        query = ""
                    }
                }
            }
            if (showing(SettingsPageId.PEOPLE_CONTENT)) {
                PeopleContentPage(peopleLook) { savePeople(it) }
            }
            if (showing(SettingsPageId.PEOPLE_LOOK)) {
                FeedDisplayGroup(
                    textSize = peopleLook.textSize,
                    background = peopleLook.background,
                    onTextSize = { savePeople(peopleLook.copy(textSize = it)) },
                    onBackground = { savePeople(peopleLook.copy(background = it)) }
                )
            }
            if (showing(SettingsPageId.MONEY_CONTENT)) {
                MoneyTabsGroups(moneyLook, keptByMoney) { look, firstTabChanged -> saveMoney(look, firstTabChanged) }
                MoneyHomeGroup(moneyLook) { saveMoney(it) }
            }
            if (showing(SettingsPageId.MONEY_LOOK)) {
                FeedDisplayGroup(
                    textSize = moneyLook.textSize,
                    background = moneyLook.background,
                    onTextSize = { saveMoney(moneyLook.copy(textSize = it)) },
                    onBackground = { saveMoney(moneyLook.copy(background = it)) }
                )
                SettingsGroup(title = stringResource(R.string.settings_group_privacy)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.money_hide_amounts),
                        summary = stringResource(R.string.money_hide_amounts_desc),
                        icon = Icons.Outlined.VisibilityOff,
                        checked = hide,
                        onCheckedChange = {
                            hide = it
                            store.hideAmounts = it
                            FeedWidgets.requestRedraw(context, FeedKind.MONEY)
                        }
                    )
                }
            }
            if (showing(SettingsPageId.MONEY_ACTIONS)) {
                MoneyActionsPage(moneyLook) { saveMoney(it) }
            }
            if (showing(kind.connectionPage)) {
            SettingsGroup(title = stringResource(R.string.feed_connection)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        stringResource(R.string.feed_token_help, name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; addressError = false },
                        label = { Text(stringResource(R.string.feed_address)) },
                        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                        placeholder = { Text("https://${kind.host}.example.com") },
                        isError = addressError,
                        supportingText = if (addressError) {
                            { Text(stringResource(R.string.feed_address_error)) }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.settingsHighlight(stringResource(R.string.feed_address)).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text(stringResource(if (hasToken) R.string.feed_token_replace else R.string.feed_token)) },
                        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.settingsHighlight(stringResource(R.string.feed_token)).fillMaxWidth()
                    )
                    Button(
                        enabled = !busy && (hasToken || token.isNotBlank()),
                        onClick = {
                            val clean = FeedAddress.normalize(address)
                            if (clean == null) {
                                addressError = true
                            } else {
                                address = clean
                                store.save(kind, clean, token.trim().takeIf { it.isNotEmpty() })
                                token = ""
                                hasToken = true
                                busy = true
                                scope.launch {
                                    result = FeedWidgets.fetchAndRedraw(context, kind).await()
                                    busy = false
                                }
                            }
                        }
                    ) { Text(stringResource(if (busy) R.string.feed_checking else R.string.feed_save)) }
                    result?.takeIf { !busy }?.let { status ->
                        Text(
                            feedStatusText(kind, status),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (status == FeedStatus.OK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    if (hasToken && !busy) {
                        TextButton(onClick = {
                            store.disconnect(kind)
                            hasToken = false
                            result = null
                            FeedWidgets.requestRedraw(context, kind)
                        }) { Text(stringResource(R.string.feed_disconnect)) }
                    }
                }
            }
            }
        }
        }
        }
    }
}
