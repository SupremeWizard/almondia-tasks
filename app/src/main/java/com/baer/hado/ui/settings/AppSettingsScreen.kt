package com.baer.hado.ui.settings

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import android.app.LocaleManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.baer.hado.BuildConfig
import com.baer.hado.R
import com.baer.hado.data.local.AddItemPosition
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.SimpleState
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedStatus
import com.baer.hado.feed.FeedStore
import com.baer.hado.notifications.OverdueNotificationSettings
import com.baer.hado.notifications.OverdueNotificationSettingsManager
import com.baer.hado.notifications.OverdueNotificationScheduler
import com.baer.hado.ui.components.LocalSettingsHighlight
import com.baer.hado.ui.components.SettingsChoiceRow
import com.baer.hado.ui.components.SettingsDivider
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.SettingsLinkRow
import com.baer.hado.ui.components.SettingsNavRow
import com.baer.hado.ui.components.SettingsSearchField
import com.baer.hado.ui.components.SettingsSearchResults
import com.baer.hado.ui.components.SettingsSwitchRow
import com.baer.hado.ui.components.SingleChoiceDialog
import com.baer.hado.ui.components.settingsListItemColors
import com.baer.hado.ui.theme.LocalThemeMode
import com.baer.hado.widget.FeedSettingsActivity
import com.baer.hado.widget.ListIconHaSyncManager
import com.baer.hado.widget.ListIconManager
import com.baer.hado.widget.ListIconPickerDialog
import com.baer.hado.widget.ListIconPreview
import com.baer.hado.widget.TodoWidgetReceiver
import com.baer.hado.widget.TodoWidgetRefresher
import com.baer.hado.widget.TodoWidgetWorker
import com.baer.hado.widget.WidgetHttpClient
import com.baer.hado.widget.WidgetSettingsActivity
import com.baer.hado.widget.WidgetSettingsManager
import com.baer.hado.widget.area
import com.baer.hado.widget.feedStatusText
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

private data class AppLanguageOption(
    val tag: String?,
    val locale: Locale?
) {
    fun label(context: android.content.Context): String {
        if (tag.isNullOrBlank() || locale == null) {
            return context.getString(R.string.settings_language_system)
        }

        val displayName = locale.getDisplayName(locale)
        return displayName.replaceFirstChar { firstChar ->
            if (firstChar.isLowerCase()) {
                firstChar.titlecase(locale)
            } else {
                firstChar.toString()
            }
        }
    }
}

private val appLanguageOptions = listOf(
    AppLanguageOption(tag = null, locale = null),
    AppLanguageOption(tag = "en", locale = Locale.ENGLISH),
    AppLanguageOption(tag = "de", locale = Locale.GERMAN),
    AppLanguageOption(tag = "es", locale = Locale("es")),
    AppLanguageOption(tag = "fr", locale = Locale.FRENCH),
    AppLanguageOption(tag = "nl", locale = Locale("nl")),
    AppLanguageOption(tag = "pt-BR", locale = Locale("pt", "BR")),
    AppLanguageOption(tag = "ru", locale = Locale("ru")),
    AppLanguageOption(tag = "ja", locale = Locale.JAPANESE),
    AppLanguageOption(tag = "ko", locale = Locale.KOREAN),
    AppLanguageOption(tag = "zh-CN", locale = Locale.SIMPLIFIED_CHINESE)
)

/** Theme choices in the order the Theme dialog lists them. */
private val themeModeOptions = listOf(ThemeMode.DARK, ThemeMode.LIGHT, ThemeMode.SYSTEM)

