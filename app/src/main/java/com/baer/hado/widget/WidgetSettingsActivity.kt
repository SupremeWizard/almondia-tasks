package com.baer.hado.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.lifecycleScope
import com.baer.hado.R
import com.baer.hado.almondia.Agenda
import com.baer.hado.almondia.ListKinds
import com.baer.hado.almondia.Person
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.SimpleState
import com.baer.hado.ui.components.LocalSettingsHighlight
import com.baer.hado.ui.components.SettingsCheckboxRow
import com.baer.hado.ui.components.SettingsChoiceRow
import com.baer.hado.ui.components.SettingsDivider
import com.baer.hado.ui.components.SettingsGroup
import com.baer.hado.ui.components.SettingsLogo
import com.baer.hado.ui.components.SettingsPageChips
import com.baer.hado.ui.components.SettingsRadioRow
import com.baer.hado.ui.components.SettingsSearchField
import com.baer.hado.ui.components.SettingsSearchResults
import com.baer.hado.ui.components.SettingsSegmentedRow
import com.baer.hado.ui.components.SettingsSliderRow
import com.baer.hado.ui.components.SettingsSwitchRow
import com.baer.hado.ui.components.settingsListItemColors
import com.baer.hado.ui.settings.SettingsArea
import com.baer.hado.ui.settings.SettingsNav
import com.baer.hado.ui.settings.SettingsPageId
import com.baer.hado.ui.settings.ThemeModeHost
import com.baer.hado.ui.settings.pageChips
import com.baer.hado.ui.settings.searchSettings
import com.baer.hado.ui.theme.HadoTheme
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WidgetSettingsActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    /** What the widget has now; null for one being added, until its first save. */
    private var saved: WidgetSettings? = null
    /** Changed on the screen and not saved yet. */
    private var pending: WidgetSettings? = null
    private var saveSoon: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }
        // Every change is saved as it is made, so leaving this screen always keeps the widget.
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (WidgetSettingsManager.isConfigured(this, appWidgetId)) {
            saved = WidgetSettingsManager.load(this, appWidgetId)
        }

        setContent {
            ThemeModeHost {
                HadoTheme {
                    WidgetSettingsScreen(
                        appWidgetId = appWidgetId,
                        initialPage = SettingsPageId.named(intent?.getStringExtra(SettingsNav.EXTRA_PAGE))
                            ?.takeIf { it.area == SettingsArea.TODO },
                        initialHighlight = intent?.getIntExtra(SettingsNav.EXTRA_HIGHLIGHT, 0)?.takeIf { it != 0 },
                        onChange = ::changed,
                        onDone = { settings ->
                            changed(settings)
                            flush()
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onStop() {
        flush()
        super.onStop()
    }

    /** Saves [settings] once the person pauses: a drag or a typed title is one save, not dozens. */
    private fun changed(settings: WidgetSettings) {
        if (settings == (pending ?: saved)) return
        pending = settings
        saveSoon?.cancel()
        saveSoon = lifecycleScope.launch {
            delay(SAVE_AFTER_MS)
            flush()
        }
    }

    private fun flush() {
        val settings = pending ?: return
        pending = null
        WidgetSettingsSaver.save(this, appWidgetId, saved, settings)
        saved = settings
    }

    private companion object {
        const val SAVE_AFTER_MS = 300L
    }
}

/** Saves a ToDo widget's settings and redraws it. Outlives the settings screen, so leaving right away loses nothing. */
private object WidgetSettingsSaver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val turn = Mutex()

    fun save(context: Context, appWidgetId: Int, before: WidgetSettings?, settings: WidgetSettings) {
        val app = context.applicationContext
        WidgetSettingsManager.save(app, appWidgetId, settings)
        scope.launch {
            turn.withLock {
                try {
                    // Read back: with several saves in a row, each redraw shows the newest.
                    TodoWidgetWorker.applySettingsImmediately(app, appWidgetId, WidgetSettingsManager.load(app, appWidgetId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("WidgetSettings", "Redraw after a settings change failed", e)
                }
            }
            if (before == null || before.refreshIntervalMinutes != settings.refreshIntervalMinutes) {
                TodoWidgetWorker.enqueuePeriodic(app, appWidgetId, reschedule = true)
            }
            // The widget keeps every list of its server, so only another server needs a new read.
            if (before == null || before.accountId != settings.accountId) {
                TodoWidgetWorker.enqueueOneTime(app, appWidgetId)
            }
        }
    }
}

/** "Open items in" choices, this app first. */
private val openItemsInOptions = listOf(
    WidgetSettings.OpenItemsIn.APP,
    WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS
)

@Composable
private fun openItemsInLabel(option: WidgetSettings.OpenItemsIn): String = stringResource(
    when (option) {
        WidgetSettings.OpenItemsIn.APP -> R.string.settings_a5_open_in_this_app
        WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS -> R.string.settings_a5_open_in_home_assistant
    }
)

@Composable
private fun taskTypeLabel(type: TaskType): String = stringResource(
    when (type) {
        TaskType.TASK -> R.string.type_task
        TaskType.REMINDER -> R.string.type_reminder
        TaskType.ALARM -> R.string.type_alarm
    }
)

@Composable
private fun taskPriorityLabel(priority: TaskPriority): String = stringResource(
    when (priority) {
        TaskPriority.HIGH -> R.string.priority_high
        TaskPriority.MEDIUM -> R.string.priority_medium
        TaskPriority.LOW -> R.string.priority_low
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetSettingsScreen(
    appWidgetId: Int,
    initialPage: SettingsPageId?,
    initialHighlight: Int?,
    onChange: (WidgetSettings) -> Unit,
    onDone: (WidgetSettings) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    // Load existing settings
    // A widget being added gets the Almondia defaults; a saved one keeps what it has.
    val isNewWidget = remember { !WidgetSettingsManager.isConfigured(context, appWidgetId) }
    val existingSettings = remember {
        if (isNewWidget) WidgetSettings() else WidgetSettingsManager.load(context, appWidgetId)
    }
    val tokenManager = remember { TokenManager(context) }
    val servers = remember {
        if (tokenManager.isDemoMode) emptyList() else tokenManager.accounts.map { it.id to it.displayName }
    }

    var selectedListIds by remember { mutableStateOf(existingSettings.selectedListIds) }
    var showCompleted by remember { mutableStateOf(existingSettings.showCompleted) }
    var refreshMinutes by remember { mutableIntStateOf(existingSettings.refreshIntervalMinutes) }
    var fontSize by remember { mutableStateOf(existingSettings.fontSize) }
    var itemHeight by remember { mutableStateOf(existingSettings.itemHeight) }
    var backgroundOpacity by remember { mutableFloatStateOf(existingSettings.backgroundOpacity) }
    var compactMode by remember { mutableStateOf(existingSettings.compactMode) }
    var checkboxOnly by remember { mutableStateOf(existingSettings.checkboxOnly) }
    var showTitle by remember { mutableStateOf(existingSettings.showTitle) }
    var showListIcons by remember { mutableStateOf(existingSettings.showListIcons) }
    var autoFocusOnOpen by remember { mutableStateOf(existingSettings.autoFocusOnOpen) }
    var listOrder by remember { mutableStateOf(existingSettings.listOrder) }
    var customTitle by remember { mutableStateOf(existingSettings.customTitle) }
    var hideSingleListName by remember { mutableStateOf(existingSettings.hideSingleListName) }
    var showWidgetMic by remember { mutableStateOf(existingSettings.showWidgetMic) }
    var showDescription by remember { mutableStateOf(existingSettings.showDescription) }
    var rowOrder by remember { mutableStateOf(existingSettings.rowOrder) }
    var layout by remember { mutableStateOf(existingSettings.layout) }
    var assignedFilter by remember { mutableStateOf(existingSettings.assignedFilter) }
    var typeFilter by remember { mutableStateOf(existingSettings.typeFilter) }
    var openItemsIn by remember { mutableStateOf(existingSettings.openItemsIn) }
    var mePersonId by remember { mutableStateOf(existingSettings.mePersonId) }
    var quickAddPriority by remember { mutableStateOf(existingSettings.quickAddPriority) }
    var quickAddType by remember { mutableStateOf(existingSettings.quickAddType) }
    var accountId by remember {
        mutableStateOf(
            // New widgets and widgets whose server was removed start on the app's active server.
            if (tokenManager.isDemoMode) null
            else tokenManager.resolveWidgetAccountId(existingSettings.accountId)
                ?: tokenManager.activeAccountId.takeIf { tokenManager.accountIds.isNotEmpty() }
        )
    }

    // copy() keeps any setting this screen does not show.
    fun currentSettings() = existingSettings.copy(
        selectedListIds = selectedListIds,
        showCompleted = showCompleted,
        refreshIntervalMinutes = refreshMinutes,
        fontSize = fontSize,
        itemHeight = itemHeight,
        backgroundOpacity = backgroundOpacity,
        compactMode = compactMode,
        checkboxOnly = checkboxOnly,
        showTitle = showTitle,
        showListIcons = showListIcons,
        autoFocusOnOpen = autoFocusOnOpen,
        listOrder = listOrder,
        customTitle = customTitle,
        accountId = accountId,
        hideSingleListName = hideSingleListName,
        showWidgetMic = showWidgetMic,
        showDescription = showDescription,
        rowOrder = rowOrder,
        layout = layout,
        assignedFilter = assignedFilter,
        typeFilter = typeFilter,
        openItemsIn = openItemsIn,
        mePersonId = mePersonId,
        quickAddPriority = quickAddPriority,
        quickAddType = quickAddType
    )

    // The settings are split into short pages; search finds a setting on any of them.
    var page by rememberSaveable { mutableStateOf(initialPage ?: SettingsPageId.TODO_CONTENT) }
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
    val pages = remember { pageChips(context, SettingsArea.TODO) }
    fun showing(wanted: SettingsPageId) = query.isBlank() && page == wanted

    // With a search open, Back closes the search first.
    BackHandler { if (query.isNotEmpty()) query = "" else onDone(currentSettings()) }

    // Available lists, fetched from HA (entityId, friendlyName, haIcon)
    var availableLists by remember { mutableStateOf<List<Triple<String, String, String?>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var persons by remember { mutableStateOf<List<Person>>(emptyList()) }
    var meResolved by remember { mutableStateOf(true) }
    // Ordered lists for display (entity IDs in user-defined order)
    var orderedAvailableLists by remember { mutableStateOf<List<Triple<String, String, String?>>>(emptyList()) }

    // Runs in the effect so a server change cancels the previous server's fetch.
    LaunchedEffect(accountId) {
        isLoading = true
        val fetched = fetchAvailableLists(context, accountId)
        availableLists = fetched
        persons = AlmondiaStore.persons(context, accountId)
        meResolved = AlmondiaStore.meResolved(context, accountId)
        // New widgets start with every list except Deliveries and Shopping.
        if (isNewWidget && selectedListIds.isEmpty()) {
            selectedListIds = Agenda.defaultListSelection(fetched.map { it.first })
        }
        // Apply saved order, or fall back to API order
        orderedAvailableLists = if (listOrder.isEmpty()) {
            fetched
        } else {
            val orderMap = listOrder.withIndex().associate { (i, id) -> id to i }
            fetched.sortedBy { orderMap[it.first] ?: Int.MAX_VALUE }
        }
        isLoading = false
    }

    // Saved as it changes, as on the People and Money widgets. A new widget waits for its first choice of lists.
    val current = currentSettings()
    val ready = !(isNewWidget && isLoading)
    LaunchedEffect(current, ready) { if (ready) onChange(current) }

    val scrollState = rememberScrollState()
    LaunchedEffect(page, query.isBlank()) { scrollState.scrollTo(0) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SettingsLogo(R.drawable.ic_logo_todo, sizeDp = 32)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.settings_area_todo))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { onDone(currentSettings()) }) {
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
        if (query.isBlank()) {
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
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (query.isNotBlank()) {
                val found = remember(query) { searchSettings(context, query, setOf(SettingsArea.TODO)) }
                SettingsSearchResults(query = query, hits = found.map { it.hit }) { hit ->
                    found.firstOrNull { it.hit.key == hit.key }?.entry?.let { entry ->
                        page = entry.page
                        highlight = context.getString(entry.title)
                        query = ""
                    }
                }
            }

            if (showing(SettingsPageId.TODO_CONTENT)) {
            // --- Lists selection ---
            SettingsGroup(title = stringResource(R.string.section_lists_to_show)) {
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                } else if (availableLists.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_no_lists),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                } else {
                    // "All lists" choice
                    SettingsRadioRow(
                        title = stringResource(R.string.settings_all_lists),
                        selected = selectedListIds.isEmpty(),
                        onClick = { selectedListIds = emptySet() }
                    )

                    SettingsDivider(inset = false)

                    // Individual list checkboxes with drag-to-reorder (long-press the handle)
                    val haptic = LocalHapticFeedback.current
                    val fallbackRowHeightPx = with(LocalDensity.current) { 56.dp.toPx() }
                    var itemHeightPx by remember { mutableFloatStateOf(fallbackRowHeightPx) }
                    var draggedIndex by remember { mutableIntStateOf(-1) }
                    var dragTargetIndex by remember { mutableIntStateOf(-1) }
                    var dragOffsetY by remember { mutableFloatStateOf(0f) }

                    orderedAvailableLists.forEachIndexed { index, (entityId, name, _) ->
                        val isDragging = draggedIndex == index
                        // Compute visual shift for non-dragged items to show where dragged item will land
                        val visualShift = when {
                            draggedIndex < 0 -> 0f
                            isDragging -> dragOffsetY
                            draggedIndex < dragTargetIndex -> {
                                if (index in (draggedIndex + 1)..dragTargetIndex) -itemHeightPx else 0f
                            }
                            draggedIndex > dragTargetIndex -> {
                                if (index in dragTargetIndex until draggedIndex) itemHeightPx else 0f
                            }
                            else -> 0f
                        }
                        ListItem(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    if (coordinates.size.height > 0) {
                                        itemHeightPx = coordinates.size.height.toFloat()
                                    }
                                }
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    translationY = visualShift
                                    if (isDragging) {
                                        shadowElevation = 8f
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                    }
                                }
                                .clickable {
                                    if (draggedIndex < 0) {
                                        selectedListIds = if (selectedListIds.contains(entityId)) {
                                            selectedListIds - entityId
                                        } else {
                                            selectedListIds + entityId
                                        }
                                    }
                                },
                            headlineContent = { Text(name) },
                            leadingContent = {
                                // Drag handle
                                Icon(
                                    Icons.Default.DragIndicator,
                                    contentDescription = stringResource(R.string.cd_drag_reorder),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .pointerInput(entityId) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggedIndex = index
                                                    dragTargetIndex = index
                                                    dragOffsetY = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    if (draggedIndex == index) {
                                                        dragOffsetY += dragAmount.y
                                                        val rawTarget = (index + dragOffsetY / itemHeightPx + 0.5f).toInt()
                                                        dragTargetIndex = rawTarget.coerceIn(0, orderedAvailableLists.lastIndex)
                                                    }
                                                },
                                                onDragEnd = {
                                                    val from = draggedIndex
                                                    val to = dragTargetIndex
                                                    if (from >= 0 && to != from) {
                                                        val mutable = orderedAvailableLists.toMutableList()
                                                        val item = mutable.removeAt(from)
                                                        mutable.add(to, item)
                                                        orderedAvailableLists = mutable
                                                        listOrder = mutable.map { it.first }
                                                    }
                                                    draggedIndex = -1
                                                    dragTargetIndex = -1
                                                    dragOffsetY = 0f
                                                },
                                                onDragCancel = {
                                                    draggedIndex = -1
                                                    dragTargetIndex = -1
                                                    dragOffsetY = 0f
                                                }
                                            )
                                        }
                                        .padding(8.dp)
                                )
                            },
                            trailingContent = {
                                Checkbox(
                                    checked = selectedListIds.isEmpty() || selectedListIds.contains(entityId),
                                    onCheckedChange = { checked ->
                                        selectedListIds = if (checked) {
                                            selectedListIds + entityId
                                        } else {
                                            (selectedListIds.ifEmpty { availableLists.map { it.first }.toSet() }) - entityId
                                        }
                                    },
                                    enabled = selectedListIds.isNotEmpty()
                                )
                            },
                            colors = if (isDragging) {
                                ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                            } else {
                                settingsListItemColors()
                            }
                        )
                    }
                }
            }

            // --- Filters ---
            SettingsGroup(title = stringResource(R.string.section_filters)) {
                val assignedOptions = listOf(
                    "ANYONE" to stringResource(R.string.filter_anyone),
                    "ME" to stringResource(R.string.filter_me)
                ) + persons.map { it.entityId to it.name }
                SettingsChoiceRow(
                    title = stringResource(R.string.filter_assigned),
                    icon = Icons.Outlined.People,
                    options = assignedOptions,
                    // A saved person may not be loaded yet; show its id until it is.
                    selected = assignedOptions.firstOrNull { it.first == assignedFilter }
                        ?: (assignedFilter to assignedFilter.removePrefix("person.")),
                    optionLabel = { it.second },
                    onSelected = { assignedFilter = it.first }
                )

                SettingsDivider()

                Text(
                    text = stringResource(R.string.filter_types),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                )
                TaskType.entries.forEach { type ->
                    SettingsCheckboxRow(
                        title = taskTypeLabel(type),
                        icon = when (type) {
                            TaskType.TASK -> Icons.Outlined.TaskAlt
                            TaskType.REMINDER -> Icons.Outlined.Notifications
                            TaskType.ALARM -> Icons.Outlined.Alarm
                        },
                        checked = type in typeFilter,
                        onCheckedChange = { checked ->
                            typeFilter = if (checked) typeFilter + type else typeFilter - type
                        }
                    )
                }
            }

            // Fallback identity when HA could not match the sign-in to a person.
            if (!meResolved && persons.isNotEmpty()) {
                SettingsGroup(title = stringResource(R.string.section_who_am_i)) {
                    Text(
                        text = stringResource(R.string.who_am_i_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                    persons.forEach { person ->
                        SettingsRadioRow(
                            title = person.name,
                            selected = mePersonId == person.entityId,
                            onClick = { mePersonId = person.entityId }
                        )
                    }
                }
            }

            // --- Items ---
            SettingsGroup(title = stringResource(R.string.settings_group_items)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_show_completed),
                    icon = Icons.Outlined.DoneAll,
                    checked = showCompleted,
                    onCheckedChange = { showCompleted = it }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_a5_show_description),
                    summary = stringResource(R.string.settings_a5_show_description_desc),
                    icon = Icons.Outlined.Description,
                    checked = showDescription,
                    onCheckedChange = { showDescription = it }
                )
            }

            // --- List icons ---
            if (availableLists.isNotEmpty()) {
                ListIconsSection(
                    availableLists = availableLists,
                    selectedListIds = selectedListIds,
                    accountId = accountId
                )
            }
            }

            if (showing(SettingsPageId.TODO_LOOK)) {
            // --- Theme, text size, background: the same on all three widgets ---
            WidgetDisplayGroup(
                textSizes = WidgetSettings.FontSize.entries,
                textSize = fontSize,
                textSizeLabel = { stringResource(it.labelResId) },
                onTextSize = { fontSize = it },
                background = backgroundOpacity,
                onBackground = { backgroundOpacity = it }
            )

            // --- Layout ---
            SettingsGroup(title = stringResource(R.string.section_widget_layout)) {
                SettingsSegmentedRow(
                    title = stringResource(R.string.settings_a5_layout),
                    icon = Icons.Outlined.ViewAgenda,
                    options = WidgetSettings.Layout.entries.toList(),
                    selected = layout,
                    optionLabel = { stringResource(it.labelResId) },
                    onSelected = { layout = it }
                )

                SettingsDivider()

                SettingsSegmentedRow(
                    title = stringResource(R.string.section_item_height),
                    icon = Icons.Outlined.Height,
                    options = WidgetSettings.ItemHeight.entries.toList(),
                    selected = itemHeight,
                    optionLabel = { stringResource(it.labelResId) },
                    onSelected = { itemHeight = it }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_compact_mode),
                    summary = stringResource(R.string.settings_compact_desc),
                    icon = Icons.Outlined.Compress,
                    checked = compactMode,
                    onCheckedChange = { compactMode = it }
                )
            }

            // --- Title and list names ---
            SettingsGroup(title = stringResource(R.string.settings_group_header)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_show_title),
                    summary = stringResource(R.string.settings_show_title_desc),
                    icon = Icons.Outlined.Title,
                    checked = showTitle,
                    onCheckedChange = { showTitle = it }
                )

                OutlinedTextField(
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    label = { Text(stringResource(R.string.settings_widget_title)) },
                    placeholder = { Text(stringResource(R.string.widget_default_title)) },
                    singleLine = true,
                    enabled = showTitle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 56.dp, end = 16.dp, bottom = 12.dp)
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.section_list_icons),
                    summary = stringResource(R.string.settings_a5_show_list_icons_desc),
                    icon = Icons.Outlined.Category,
                    checked = showListIcons,
                    onCheckedChange = { showListIcons = it }
                )

                SettingsDivider()

                // Only takes effect when exactly one list is shown.
                val shownListCount = if (selectedListIds.isEmpty()) {
                    availableLists.size
                } else {
                    availableLists.count { it.first in selectedListIds }
                }
                val hideNameEnabled = shownListCount == 1
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_hide_single_list_name),
                    summary = stringResource(
                        if (hideNameEnabled) R.string.settings_hide_single_list_name_desc
                        else R.string.settings_hide_single_list_name_disabled
                    ),
                    icon = Icons.Outlined.VisibilityOff,
                    checked = hideSingleListName,
                    onCheckedChange = { hideSingleListName = it },
                    enabled = hideNameEnabled
                )
            }

            // --- Order of an item row's elements ---
            RowOrderGroup(order = rowOrder, onOrderChange = { rowOrder = it })
            }

            if (showing(SettingsPageId.TODO_ACTIONS)) {
            // --- Interaction ---
            SettingsGroup(title = stringResource(R.string.section_interaction)) {
                SettingsSegmentedRow(
                    title = stringResource(R.string.section_open_items_in),
                    icon = Icons.Outlined.TouchApp,
                    options = openItemsInOptions,
                    selected = openItemsIn,
                    optionLabel = { openItemsInLabel(it) },
                    onSelected = { openItemsIn = it }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_checkbox_only),
                    summary = stringResource(R.string.settings_checkbox_only_desc),
                    icon = Icons.Outlined.CheckBox,
                    checked = checkboxOnly,
                    onCheckedChange = { checkboxOnly = it }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_focus_on_open),
                    summary = stringResource(R.string.settings_auto_focus_on_open_desc),
                    icon = Icons.Outlined.Keyboard,
                    checked = autoFocusOnOpen,
                    onCheckedChange = { autoFocusOnOpen = it }
                )

                SettingsDivider()

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_widget_mic),
                    summary = stringResource(R.string.settings_widget_mic_desc),
                    icon = Icons.Outlined.Mic,
                    checked = showWidgetMic,
                    onCheckedChange = { showWidgetMic = it }
                )
            }

            // --- Quick add defaults ---
            SettingsGroup(title = stringResource(R.string.section_quick_add_defaults)) {
                SettingsSegmentedRow(
                    title = stringResource(R.string.settings_a5_priority),
                    icon = Icons.Outlined.Flag,
                    options = TaskPriority.entries.toList(),
                    selected = quickAddPriority,
                    optionLabel = { taskPriorityLabel(it) },
                    onSelected = { quickAddPriority = it }
                )

                SettingsDivider()

                SettingsSegmentedRow(
                    title = stringResource(R.string.settings_a5_type),
                    icon = Icons.Outlined.Category,
                    options = TaskType.entries.toList(),
                    selected = quickAddType,
                    optionLabel = { taskTypeLabel(it) },
                    onSelected = { quickAddType = it }
                )
            }
            }

            if (showing(SettingsPageId.TODO_CONNECTION)) {
            // --- Server ---
            if (servers.isNotEmpty()) {
                SettingsGroup(title = stringResource(R.string.section_server)) {
                    servers.forEach { (id, name) ->
                        SettingsRadioRow(
                            title = name,
                            selected = id == accountId,
                            onClick = {
                                if (id != accountId) {
                                    // List ids belong to one server, so the selection starts empty.
                                    selectedListIds = emptySet()
                                    listOrder = emptyList()
                                    accountId = id
                                }
                            }
                        )
                    }
                }
            }

            // --- Refresh interval ---
            SettingsGroup(title = stringResource(R.string.settings_a5_group_sync)) {
                SettingsSliderRow(
                    title = stringResource(R.string.section_refresh_interval),
                    icon = Icons.Outlined.Sync,
                    value = refreshMinutes.toFloat(),
                    onValueChange = { refreshMinutes = it.toInt() },
                    valueRange = 1f..60f,
                    steps = 58,
                    valueText = pluralStringResource(R.plurals.refresh_minutes_value, refreshMinutes, refreshMinutes)
                ) {
                    if (refreshMinutes < 5) {
                        Text(
                            text = stringResource(R.string.refresh_frequent_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.refresh_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
            }

            Spacer(Modifier.height(24.dp))
        }
        }
        }
    }
}

