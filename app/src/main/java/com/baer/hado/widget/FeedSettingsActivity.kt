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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.SettingsSwitchRow
import com.baer.hado.ui.theme.HadoTheme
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
        setContent { HadoTheme { FeedSettingsScreen(kind, onBack = { finish() }) } }
    }

    companion object {
        private const val EXTRA_KIND = "feed_kind"

        fun intent(context: Context, kind: FeedKind): Intent = Intent(context, FeedSettingsActivity::class.java)
            // The action keeps the People and Money intents apart: extras alone don't.
            .setAction("feed_settings_${kind.name}")
            .putExtra(EXTRA_KIND, kind.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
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
private fun FeedSettingsScreen(kind: FeedKind, onBack: () -> Unit) {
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feed_settings_title, name)) },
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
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
                        placeholder = { Text("https://${kind.host}.example.com") },
                        isError = addressError,
                        supportingText = if (addressError) {
                            { Text(stringResource(R.string.feed_address_error)) }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text(stringResource(if (hasToken) R.string.feed_token_replace else R.string.feed_token)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth()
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
                                    result = FeedWidgetWorker.fetch(context, kind)
                                    busy = false
                                    FeedWidgets.redraw(context, kind)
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
                            scope.launch { FeedWidgets.redraw(context, kind) }
                        }) { Text(stringResource(R.string.feed_disconnect)) }
                    }
                }
            }
            if (kind == FeedKind.MONEY) {
                SettingsGroup(title = stringResource(R.string.feed_display)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.money_hide_amounts),
                        summary = stringResource(R.string.money_hide_amounts_desc),
                        icon = Icons.Outlined.VisibilityOff,
                        checked = hide,
                        onCheckedChange = {
                            hide = it
                            store.hideAmounts = it
                            scope.launch { FeedWidgets.redraw(context, FeedKind.MONEY) }
                        }
                    )
                }
            }
        }
    }
}