@Composable
private fun themeModeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.DARK -> R.string.settings_a5_theme_dark
        ThemeMode.LIGHT -> R.string.settings_a5_theme_light
        ThemeMode.SYSTEM -> R.string.settings_a5_theme_system
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onAccountChanged: () -> Unit,
    onAddServer: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenManager = remember { TokenManager(context) }
    // Icons and notification list choices belong to the server shown in the app.
    val activeAccountId = remember { if (tokenManager.isDemoMode) null else tokenManager.activeAccountId }
    var servers by remember { mutableStateOf(tokenManager.accounts.map { it.id to it.displayName }) }
    var editServerId by remember { mutableStateOf<String?>(null) }
    var selectedLanguageTag by remember { mutableStateOf(currentAppLanguageTag(context)) }
    var notificationSettings by remember {
        mutableStateOf(OverdueNotificationSettingsManager.load(context, activeAccountId))
    }
    var notificationPermissionDenied by remember { mutableStateOf(false) }
    var showNotificationListsDialog by remember { mutableStateOf(false) }

    // Theme: saved here, applied to the running app through LocalThemeModeSetter, and redrawn on widgets.
    val providedThemeMode = LocalThemeMode.current
    val setAppThemeMode = LocalThemeModeSetter.current
    var themeMode by remember {
        mutableStateOf(providedThemeMode ?: AppPreferencesManager.loadThemeMode(context))
    }

    var addPosition by remember { mutableStateOf(AppPreferencesManager.loadAddItemPosition(context)) }
    var checkboxOnly by remember { mutableStateOf(AppPreferencesManager.loadCheckboxOnly(context)) }
    var hideCompleted by remember { mutableStateOf(AppPreferencesManager.loadHideCompleted(context)) }
    var onlyMyItems by remember { mutableStateOf(AppPreferencesManager.loadOnlyMyItems(context)) }
    var sharedLists by remember { mutableStateOf(AppPreferencesManager.loadSharedLists(context, activeAccountId)) }
    var showSharedListsDialog by remember { mutableStateOf(false) }

    var availableLists by remember { mutableStateOf<List<Triple<String, String, String?>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            notificationPermissionDenied = false
            notificationSettings = notificationSettings.copy(enabled = true)
            OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
            OverdueNotificationScheduler.reschedule(context)
        } else {
            notificationPermissionDenied = true
        }
    }

    // Read again when coming back from a widget's own screen.
    var feedStatus by remember { mutableStateOf(readFeedStatus(context)) }
    var todoWidgetIds by remember { mutableStateOf(readTodoWidgetIds(context)) }
    LifecycleResumeEffect(Unit) {
        feedStatus = readFeedStatus(context)
        todoWidgetIds = readTodoWidgetIds(context)
        onPauseOrDispose { }
    }

    // The home lists the widgets and the app's sections; each section is a short page of its own.
    var section by rememberSaveable { mutableStateOf<SettingsPageId?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var highlight by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(4500)
            highlight = null
        }
    }
    val atHome = section == null && query.isBlank()
    BackHandler(enabled = section != null || query.isNotEmpty()) {
        if (query.isNotEmpty()) query = "" else section = null
    }

    // With several ToDo widgets on the home screen, ask which one; [todoTarget] is the setting a search wants there.
    var showTodoPicker by remember { mutableStateOf(false) }
    var todoTarget by remember { mutableStateOf<SettingEntry?>(null) }
    fun openTodoWidget(appWidgetId: Int, entry: SettingEntry?) {
        context.startActivity(
            Intent(context, WidgetSettingsActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .apply {
                    if (entry != null) {
                        putExtra(SettingsNav.EXTRA_PAGE, entry.page.name)
                        putExtra(SettingsNav.EXTRA_HIGHLIGHT, entry.title)
                    }
                }
        )
    }
    fun openTodo(entry: SettingEntry?) {
        when (todoWidgetIds.size) {
            0 -> Toast.makeText(context, R.string.settings_todo_none, Toast.LENGTH_SHORT).show()
            1 -> openTodoWidget(todoWidgetIds.first(), entry)
            else -> {
                todoTarget = entry
                showTodoPicker = true
            }
        }
    }

    LaunchedEffect(Unit) {
        scope.launch {
            availableLists = fetchLists(context)
            isLoading = false
        }
    }

    LaunchedEffect(isLoading, availableLists) {
        if (isLoading) return@LaunchedEffect
        if (notificationSettings.selectedListIds.isEmpty()) return@LaunchedEffect

        val availableIds = availableLists.mapTo(mutableSetOf()) { it.first }
        val validSelectedIds = notificationSettings.selectedListIds.intersect(availableIds)
        if (validSelectedIds == notificationSettings.selectedListIds) return@LaunchedEffect

        notificationSettings = notificationSettings.copy(selectedListIds = validSelectedIds)
        OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
        OverdueNotificationScheduler.reschedule(context)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text(text = stringResource(section?.title ?: R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = { if (section != null) section = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        val scrollState = rememberScrollState()
        LaunchedEffect(section, query.isBlank()) { scrollState.scrollTo(0) }
        CompositionLocalProvider(LocalSettingsHighlight provides highlight) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (section == null) {
                SettingsSearchField(query = query, onQueryChange = { query = it })
            }

            if (section == null && query.isNotBlank()) {
                val found = remember(query) { searchSettings(context, query, SettingsArea.entries.toSet()) }
                SettingsSearchResults(query = query, hits = found.map { it.hit }) { hit ->
                    found.firstOrNull { it.hit.key == hit.key }?.entry?.let { entry ->
                        when (entry.page.area) {
                            SettingsArea.APP -> {
                                section = entry.page
                                highlight = context.getString(entry.title)
                                query = ""
                            }
                            SettingsArea.TODO -> openTodo(entry)
                            SettingsArea.PEOPLE -> context.startActivity(
                                FeedSettingsActivity.intent(context, FeedKind.PEOPLE, entry.page, entry.title)
                            )
                            SettingsArea.MONEY -> context.startActivity(
                                FeedSettingsActivity.intent(context, FeedKind.MONEY, entry.page, entry.title)
                            )
                        }
                    }
                }
            }

            if (atHome && tokenManager.isDemoMode) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.local_mode_banner),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            if (atHome) {
                // --- The three widgets, each with its own logo ---
                SettingsGroup(title = stringResource(R.string.settings_group_widgets)) {
                    SettingsNavRow(
                        title = stringResource(R.string.settings_area_todo),
                        summary = stringResource(
                            if (todoWidgetIds.isEmpty()) R.string.settings_todo_none else R.string.settings_home_todo_desc
                        ),
                        logo = R.drawable.ic_logo_todo,
                        enabled = todoWidgetIds.isNotEmpty(),
                        onClick = { openTodo(null) }
                    )
                    FeedKind.entries.forEach { kind ->
                        SettingsDivider(inset = false)
                        SettingsNavRow(
                            title = stringResource(kind.area.title),
                            summary = feedStatusText(kind, feedStatus.getValue(kind)),
                            logo = kind.area.logo,
                            onClick = { context.startActivity(FeedSettingsActivity.intent(context, kind)) }
                        )
                    }
                }

                // --- The app's own sections ---
                SettingsGroup(title = stringResource(R.string.settings_group_app)) {
                    val sections = listOf(
                        SettingsPageId.APP_APPEARANCE to stringResource(R.string.settings_home_appearance_desc),
                        SettingsPageId.APP_LISTS to stringResource(R.string.settings_home_lists_desc),
                        SettingsPageId.APP_NOTIFICATIONS to stringResource(R.string.settings_home_notifications_desc),
                        SettingsPageId.APP_SERVERS to stringResource(R.string.settings_home_servers_desc),
                        SettingsPageId.APP_ABOUT to stringResource(R.string.settings_a5_version, BuildConfig.VERSION_NAME)
                    )
                    sections.forEachIndexed { index, (page, summary) ->
                        if (index > 0) SettingsDivider()
                        SettingsNavRow(
                            title = stringResource(page.title),
                            summary = summary,
                            icon = page.icon,
                            onClick = { section = page }
                        )
                    }
                }
            }

            if (section == SettingsPageId.APP_APPEARANCE) {
            // --- Appearance --- (the page's title already says so)
            SettingsGroup(title = null) {
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_a5_theme),
                    icon = Icons.Outlined.DarkMode,
                    options = themeModeOptions,
                    selected = themeMode,
                    optionLabel = { themeModeLabel(it) },
                    onSelected = { mode ->
                        themeMode = mode
                        AppPreferencesManager.saveThemeMode(context, mode)
                        setAppThemeMode(mode)
                        TodoWidgetRefresher.requestRefreshAll(context)
                    }
                )

                SettingsDivider()

                SettingsChoiceRow(
                    title = stringResource(R.string.label_app_language),
                    icon = Icons.Outlined.Language,
                    options = appLanguageOptions,
                    // A tag set outside the app may match no option; then no radio button is selected.
                    selected = appLanguageOptions.firstOrNull { it.tag == selectedLanguageTag }
                        ?: AppLanguageOption(tag = selectedLanguageTag, locale = null),
                    optionLabel = { it.label(context) },
                    summary = languageLabel(context, selectedLanguageTag),
                    onSelected = { option ->
                        selectedLanguageTag = option.tag
                        applyAppLanguage(context, option.tag)
                    }
                )
            }

            }

            if (section == SettingsPageId.APP_LISTS) {
            // --- General ---
            SettingsGroup(title = stringResource(R.string.settings_a5_group_general)) {
                SettingsChoiceRow(
                    title = stringResource(R.string.settings_add_item_position),
                    icon = Icons.Outlined.SwapVert,
                    options = AddItemPosition.entries.toList(),
                    selected = addPosition,
                    optionLabel = { position ->
                        when (position) {
                            AddItemPosition.TOP -> stringResource(R.string.add_position_top)
                            AddItemPosition.BOTTOM -> stringResource(R.string.add_position_bottom)
                        }
                    },
                    onSelected = { position ->
                        addPosition = position
                        AppPreferencesManager.saveAddItemPosition(context, position)
                    }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_app_checkbox_only),
                    summary = stringResource(R.string.settings_app_checkbox_only_desc),
                    icon = Icons.Outlined.CheckBox,
                    checked = checkboxOnly,
                    onCheckedChange = { enabled ->
                        checkboxOnly = enabled
                        AppPreferencesManager.saveCheckboxOnly(context, enabled)
                    }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_hide_completed),
                    summary = stringResource(R.string.settings_hide_completed_desc),
                    icon = Icons.Outlined.VisibilityOff,
                    checked = hideCompleted,
                    onCheckedChange = { enabled ->
                        hideCompleted = enabled
                        AppPreferencesManager.saveHideCompleted(context, enabled)
                    }
                )
            }

            // --- Whose items show ---
            SettingsGroup(title = stringResource(R.string.settings_a5_group_people)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_only_my_items),
                    summary = stringResource(R.string.settings_only_my_items_desc),
                    icon = Icons.Outlined.Person,
                    checked = onlyMyItems,
                    onCheckedChange = { enabled ->
                        onlyMyItems = enabled
                        AppPreferencesManager.saveOnlyMyItems(context, enabled)
                    }
                )

                if (!isLoading && availableLists.isNotEmpty()) {
                    SettingsDivider()

                    SettingsLinkRow(
                        title = stringResource(R.string.settings_shared_lists),
                        summary = availableLists.filter { it.first in sharedLists }.map { it.second }
                            .ifEmpty { listOf(stringResource(R.string.settings_shared_lists_none)) }
                            .joinToString(", ") + "\n" + stringResource(R.string.settings_shared_lists_desc),
                        icon = Icons.Outlined.Groups,
                        onClick = { showSharedListsDialog = true }
                    )
                }
            }

            }

            if (section == SettingsPageId.APP_NOTIFICATIONS) {
            // --- Notifications ---
            SettingsGroup(title = null) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_overdue_notifications),
                    summary = if (notificationPermissionDenied) {
                        stringResource(R.string.settings_notifications_permission_required)
                    } else {
                        stringResource(R.string.settings_notifications_supporting)
                    },
                    icon = Icons.Outlined.Notifications,
                    checked = notificationSettings.enabled,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            if (hasNotificationPermission(context)) {
                                notificationPermissionDenied = false
                                notificationSettings = notificationSettings.copy(enabled = true)
                                OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                                OverdueNotificationScheduler.reschedule(context)
                            } else {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        } else {
                            notificationPermissionDenied = false
                            notificationSettings = notificationSettings.copy(enabled = false)
                            OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                            OverdueNotificationScheduler.reschedule(context)
                        }
                    }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_leave_to_ha),
                    summary = stringResource(R.string.settings_leave_to_ha_desc),
                    icon = Icons.Outlined.Home,
                    checked = notificationSettings.leaveToHomeAssistant,
                    onCheckedChange = { enabled ->
                        notificationSettings = notificationSettings.copy(leaveToHomeAssistant = enabled)
                        OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                        OverdueNotificationScheduler.reschedule(context)
                    }
                )

                SettingsDivider()

                SettingsChoiceRow(
                    title = stringResource(R.string.settings_notification_timing),
                    icon = Icons.Outlined.Schedule,
                    options = OverdueNotificationSettings.NotificationTiming.entries.toList(),
                    selected = notificationSettings.timing,
                    optionLabel = { stringResource(it.labelResId) },
                    onSelected = { timing ->
                        notificationSettings = notificationSettings.copy(timing = timing)
                        OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                        OverdueNotificationScheduler.reschedule(context)
                    }
                )

                SettingsDivider()

                SettingsChoiceRow(
                    title = stringResource(R.string.settings_notification_repeat),
                    icon = Icons.Outlined.Repeat,
                    options = OverdueNotificationSettings.ReminderCadence.entries.toList(),
                    selected = notificationSettings.cadence,
                    optionLabel = { stringResource(it.labelResId) },
                    onSelected = { cadence ->
                        notificationSettings = notificationSettings.copy(cadence = cadence)
                        OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                        OverdueNotificationScheduler.reschedule(context)
                    }
                )

                if (!isLoading && availableLists.isNotEmpty()) {
                    SettingsDivider()

                    SettingsLinkRow(
                        title = stringResource(R.string.settings_notification_lists),
                        summary = notificationListSummary(
                            context = context,
                            settings = notificationSettings,
                            availableLists = availableLists
                        ),
                        icon = Icons.AutoMirrored.Outlined.List,
                        onClick = { showNotificationListsDialog = true }
                    )
                }
            }

            }

            if (section == SettingsPageId.APP_LISTS) {
            // --- Lists (icons, order, hidden) ---
            if (isLoading) {
                SettingsGroup(title = stringResource(R.string.section_list_icons)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            } else if (availableLists.isNotEmpty()) {
                AppListIconsSection(availableLists = availableLists, accountId = activeAccountId)
            }

            }

            if (section == SettingsPageId.APP_SERVERS) {
            // --- Servers ---
            if (!tokenManager.isDemoMode) {
                SettingsGroup(title = stringResource(R.string.section_servers)) {
                    servers.forEach { (id, name) ->
                        val isActive = id == activeAccountId
                        SettingsLinkRow(
                            title = name,
                            summary = tokenManager.account(id)?.serverUrl,
                            icon = if (isActive) Icons.Outlined.CheckCircle else Icons.Outlined.Dns,
                            iconTint = if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = { editServerId = id },
                            trailing = if (isActive) {
                                {
                                    Text(
                                        text = stringResource(R.string.label_server_active),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                null
                            }
                        )
                        SettingsDivider()
                    }
                    SettingsLinkRow(
                        title = stringResource(R.string.action_add_server),
                        summary = stringResource(R.string.settings_add_server_supporting),
                        icon = Icons.Outlined.Add,
                        onClick = onAddServer
                    )
                }
            }

            // --- Account ---
            SettingsGroup(title = stringResource(R.string.section_account)) {
                SettingsLinkRow(
                    title = stringResource(R.string.action_logout),
                    summary = stringResource(R.string.settings_logout_supporting),
                    icon = Icons.AutoMirrored.Outlined.Logout,
                    iconTint = MaterialTheme.colorScheme.error,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = {
                        tokenManager.clearAll()
                        OverdueNotificationScheduler.cancelAll(context)
                        onLogout()
                    }
                )
            }

            }

            if (section == SettingsPageId.APP_ABOUT) AboutSection()

            Spacer(Modifier.height(24.dp))
        }
        }
    }

    if (showTodoPicker) {
        SingleChoiceDialog(
            title = stringResource(R.string.settings_todo_pick),
            options = todoWidgetIds,
            selected = AppWidgetManager.INVALID_APPWIDGET_ID,
            optionLabel = { id -> todoWidgetLabel(context, todoWidgetIds.indexOf(id) + 1, id) },
            onDismiss = { showTodoPicker = false },
            onSelected = { id ->
                showTodoPicker = false
                openTodoWidget(id, todoTarget)
            }
        )
    }

    editServerId?.let { id ->
        val account = tokenManager.account(id) ?: return@let
        ServerDialog(
            initialName = account.name.orEmpty(),
            displayName = account.displayName,
            serverUrl = account.serverUrl.orEmpty(),
            isActive = id == activeAccountId,
            onDismiss = { editServerId = null },
            onSave = { name ->
                account.name = name
                servers = tokenManager.accounts.map { it.id to it.displayName }
                TodoWidgetWorker.enqueueOneTime(context)
                editServerId = null
            },
            onUse = { name ->
                account.name = name
                tokenManager.activeAccountId = id
                OverdueNotificationScheduler.reschedule(context)
                editServerId = null
                onAccountChanged()
            },
            onSignOut = {
                editServerId = null
                if (tokenManager.removeAccount(id)) {
                    OverdueNotificationScheduler.cancelAll(context)
                    onLogout()
                } else {
                    OverdueNotificationScheduler.reschedule(context)
                    TodoWidgetWorker.enqueueOneTime(context)
                    if (id == activeAccountId) {
                        onAccountChanged()
                    } else {
                        servers = tokenManager.accounts.map { it.id to it.displayName }
                    }
                }
            }
        )
    }

    if (showSharedListsDialog) {
        SharedListsDialog(
            availableLists = availableLists,
            selectedListIds = sharedLists,
            onDismiss = { showSharedListsDialog = false },
            onSave = { selectedIds ->
                sharedLists = selectedIds
                AppPreferencesManager.saveSharedLists(context, activeAccountId, selectedIds)
                // A ToDo widget set to Me follows the same lists.
                TodoWidgetWorker.enqueueOneTime(context)
                showSharedListsDialog = false
            }
        )
    }

    if (showNotificationListsDialog) {
        NotificationListsDialog(
            availableLists = availableLists,
            selectedListIds = notificationSettings.selectedListIds,
            onDismiss = { showNotificationListsDialog = false },
            onSave = { selectedIds ->
                notificationSettings = notificationSettings.copy(selectedListIds = selectedIds)
                OverdueNotificationSettingsManager.save(context, notificationSettings, activeAccountId)
                OverdueNotificationScheduler.reschedule(context)
                showNotificationListsDialog = false
            }
        )
    }
}