@Composable
private fun ListIconsSection(
    availableLists: List<Triple<String, String, String?>>,
    selectedListIds: Set<String>,
    accountId: String?
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var syncAvailability by remember {
        mutableStateOf(ListIconHaSyncManager.SyncAvailability.UNAVAILABLE)
    }
    var iconDialogEntityId by remember { mutableStateOf<String?>(null) }
    var iconDialogListName by remember { mutableStateOf("") }
    var iconDialogHaIcon by remember { mutableStateOf<String?>(null) }
    var iconDialogResolvedIcon by remember { mutableStateOf<ListIconManager.ResolvedIcon?>(null) }
    // Force recomposition after icon changes
    var iconVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(context, accountId) {
        syncAvailability = withContext(Dispatchers.IO) {
            ListIconHaSyncManager.getSyncAvailability(context, accountId)
        }
    }
    fun iconKey(entityId: String) = TokenManager.scopedKey(accountId, entityId)
    // Icons are kept apart from the widget's settings, so a new one has to ask for the redraw itself.
    LaunchedEffect(iconVersion) { if (iconVersion > 0) TodoWidgetRefresher.requestRefreshAll(context) }

    // Image picker launcher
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

    // Show only selected lists (or all if none selected)
    val listsToShow = if (selectedListIds.isEmpty()) {
        availableLists
    } else {
        availableLists.filter { it.first in selectedListIds }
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

        listsToShow.forEachIndexed { index, (entityId, name, haIcon) ->
            if (index > 0) SettingsDivider()
            val resolved = remember(entityId, iconVersion, accountId) {
                ListIconManager.resolveIcon(context, iconKey(entityId), haIcon)
            }

            ListItem(
                modifier = Modifier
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
                    // Current icon preview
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
                },
                colors = settingsListItemColors()
            )
        }
    }

    // Icon picker dialog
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

private suspend fun fetchAvailableLists(
    context: android.content.Context,
    accountId: String?
): List<Triple<String, String, String?>> {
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

            val httpClient = WidgetHttpClient(context, accountId ?: return@withContext emptyList())
            if (!httpClient.isLoggedIn) return@withContext emptyList()

            val response = httpClient.get("api/states") ?: return@withContext emptyList()
            val json = response.use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                resp.body?.string() ?: return@withContext emptyList()
            }

            val type = object : TypeToken<List<SimpleState>>() {}.type
            val states: List<SimpleState> = Gson().fromJson(json, type)

            // Persons and colors for the filters; also finds out who "Me" is.
            AlmondiaStore.saveFromStates(context, accountId, states)
            AlmondiaStore.resolveMeIfNeeded(context, httpClient)
            // Task lists only: checklists, templates and Mealie lists are never picked for the agenda.
            val kinds = AlmondiaStore.refreshListKinds(context, httpClient)

            states
                .filter { it.entity_id.startsWith("todo.") && ListKinds.isTaskList(it.entity_id, kinds) }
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