/** The ToDo widgets on the home screen, oldest first. */
private fun readTodoWidgetIds(context: android.content.Context): List<Int> = runCatching {
    AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, TodoWidgetReceiver::class.java))
        .sorted()
}.getOrDefault(emptyList())

/** "ToDo widget 2: Groceries" for a widget with a title of its own, "ToDo widget 2" otherwise. */
private fun todoWidgetLabel(context: android.content.Context, number: Int, appWidgetId: Int): String {
    val title = runCatching { WidgetSettingsManager.load(context, appWidgetId).customTitle.trim() }.getOrDefault("")
    return if (title.isEmpty()) context.getString(R.string.settings_todo_widget_n, number)
    else context.getString(R.string.settings_todo_widget_named, number, title)
}

private fun readFeedStatus(context: android.content.Context): Map<FeedKind, FeedStatus> {
    val store = FeedStore(context)
    return FeedKind.entries.associateWith { store.status(it) }
}

@Composable
private fun AboutSection() {
    SettingsGroup(title = stringResource(R.string.section_about)) {
        SettingsLinkRow(
            title = stringResource(R.string.app_name),
            summary = stringResource(R.string.settings_a5_version, BuildConfig.VERSION_NAME),
            icon = Icons.Outlined.Info
        )

        SettingsDivider()

        // Apache-2.0 attribution for the upstream project, as plain text.
        SettingsLinkRow(
            title = stringResource(R.string.settings_a5_open_source),
            summary = stringResource(R.string.settings_a5_attribution),
            icon = Icons.Outlined.Gavel
        )
    }
}

@Composable
private fun ServerDialog(
    initialName: String,
    displayName: String,
    serverUrl: String,
    isActive: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onUse: (String) -> Unit,
    onSignOut: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var confirmSignOut by remember { mutableStateOf(false) }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = {
                Text(stringResource(R.string.dialog_sign_out_server_title, displayName))
            },
            text = { Text(stringResource(R.string.dialog_sign_out_server_message)) },
            confirmButton = {
                TextButton(onClick = onSignOut) {
                    Text(stringResource(R.string.action_sign_out), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_server_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = serverUrl,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_server_name)) },
                    placeholder = { Text(Uri.parse(serverUrl).host.orEmpty()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(name.trim()) }),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { confirmSignOut = true }) {
                    Text(
                        text = stringResource(R.string.action_sign_out_server),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (isActive) {
                TextButton(onClick = { onSave(name.trim()) }) {
                    Text(stringResource(R.string.action_save))
                }
            } else {
                TextButton(onClick = { onUse(name.trim()) }) {
                    Text(stringResource(R.string.action_use_server))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = if (isActive) onDismiss else { { onSave(name.trim()) } }) {
                Text(stringResource(if (isActive) R.string.action_cancel else R.string.action_save))
            }
        }
    )
}

private fun notificationListSummary(
    context: android.content.Context,
    settings: OverdueNotificationSettings,
    availableLists: List<Triple<String, String, String?>>
): String {
    if (settings.selectedListIds.isEmpty()) {
        return context.getString(R.string.settings_all_lists)
    }

    val selectedNames = availableLists
        .filter { it.first in settings.selectedListIds }
        .map { it.second }

    return when (selectedNames.size) {
        0 -> context.getString(R.string.settings_all_lists)
        1 -> selectedNames.first()
        else -> context.getString(R.string.settings_selected_lists_count, selectedNames.size)
    }
}

private fun hasNotificationPermission(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}

private fun currentAppLanguageTag(context: android.content.Context): String? {
    val localeManager = context.getSystemService(LocaleManager::class.java) ?: return null
    val languageTags = localeManager.applicationLocales.toLanguageTags()
    return languageTags.ifBlank { null }
}

private fun applyAppLanguage(context: android.content.Context, languageTag: String?) {
    val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
    localeManager.applicationLocales = if (languageTag.isNullOrBlank()) {
        LocaleList.getEmptyLocaleList()
    } else {
        LocaleList.forLanguageTags(languageTag)
    }
}

private fun languageLabel(context: android.content.Context, languageTag: String?): String {
    val exactMatch = appLanguageOptions.firstOrNull { it.tag == languageTag }
    if (exactMatch != null) {
        return exactMatch.label(context)
    }

    if (languageTag.isNullOrBlank()) {
        return context.getString(R.string.settings_language_system)
    }

    val locale = Locale.forLanguageTag(languageTag)
    val displayName = locale.getDisplayName(locale)
    return displayName.replaceFirstChar { firstChar ->
        if (firstChar.isLowerCase()) {
            firstChar.titlecase(locale)
        } else {
            firstChar.toString()
        }
    }
}

@Composable
private fun AppListIconsSection(
    availableLists: List<Triple<String, String, String?>>,
    accountId: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var syncAvailability by remember {
        mutableStateOf(ListIconHaSyncManager.SyncAvailability.UNAVAILABLE)
    }
    var iconDialogEntityId by remember { mutableStateOf<String?>(null) }
    var iconDialogListName by remember { mutableStateOf("") }
    var iconDialogHaIcon by remember { mutableStateOf<String?>(null) }
    var iconDialogResolvedIcon by remember { mutableStateOf<ListIconManager.ResolvedIcon?>(null) }
    var iconVersion by remember { mutableIntStateOf(0) }
    var order by remember(accountId, availableLists) {
        val saved = AppPreferencesManager.loadListOrder(context, accountId)
        val index = saved.withIndex().associate { (i, id) -> id to i }
        mutableStateOf(
            availableLists.map { it.first }.sortedBy { index[it] ?: Int.MAX_VALUE }
        )
    }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeights = remember { mutableMapOf<String, Float>() }
    val listsById = remember(availableLists) { availableLists.associateBy { it.first } }
    var hiddenLists by remember(accountId) {
        mutableStateOf(AppPreferencesManager.loadHiddenLists(context, accountId))
    }

    LaunchedEffect(context) {
        syncAvailability = withContext(Dispatchers.IO) {
            ListIconHaSyncManager.getSyncAvailability(context, accountId)
        }
    }
    fun iconKey(entityId: String) = TokenManager.scopedKey(accountId, entityId)

    var pendingImageEntityId by remember { mutableStateOf<String?>(null) }
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val entityId = pendingImageEntityId
        if (uri != null && entityId != null) {
            val saved = ListIconManager.setImage(context, iconKey(entityId), uri)
            if (saved) {
                iconVersion++
                scope.launch(Dispatchers.IO) {
                    ListIconHaSyncManager.restoreOriginalIconIfNeeded(context, accountId, entityId)
                }
            }
            iconDialogEntityId = null
        }
        pendingImageEntityId = null
    }

    SettingsGroup(title = stringResource(R.string.section_list_icons)) {
        if (syncAvailability == ListIconHaSyncManager.SyncAvailability.REQUIRES_ADMIN) {
            Text(
                text = stringResource(R.string.list_icon_sync_requires_admin),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            SettingsDivider(inset = false)
        }

        order.forEach { entityId -> key(entityId) {
            listsById[entityId]?.let { (_, name, haIcon) ->
                val resolved = remember(entityId, iconVersion) {
                    ListIconManager.resolveIcon(context, iconKey(entityId), haIcon)
                }
                val isDragging = draggingId == entityId

                ListItem(
                    modifier = Modifier
                        .onGloballyPositioned { rowHeights[entityId] = it.size.height.toFloat() }
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                        .fillMaxWidth()
                        .clickable {
                            iconDialogEntityId = entityId
                            iconDialogListName = name
                            iconDialogHaIcon = haIcon
                            iconDialogResolvedIcon = resolved
                        },
                    headlineContent = { Text(name) },
                    supportingContent = { Text(stringResource(R.string.label_tap_to_change)) },
                    leadingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.DragIndicator,
                                contentDescription = stringResource(R.string.cd_reorder_list),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .pointerInput(entityId) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingId = entityId
                                                dragOffset = 0f
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragOffset += amount.y
                                                val from = order.indexOf(entityId)
                                                val neighbor = if (dragOffset > 0) order.getOrNull(from + 1)
                                                else order.getOrNull(from - 1)
                                                val h = neighbor?.let { rowHeights[it] }
                                                if (neighbor != null && h != null && abs(dragOffset) > h / 2) {
                                                    val to = if (dragOffset > 0) from + 1 else from - 1
                                                    order = order.toMutableList().apply {
                                                        add(to, removeAt(from))
                                                    }
                                                    dragOffset -= if (dragOffset > 0) h else -h
                                                }
                                            },
                                            onDragEnd = {
                                                draggingId = null
                                                dragOffset = 0f
                                                AppPreferencesManager.saveListOrder(context, accountId, order)
                                            },
                                            onDragCancel = {
                                                draggingId = null
                                                dragOffset = 0f
                                                AppPreferencesManager.saveListOrder(context, accountId, order)
                                            }
                                        )
                                    }
                            )
                            if (resolved != null) {
                                ListIconPreview(
                                    resolvedIcon = resolved,
                                    size = 32.dp,
                                    emojiColor = MaterialTheme.colorScheme.onSurface,
                                    backgroundColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            } else {
                                NoIconPlaceholder()
                            }
                        }
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = entityId in hiddenLists,
                                onCheckedChange = { hide ->
                                    AppPreferencesManager.setListHidden(context, accountId, entityId, hide)
                                    hiddenLists = if (hide) hiddenLists + entityId else hiddenLists - entityId
                                }
                            )
                            Text(
                                text = stringResource(R.string.label_hide_list),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = if (isDragging) {
                        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    } else {
                        settingsListItemColors()
                    }
                )

                if (entityId != order.last()) {
                    SettingsDivider()
                }
            }
        } }
    }

    if (iconDialogEntityId != null) {
        ListIconPickerDialog(
            listName = iconDialogListName,
            haIcon = iconDialogHaIcon,
            currentIcon = iconDialogResolvedIcon,
            onMdiPicked = { mdiIcon ->
                val entityId = iconDialogEntityId!!
                val currentHaIcon = iconDialogHaIcon
                ListIconManager.setMdi(context, iconKey(entityId), mdiIcon)
                iconVersion++
                scope.launch(Dispatchers.IO) {
                    ListIconHaSyncManager.syncMdiOverride(
                        context = context,
                        accountId = accountId,
                        entityId = entityId,
                        mdiIcon = mdiIcon,
                        currentHaIcon = currentHaIcon
                    )
                }
                iconDialogEntityId = null
            },
            onEmojiPicked = { emoji ->
                val entityId = iconDialogEntityId!!
                val currentHaIcon = iconDialogHaIcon
                ListIconManager.setEmoji(context, iconKey(entityId), emoji)
                iconVersion++
                scope.launch(Dispatchers.IO) {
                    ListIconHaSyncManager.syncEmojiOverride(
                        context = context,
                        accountId = accountId,
                        entityId = entityId,
                        emoji = emoji,
                        currentHaIcon = currentHaIcon
                    )
                }
                iconDialogEntityId = null
                iconDialogResolvedIcon = null
            },
            onImagePick = {
                pendingImageEntityId = iconDialogEntityId
                imagePickerLauncher.launch("image/*")
            },
            onClear = {
                val entityId = iconDialogEntityId!!
                ListIconManager.clearIcon(context, iconKey(entityId))
                iconVersion++
                scope.launch(Dispatchers.IO) {
                    ListIconHaSyncManager.restoreOriginalIconIfNeeded(context, accountId, entityId)
                }
                iconDialogEntityId = null
                iconDialogResolvedIcon = null
            },
            onDismiss = {
                iconDialogEntityId = null
                iconDialogResolvedIcon = null
            }
        )
    }
}

@Composable
private fun NoIconPlaceholder() {
    Surface(
        modifier = Modifier.size(32.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "-",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 16.sp
            )
        }
    }
}

/** Picks the lists whose items are everyone's. */
@Composable
private fun SharedListsDialog(
    availableLists: List<Triple<String, String, String?>>,
    selectedListIds: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var tempSelected by remember(selectedListIds) { mutableStateOf(selectedListIds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_shared_lists)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                availableLists.forEach { (entityId, name, _) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .toggleable(
                                value = entityId in tempSelected,
                                role = androidx.compose.ui.semantics.Role.Checkbox,
                                onValueChange = { on ->
                                    tempSelected = if (on) tempSelected + entityId else tempSelected - entityId
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = entityId in tempSelected, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(tempSelected) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun NotificationListsDialog(
    availableLists: List<Triple<String, String, String?>>,
    selectedListIds: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var tempSelected by remember(selectedListIds) { mutableStateOf(selectedListIds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_notification_lists)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { tempSelected = emptySet() }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = tempSelected.isEmpty(),
                        onCheckedChange = { checked ->
                            if (checked == true) tempSelected = emptySet()
                        }
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.settings_all_lists),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                availableLists.forEach { (entityId, name, _) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                tempSelected = if (entityId in tempSelected) {
                                    tempSelected - entityId
                                } else {
                                    tempSelected + entityId
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = entityId in tempSelected,
                            onCheckedChange = { checked ->
                                tempSelected = if (checked == true) {
                                    tempSelected + entityId
                                } else {
                                    tempSelected - entityId
                                }
                            }
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(tempSelected) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private suspend fun fetchLists(context: android.content.Context): List<Triple<String, String, String?>> {
    return withContext(Dispatchers.IO) {
        try {
            val tokenManager = TokenManager(context)
            if (tokenManager.isDemoMode) {
                val localStore = LocalTodoStore(context)
                return@withContext localStore.getLists().map { list ->
                    Triple(
                        list.entityId,
                        list.attributes.friendlyName ?: list.entityId,
                        null as String?
                    )
                }
            }

            val httpClient = WidgetHttpClient(context)
            if (!httpClient.isLoggedIn) return@withContext emptyList()

            val response = httpClient.get("api/states") ?: return@withContext emptyList()
            val json = response.use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                resp.body?.string() ?: return@withContext emptyList()
            }

            val type = object : TypeToken<List<SimpleState>>() {}.type
            val states: List<SimpleState> = Gson().fromJson(json, type)

            states
                .filter { it.entity_id.startsWith("todo.") }
                .map { state ->
                    val name = state.attributes?.get("friendly_name") as? String
                        ?: state.entity_id
                    val icon = state.attributes?.get("icon") as? String
                    Triple(state.entity_id, name, icon)
                }
                .sortedBy { it.second }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
