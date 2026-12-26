package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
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
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baer.hado.R
import com.baer.hado.almondia.Agenda
import com.baer.hado.almondia.AgendaGroup
import com.baer.hado.almondia.AlmondiaMeta
import com.baer.hado.almondia.AssignedFilter
import com.baer.hado.almondia.DeepLinks
import com.baer.hado.almondia.HexColor
import com.baer.hado.almondia.ListInput
import com.baer.hado.almondia.ParsedTask
import com.baer.hado.almondia.Person
import com.baer.hado.almondia.Persons
import com.baer.hado.almondia.TaskFilter
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import com.baer.hado.almondia.HeaderCounts
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.ThemeMode
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.material3.ColorProviders as M3ColorProviders

data class WidgetListData(
    val entityId: String,
    val name: String,
    val items: List<TodoItem>,
    val iconType: String? = null,  // "emoji", "mdi" or "image"
    val iconValue: String? = null,  // emoji chars, mdi:name, or absolute file path
    val supportedFeatures: Int? = null
)

class TodoWidget : GlanceAppWidget() {

    /**
     * Draws [id] from its saved state at once, then lets Glance's session take over. update() alone
     * waits for a WorkManager job, which HyperOS and restricted standby buckets can hold back for hours.
     */
    suspend fun publish(context: Context, id: GlanceId) {
        try {
            val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
            val manager = AppWidgetManager.getInstance(context)
            val options = manager.getAppWidgetOptions(appWidgetId)
            var views = compose(context, id, options)
            // Safety net for the row budget: an update that still came out too large is redrawn with fewer rows
            // before it is sent, and the lower limit is kept in the widget's state for Glance's own session.
            var bytes = updateBytes(views)
            var redraws = 0
            while (bytes > RowBudget.SHRINK_ABOVE_BYTES && redraws < 3) {
                val limit = RowBudget.shrunkLimit(lastItemRows, bytes) ?: break
                Log.w("HAdo", "Widget update of $bytes bytes with $lastItemRows items is too large, limiting to $limit")
                updateAppWidgetState(context, id) { prefs -> prefs[TodoWidgetKeys.ROW_LIMIT_KEY] = limit }
                views = compose(context, id, options)
                bytes = updateBytes(views)
                redraws++
            }
            manager.updateAppWidget(appWidgetId, views)
            if (redraws == 0) relaxRowLimit(context, id, bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("HAdo", "Direct widget render failed", e)
        }
        update(context, id)
    }

    /**
     * Lets a limit left by an earlier too-large update grow back, a fifth at a time, once updates are well
     * under the target again (shorter lists, or a setting that makes rows smaller). Takes effect on the next draw.
     */
    private suspend fun relaxRowLimit(context: Context, id: GlanceId, bytes: Int) {
        if (bytes <= 0 || bytes > RowBudget.TARGET_BYTES * 7 / 10) return
        val learned = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[TodoWidgetKeys.ROW_LIMIT_KEY] ?: return
        if (lastItemRows < learned) return
        val raised = learned + maxOf(2, learned / 5)
        updateAppWidgetState(context, id) { prefs ->
            if (raised >= RowBudget.MAX_ITEMS) prefs.remove(TodoWidgetKeys.ROW_LIMIT_KEY)
            else prefs[TodoWidgetKeys.ROW_LIMIT_KEY] = raised
        }
    }

    /** Items drawn by this instance's last composition; read by [publish] right after compose(). */
    @Volatile
    private var lastItemRows = 0

    /** Size in bytes of [views] as sent to the system, or 0 when it cannot be measured. */
    private fun updateBytes(views: android.widget.RemoteViews): Int {
        val parcel = android.os.Parcel.obtain()
        return try {
            views.writeToParcel(parcel, 0)
            parcel.dataSize()
        } catch (e: Exception) {
            0
        } finally {
            parcel.recycle()
        }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            ThemedContent()
        }
    }

    /**
     * Applies the app's theme setting. System: Glance's dynamic colors, which follow the system's day/night.
     * Light or Dark: the wallpaper's dynamic scheme for that mode in both the day and the night slot.
     */
    @Composable
    private fun ThemedContent() {
        // Reading the state ties this choice to it, so refreshAll's stamp re-runs it after a theme change.
        currentState<Preferences>()
        val forced = forcedColorScheme(LocalContext.current)
        if (forced == null) {
            GlanceTheme {
                WidgetContent(forced = null)
            }
        } else {
            GlanceTheme(colors = M3ColorProviders(forced, forced)) {
                WidgetContent(forced = forced)
            }
        }
    }

    @Composable
    private fun WidgetContent(forced: ColorScheme?) {
        val prefs = currentState<Preferences>()
        val listsJson = prefs[TodoWidgetKeys.ALL_LISTS_KEY] ?: "[]"
        val pendingToggleJson = prefs[TodoWidgetKeys.PENDING_TOGGLE_IDS_KEY] ?: "[]"
        val settingsJson = prefs[TodoWidgetKeys.SETTINGS_JSON_KEY]
        val appWidgetId = prefs[TodoWidgetKeys.APP_WIDGET_ID_KEY] ?: ""
        val context = LocalContext.current

        val allLists = WidgetLists.parse(listsJson)

        val stateSettings = try {
            WidgetSettingsManager.parseJson(settingsJson)
        } catch (_: Exception) {
            WidgetSettings()
        }
        // The saved setting wins, so the one-time switch to the app's editor applies before the next refresh.
        val widgetIdInt = appWidgetId.toIntOrNull()
        val settings = if (widgetIdInt != null && WidgetSettingsManager.isConfigured(context, widgetIdInt)) {
            stateSettings.copy(openItemsIn = WidgetSettingsManager.loadOpenItemsIn(context, widgetIdInt))
        } else stateSettings

        val pendingToggleIds = try {
            val type = object : TypeToken<List<String>>() {}.type
            Gson().fromJson<List<String>>(pendingToggleJson, type).toSet()
        } catch (_: Exception) {
            emptySet()
        }

        // Apply display filters
        val lists = WidgetLists.shown(allLists, settings).let { shown ->
            if (!settings.showCompleted) {
                shown.map { list -> list.copy(items = list.items.filter { !it.isCompleted }) }
            } else {
                shown
            }
        }

        // Almondia: who I am, persons, and the per-widget filters.
        val zone = java.time.ZoneId.systemDefault()
        val mePersonId = AlmondiaStore.mePersonId(context, settings.accountId, settings)
        val rowContext = RowContext(
            me = mePersonId,
            persons = AlmondiaStore.persons(context, settings.accountId),
            zone = zone,
            agenda = settings.layout == WidgetSettings.Layout.AGENDA
        )
        val taskFilter = TaskFilter(
            assigned = AssignedFilter.parse(settings.assignedFilter),
            types = settings.typeFilter
        )
        val agendaSections = if (rowContext.agenda) {
            Agenda.build(
                lists.map { ListInput(it.entityId, it.name, it.items) },
                taskFilter, mePersonId, java.time.Clock.system(zone)
            )
        } else emptyList()
        // Header counters follow the same filter as the rows, in either layout.
        val headerCounts = HeaderCounts.from(
            if (rowContext.agenda) agendaSections else Agenda.build(
                lists.map { ListInput(it.entityId, it.name, it.items) },
                taskFilter, mePersonId, java.time.Clock.system(zone)
            )
        )
        val listsForRows = if (rowContext.agenda) lists else lists.map { list ->
            list.copy(items = list.items.filter { item ->
                taskFilter.accepts(ParsedTask.from(list.entityId, list.name, item, zone), mePersonId)
            })
        }

        // Decided at compose time: launching from a callback hits background activity launch limits.
        val openInCompanion = settings.openItemsIn == WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS &&
            companionResolves(context)
        val titleAction: Action = if (openInCompanion) {
            actionStartActivity(deepLinkIntent(DeepLinks.TITLE))
        } else {
            actionRunCallback<OpenAppAction>()
        }

        // The fixed + adds to the first list shown (an agenda has no single list); the editor offers the rest.
        val candidatesJson = EditorListCandidate.toJson(lists)
        val defaultList = lists.firstOrNull()
        val addAction = actionRunCallback<AddInEditorAction>(
            actionParametersOf(
                AddInEditorAction.PARAM_ENTITY_ID to (defaultList?.entityId ?: ""),
                AddInEditorAction.PARAM_LIST_NAME to (defaultList?.name ?: ""),
                AddInEditorAction.PARAM_SUPPORTED_FEATURES to (defaultList?.supportedFeatures ?: 0).toString(),
                AddInEditorAction.PARAM_WIDGET_ID to appWidgetId,
                AddInEditorAction.PARAM_CANDIDATE_LISTS to candidatesJson
            )
        )
        val micAction: Action? = if (defaultList != null && settings.showWidgetMic && VoiceInput.isAvailable(context)) {
            quickAddAction(defaultList.entityId, defaultList.name, defaultList.supportedFeatures, appWidgetId, startVoice = true)
        } else null

        val hideListHeader = settings.hideSingleListName && lists.size == 1 && !rowContext.agenda

        // One icon per list, shared by its header and every row of it.
        val listIconPx = (LIST_ICON_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val listIcons: Map<String, ListIconSpec?> = lists.associate { list ->
            list.entityId to resolveListIcon(context, settings, list, listIconPx)
        }

        val outerPadding = if (settings.compactMode) 8.dp else 14.dp
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(widgetBackground(context, settings, forced))
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(horizontal = outerPadding, vertical = outerPadding)
        ) {
            // Fixed header: never scrolls, always holds the +.
            HeaderBar(settings, titleAction, addAction, micAction, headerCounts)

            if (lists.isEmpty()) {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = context.getString(
                            if (prefs[TodoWidgetKeys.SERVER_REMOVED_KEY] == true) R.string.widget_server_removed
                            else R.string.widget_no_lists
                        ),
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = settings.fontSize.itemSp.sp
                        )
                    )
                }
            } else {
                // One update holds every row, and Android limits its size: draw what fits (see RowBudget).
                val maxItems = RowBudget.maxItems(
                    checkboxOnly = settings.checkboxOnly,
                    showDescription = settings.showDescription,
                    byList = !rowContext.agenda,
                    groups = if (rowContext.agenda) agendaSections.size else listsForRows.size,
                    learnedLimit = prefs[TodoWidgetKeys.ROW_LIMIT_KEY]
                )
                var itemRows = 0
                val rows = mutableListOf<WidgetRow>()
                if (rowContext.agenda) {
                    RowBudget.limitAgenda(agendaSections, maxItems).forEachIndexed { index, limited ->
                        val section = limited.section
                        rows.add(WidgetRow.SectionHeader(section.group, context.getString(agendaLabel(section.group)), isFirst = index == 0))
                        section.tasks.forEach { task ->
                            val list = lists.first { it.entityId == task.entityId }
                            rows.add(WidgetRow.Item(task.entityId, task.item, list.name, list.supportedFeatures))
                        }
                        itemRows += section.tasks.size
                        if (limited.hidden > 0) rows.add(WidgetRow.More("section_" + section.group.name, limited.hidden))
                    }
                    if (agendaSections.isEmpty()) rows.add(WidgetRow.EmptyHint("agenda"))
                } else {
                    val shares = RowBudget.fairShare(listsForRows.map { it.items.size }, maxItems)
                    listsForRows.forEachIndexed { index, list ->
                        if (!hideListHeader) {
                            rows.add(WidgetRow.Header(list.entityId, list.name, list.supportedFeatures, isFirstHeader = index == 0))
                        }
                        if (list.items.isEmpty()) {
                            rows.add(WidgetRow.EmptyHint(list.entityId))
                        }
                        // Open items first, then completed ones.
                        val ordered = list.items.filter { !it.isCompleted } + list.items.filter { it.isCompleted }
                        val shown = ordered.take(shares[index])
                        for (item in shown) {
                            rows.add(WidgetRow.Item(list.entityId, item, list.name, list.supportedFeatures))
                        }
                        itemRows += shown.size
                        if (ordered.size > shown.size) rows.add(WidgetRow.More(list.entityId, ordered.size - shown.size))
                    }
                }
                lastItemRows = itemRows

                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(rows, itemId = { it.stableId }) { row ->
                        when (row) {
                            is WidgetRow.Header -> ListHeader(row.entityId, row.name, row.supportedFeatures, row.isFirstHeader, listIcons[row.entityId], settings, appWidgetId)
                            is WidgetRow.Item -> TodoItemRow(
                                item = row.item,
                                entityId = row.entityId,
                                listName = row.listName,
                                supportedFeatures = row.supportedFeatures,
                                listIcon = listIcons[row.entityId],
                                settings = settings,
                                isPending = pendingToggleIds.contains(pendingToggleKey(row.entityId, row.item.uid)),
                                appWidgetId = appWidgetId,
                                rowContext = rowContext,
                                openInCompanion = openInCompanion
                            )
                            is WidgetRow.SectionHeader -> SectionHeaderRow(row.label, row.isFirst, settings)
                            is WidgetRow.More -> MoreRow(row.count, settings)
                            is WidgetRow.EmptyHint -> EmptyHintRow(settings, if (rowContext.agenda) R.string.widget_agenda_empty else R.string.widget_all_done)
                        }
                    }
                }
            }
        }
    }

    /**
     * The top bar. With the title shown: logo, title, voice, refresh and the +. With the title hidden: a compact
     * row with only voice and the +, so adding never depends on scrolling.
     */
    @Composable
    private fun HeaderBar(
        settings: WidgetSettings,
        titleAction: Action,
        addAction: Action,
        micAction: Action?,
        counts: HeaderCounts
    ) {
        val context = LocalContext.current
        val compact = settings.compactMode
        if (settings.showTitle) {
            val buttonSize = if (compact) 32.dp else 36.dp
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(titleAction),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_logo),
                        contentDescription = null,
                        modifier = GlanceModifier.size(if (compact) 22.dp else 28.dp),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary)
                    )
                    Spacer(GlanceModifier.width(2.dp))
                    Column {
                        Text(
                            text = settings.customTitle.ifBlank { context.getString(R.string.widget_default_title) },
                            style = TextStyle(
                                fontWeight = FontWeight.Medium,
                                fontSize = settings.fontSize.titleSp.sp,
                                color = GlanceTheme.colors.onSurface
                            ),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(2.dp))
                        HeaderCounters(counts, settings)
                    }
                }
                if (micAction != null) {
                    HeaderIconButton(R.drawable.ic_widget_mic, R.string.cd_voice_input, micAction, buttonSize)
                }
                if (RefreshSpinner.isOn(currentState<Preferences>(), TodoWidgetKeys.REFRESHING_UNTIL_KEY)) RefreshSpinnerBox(buttonSize)
                else HeaderIconButton(R.drawable.ic_widget_refresh, R.string.cd_refresh, actionRunCallback<RefreshAction>(), buttonSize)
                Spacer(GlanceModifier.width(4.dp))
                AddButton(addAction, buttonSize)
            }
        } else {
            val buttonSize = if (compact) 28.dp else 32.dp
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 2.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier.defaultWeight().clickable(actionRunCallback<OpenAppAction>()),
                    contentAlignment = Alignment.CenterStart
                ) {
                    HeaderCounters(counts, settings)
                }
                if (micAction != null) {
                    HeaderIconButton(R.drawable.ic_widget_mic, R.string.cd_voice_input, micAction, buttonSize)
                    Spacer(GlanceModifier.width(4.dp))
                }
                AddButton(addAction, buttonSize)
            }
        }
    }

    /** Small pills: overdue (only when something is late), due today, and all open items. */
    @Composable
    private fun HeaderCounters(counts: HeaderCounts, settings: WidgetSettings) {
        val context = LocalContext.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (counts.overdue > 0) {
                CounterPill(
                    context.getString(R.string.widget_count_overdue, counts.overdue),
                    GlanceTheme.colors.errorContainer, GlanceTheme.colors.onErrorContainer, settings
                )
                Spacer(GlanceModifier.width(4.dp))
            }
            CounterPill(
                context.getString(R.string.widget_count_today, counts.today),
                GlanceTheme.colors.secondaryContainer, GlanceTheme.colors.onSecondaryContainer, settings
            )
            Spacer(GlanceModifier.width(4.dp))
            CounterPill(
                context.getString(R.string.widget_count_open, counts.open),
                GlanceTheme.colors.surfaceVariant, GlanceTheme.colors.onSurfaceVariant, settings
            )
        }
    }

    @Composable
    private fun CounterPill(label: String, background: ColorProvider, content: ColorProvider, settings: WidgetSettings) {
        Box(
            modifier = GlanceModifier
                .background(background)
                .cornerRadius(10.dp)
                .padding(horizontal = 7.dp, vertical = 1.dp)
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    fontSize = (settings.fontSize.headerSp - 1f).sp,
                    color = content
                ),
                maxLines = 1
            )
        }
    }

    /** Filled tonal circular + (Material 3 tonal icon button). */
    @Composable
    private fun AddButton(action: Action, size: Dp) {
        Box(
            modifier = GlanceModifier
                .size(size)
                .cornerRadius(size / 2)
                .background(GlanceTheme.colors.primaryContainer)
                .clickable(action),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_add),
                contentDescription = LocalContext.current.getString(R.string.cd_add_item),
                modifier = GlanceModifier.size(size * 0.6f),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer)
            )
        }
    }

    /** Standard (untinted background) circular icon button. */
    @Composable
    private fun HeaderIconButton(@DrawableRes icon: Int, @StringRes description: Int, action: Action, size: Dp) {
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

    /** By-list layout: the list's name as a small primary label; tapping it opens the list in the app. */
    @Composable
    private fun ListHeader(entityId: String, name: String, supportedFeatures: Int?, isFirstHeader: Boolean, icon: ListIconSpec?, settings: WidgetSettings, appWidgetId: String) {
        val topPad = when {
            isFirstHeader -> if (settings.compactMode) 2.dp else 4.dp
            settings.compactMode -> 8.dp
            else -> 14.dp
        }
        val bottomPad = if (settings.compactMode) 2.dp else 4.dp
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
                .clickable(
                    actionRunCallback<AddItemAction>(
                        actionParametersOf(
                            AddItemAction.PARAM_ENTITY_ID to entityId,
                            AddItemAction.PARAM_LIST_NAME to name,
                            AddItemAction.PARAM_SUPPORTED_FEATURES to (supportedFeatures ?: 0).toString(),
                            AddItemAction.PARAM_AUTO_FOCUS to settings.autoFocusOnOpen.toString(),
                            AddItemAction.PARAM_WIDGET_ID to appWidgetId
                        )
                    )
                )
                .padding(start = 4.dp, end = 4.dp, top = topPad, bottom = bottomPad),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                ListIcon(icon, LIST_ICON_DP.dp, GlanceTheme.colors.primary, settings.fontSize.headerSp)
                Spacer(GlanceModifier.width(8.dp))
            }
            Text(
                text = name,
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    fontSize = (settings.fontSize.headerSp + 1f).sp,
                    color = GlanceTheme.colors.primary
                ),
                maxLines = 1
            )
        }
    }

    /** A list's icon: emoji as text, a picture as is, a font/vector icon tinted with [tint]. */
    @Composable
    private fun ListIcon(icon: ListIconSpec, size: Dp, tint: ColorProvider, emojiSp: Float) {
        when (icon) {
            is ListIconSpec.Emoji -> Box(modifier = GlanceModifier.size(size), contentAlignment = Alignment.Center) {
                Text(
                    text = icon.text,
                    style = TextStyle(fontSize = emojiSp.sp),
                    maxLines = 1
                )
            }
            is ListIconSpec.Tinted -> Image(
                provider = ImageProvider(icon.bitmap),
                contentDescription = null,
                modifier = GlanceModifier.size(size),
                colorFilter = ColorFilter.tint(tint)
            )
            is ListIconSpec.Picture -> Image(
                provider = ImageProvider(icon.bitmap),
                contentDescription = null,
                modifier = GlanceModifier.size(size).cornerRadius(size / 2)
            )
        }
    }

    private fun quickAddAction(entityId: String, name: String, supportedFeatures: Int?, appWidgetId: String, startVoice: Boolean): Action =
        actionRunCallback<QuickAddAction>(
            actionParametersOf(
                QuickAddAction.PARAM_ENTITY_ID to entityId,
                QuickAddAction.PARAM_LIST_NAME to name,
                QuickAddAction.PARAM_SUPPORTED_FEATURES to (supportedFeatures ?: 0).toString(),
                QuickAddAction.PARAM_WIDGET_ID to appWidgetId,
                QuickAddAction.PARAM_START_VOICE to startVoice.toString()
            )
        )

    @Composable
    private fun TodoItemRow(
        item: TodoItem,
        entityId: String,
        listName: String,
        supportedFeatures: Int?,
        listIcon: ListIconSpec?,
        settings: WidgetSettings,
        isPending: Boolean,
        appWidgetId: String,
        rowContext: RowContext,
        openInCompanion: Boolean
    ) {
        val context = LocalContext.current
        val task = ParsedTask.from(entityId, listName, item, rowContext.zone)
        val itemColor = HexColor.parse(task.color)
        val vertPad = settings.itemHeight.rowVerticalPaddingDp.dp + (if (settings.compactMode) 0.dp else 2.dp)
        val checkboxBox = if (settings.compactMode) 32.dp else 36.dp
        val checkboxIcon = if (settings.compactMode) 20.dp else 22.dp
        val overdueModifier = if (item.isOverdue) {
            // Light: a faint red wash. Dark: stronger, so the row still stands out on a dark surface.
            GlanceModifier.background(
                color = if (AppPreferencesManager.isDarkTheme(context)) Color(0x47EF5350) else Color(0x18D32F2F)
            )
        } else GlanceModifier

        val toggleAction = actionRunCallback<ToggleItemAction>(
            actionParametersOf(
                ToggleItemAction.PARAM_ENTITY_ID to entityId,
                ToggleItemAction.PARAM_ITEM_UID to item.uid,
                ToggleItemAction.PARAM_COMPLETED to item.isCompleted.toString()
            )
        )

        val viewAction: Action = if (openInCompanion) {
            actionStartActivity(deepLinkIntent(DeepLinks.item(entityId, item.uid)))
        } else actionRunCallback<ViewItemAction>(viewItemParameters(entityId, item.uid, appWidgetId))

        // The row's elements in the user's order (widget settings > Row elements).
        val showHigh = task.priority == TaskPriority.HIGH && !item.isCompleted
        val hasDue = item.due != null && !item.isCompleted
        val elements = RowLayout.visible(settings.rowOrder, hasIcon = listIcon != null, showHigh = showHigh, hasDue = hasDue)
        // Each tappable part of a row adds about 2 KB to the widget update, so a row has at most two: the row
        // itself (opens the item with "checkbox only", else toggles it) and, with "checkbox only", the checkbox.

        val rowModifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(android.R.dimen.system_app_widget_inner_radius)
            .then(overdueModifier)
            .padding(
                start = RowLayout.edgePaddingDp(elements.firstOrNull()).dp,
                top = vertPad,
                end = RowLayout.edgePaddingDp(elements.lastOrNull()).dp,
                bottom = vertPad
            )
            .let {
                when {
                    isPending -> it
                    settings.checkboxOnly -> it.clickable(viewAction)
                    else -> it.clickable(toggleAction)
                }
            }

        // The outer box leaves a hairline gap so tinted (overdue) rows keep their rounded shape.
        Box(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp)) {
            // At most 5 elements and 4 spacers: a Glance Row holds 10 children.
            Row(
                modifier = rowModifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                elements.forEachIndexed { index, element ->
                    if (index > 0) Spacer(GlanceModifier.width(RowLayout.gapDp(elements[index - 1], element).dp))
                    when (element) {
                        WidgetSettings.RowElement.CATEGORY_ICON -> {
                            if (listIcon != null) {
                                ListIcon(listIcon, LIST_ICON_DP.dp, GlanceTheme.colors.primary, settings.fontSize.itemSp - 3f)
                            }
                        }
                        WidgetSettings.RowElement.CHECKBOX -> Box(
                            modifier = GlanceModifier
                                .size(checkboxBox)
                                .cornerRadius(checkboxBox / 2)
                                .let { if (settings.checkboxOnly && !isPending) it.clickable(toggleAction) else it },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                provider = ImageProvider(
                                    when {
                                        isPending -> R.drawable.ic_widget_refresh
                                        item.isCompleted -> R.drawable.ic_widget_circle_checked
                                        else -> R.drawable.ic_widget_circle_unchecked
                                    }
                                ),
                                contentDescription = null,
                                modifier = GlanceModifier.size(if (isPending) checkboxIcon - 4.dp else checkboxIcon),
                                colorFilter = ColorFilter.tint(
                                    when {
                                        isPending -> GlanceTheme.colors.onSurfaceVariant
                                        item.isCompleted -> GlanceTheme.colors.outline
                                        itemColor != null -> ColorProvider(Color(itemColor))
                                        else -> GlanceTheme.colors.primary
                                    }
                                )
                            )
                        }
                        WidgetSettings.RowElement.HIGH_LABEL -> Box(
                            modifier = GlanceModifier
                                .background(Color(0xFFD32F2F)).cornerRadius(8.dp)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = context.getString(R.string.priority_high),
                                style = TextStyle(
                                    fontSize = (settings.fontSize.itemSp - 5).coerceAtLeast(9f).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ColorProvider(Color.White)
                                ),
                                maxLines = 1
                            )
                        }
                        WidgetSettings.RowElement.TITLE -> Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = item.summary.take(RowBudget.TITLE_CHARS),
                                style = TextStyle(
                                    fontSize = settings.fontSize.itemSp.sp,
                                    color = if (item.isCompleted) GlanceTheme.colors.outline
                                    else GlanceTheme.colors.onSurface,
                                    textDecoration = if (item.isCompleted) TextDecoration.LineThrough
                                    else TextDecoration.None
                                ),
                                maxLines = 1,
                                modifier = GlanceModifier.fillMaxWidth()
                            )
                            if (!item.isCompleted) ChipLine(task, rowContext, settings)
                            if (settings.showDescription) {
                                val notes = widgetDescriptionNotes(item.description)
                                if (notes != null) {
                                    Text(
                                        text = notes.take(RowBudget.NOTES_CHARS),
                                        style = TextStyle(
                                            fontSize = (settings.fontSize.itemSp - 3f).coerceAtLeast(10f).sp,
                                            color = if (item.isCompleted) GlanceTheme.colors.outline
                                            else GlanceTheme.colors.onSurfaceVariant
                                        ),
                                        maxLines = 2,
                                        modifier = GlanceModifier.padding(top = 1.dp)
                                    )
                                }
                            }
                        }
                        WidgetSettings.RowElement.DUE -> Text(
                            text = buildWidgetDueText(context, item),
                            style = TextStyle(
                                fontSize = (settings.fontSize.itemSp - 3f).sp,
                                fontWeight = if (item.isOverdue) FontWeight.Medium else FontWeight.Normal,
                                color = if (item.isOverdue) GlanceTheme.colors.error
                                else GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    private fun buildWidgetDueText(context: Context, item: TodoItem): String {
        val now = java.time.LocalDate.now()
        val icon = if (item.isOverdue) "⚠ " else "📅 "

        val dt = item.dueDateTime
        if (dt != null) {
            val dueDate = dt.toLocalDate()
            val daysDiff = java.time.temporal.ChronoUnit.DAYS.between(now, dueDate)
            val timeStr = dt.format(java.time.format.DateTimeFormatter.ofPattern(
                if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
            ))
            val relative = when {
                daysDiff < -1L -> context.getString(R.string.due_days_ago, -daysDiff)
                daysDiff == -1L -> context.getString(R.string.due_yesterday)
                daysDiff == 0L -> context.getString(R.string.due_today_time, timeStr)
                daysDiff == 1L -> context.getString(R.string.due_tomorrow_time, timeStr)
                daysDiff <= 7L -> context.getString(R.string.due_in_days, daysDiff)
                else -> dt.format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
            }
            return icon + relative
        }

        val d = item.dueDate
        if (d != null) {
            val daysDiff = java.time.temporal.ChronoUnit.DAYS.between(now, d)
            val relative = when {
                daysDiff < -1L -> context.getString(R.string.due_days_ago, -daysDiff)
                daysDiff == -1L -> context.getString(R.string.due_yesterday)
                daysDiff == 0L -> context.getString(R.string.due_today)
                daysDiff == 1L -> context.getString(R.string.due_tomorrow)
                daysDiff <= 7L -> context.getString(R.string.due_in_days, daysDiff)
                else -> d.format(java.time.format.DateTimeFormatter.ofPattern("MMM d"))
            }
            return icon + relative
        }

        return ""
    }

    private fun deepLinkIntent(uri: String): Intent =
        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** True when the HA Companion app handles homeassistant:// links. */
    private fun companionResolves(context: Context): Boolean =
        deepLinkIntent(DeepLinks.TITLE).resolveActivity(context.packageManager) != null

    @StringRes
    private fun agendaLabel(group: AgendaGroup): Int = when (group) {
        AgendaGroup.OVERDUE -> R.string.agenda_overdue
        AgendaGroup.TODAY -> R.string.agenda_today
        AgendaGroup.TOMORROW -> R.string.agenda_tomorrow
        AgendaGroup.THIS_WEEK -> R.string.agenda_this_week
        AgendaGroup.LATER -> R.string.agenda_later
        AgendaGroup.NO_DATE -> R.string.agenda_no_date
    }

    /** Agenda group label (Overdue, Today, ...) in the Material small-label style. */
    @Composable
    private fun SectionHeaderRow(label: String, isFirst: Boolean, settings: WidgetSettings) {
        val topPad = when {
            isFirst -> if (settings.compactMode) 2.dp else 4.dp
            settings.compactMode -> 8.dp
            else -> 12.dp
        }
        Text(
            text = label,
            style = TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = settings.fontSize.headerSp.sp,
                color = GlanceTheme.colors.primary
            ),
            maxLines = 1,
            modifier = GlanceModifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = topPad, bottom = 4.dp)
        )
    }

    /**
     * One line of small marks under the title: type, repeat, Low priority and the assignee. Draws nothing when
     * there is nothing to show. The High label is a row element of its own (see [RowLayout]).
     */
    @Composable
    private fun ChipLine(task: ParsedTask, ctx: RowContext, settings: WidgetSettings) {
        val initials = task.assigned?.takeIf { it != ctx.me }?.let { Persons.initials(it, ctx.persons) }
        val typeIcon = when (task.type) {
            TaskType.REMINDER -> R.drawable.ic_chip_bell
            TaskType.ALARM -> R.drawable.ic_chip_alarm
            TaskType.TASK -> null
        }
        val showLow = task.priority == TaskPriority.LOW
        if (typeIcon == null && !task.repeat && !showLow && initials == null) return
        val chipSp = (settings.fontSize.itemSp - 5).coerceAtLeast(9f).sp
        val iconSize = 12.dp
        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            if (typeIcon != null) {
                Image(
                    provider = ImageProvider(typeIcon),
                    contentDescription = null,
                    modifier = GlanceModifier.size(iconSize),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant)
                )
                Spacer(GlanceModifier.width(4.dp))
            }
            if (task.repeat) {
                Image(
                    provider = ImageProvider(R.drawable.ic_chip_repeat),
                    contentDescription = null,
                    modifier = GlanceModifier.size(iconSize),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant)
                )
                Spacer(GlanceModifier.width(4.dp))
            }
            if (showLow) {
                Text(
                    text = LocalContext.current.getString(R.string.priority_low),
                    style = TextStyle(fontSize = chipSp, color = GlanceTheme.colors.outline),
                    maxLines = 1
                )
                Spacer(GlanceModifier.width(4.dp))
            }
            if (initials != null) {
                Box(
                    modifier = GlanceModifier.background(GlanceTheme.colors.secondaryContainer).cornerRadius(8.dp)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = initials,
                        style = TextStyle(fontSize = chipSp, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSecondaryContainer),
                        maxLines = 1
                    )
                }
            }
        }
    }

    /** Ends a group that was cut to fit the update: how many more items there are; opens the app. */
    @Composable
    private fun MoreRow(count: Int, settings: WidgetSettings) {
        Text(
            text = LocalContext.current.getString(R.string.widget_more_in_app, count),
            style = TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = (settings.fontSize.itemSp - 3f).sp,
                color = GlanceTheme.colors.primary
            ),
            maxLines = 1,
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionRunCallback<OpenAppAction>())
                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
        )
    }

    @Composable
    private fun EmptyHintRow(settings: WidgetSettings, @StringRes textRes: Int = R.string.widget_all_done) {
        Text(
            text = LocalContext.current.getString(textRes),
            style = TextStyle(
                fontSize = (settings.fontSize.itemSp - 2).sp,
                color = GlanceTheme.colors.outline
            ),
            modifier = GlanceModifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp)
        )
    }

    /** Null for ThemeMode.SYSTEM; otherwise the wallpaper's dynamic scheme for the forced mode. */
    private fun forcedColorScheme(context: Context): ColorScheme? =
        when (AppPreferencesManager.loadThemeMode(context)) {
            ThemeMode.SYSTEM -> null
            ThemeMode.LIGHT, ThemeMode.DARK ->
                if (AppPreferencesManager.isDarkTheme(context)) dynamicDarkColorScheme(context)
                else dynamicLightColorScheme(context)
        }

    /** The surface color, with the widget's background opacity applied when it is below 100%. */
    @Composable
    private fun widgetBackground(context: Context, settings: WidgetSettings, forced: ColorScheme?): ColorProvider {
        val alpha = settings.backgroundOpacity.coerceIn(0f, 1f)
        if (alpha >= 1f) return GlanceTheme.colors.surface
        return if (forced != null) {
            ColorProvider(forced.surface.copy(alpha = alpha))
        } else {
            DayNightColorProvider(
                day = dynamicLightColorScheme(context).surface.copy(alpha = alpha),
                night = dynamicDarkColorScheme(context).surface.copy(alpha = alpha)
            )
        }
    }

    /**
     * The icon of [list] as the widget draws it, or null when icons are off or disabled for that list.
     * Uses the icon resolved at refresh, falling back to the local override chain like the list header always did.
     */
    private fun resolveListIcon(context: Context, settings: WidgetSettings, list: WidgetListData, sizePx: Int): ListIconSpec? {
        if (!settings.showListIcons) return null
        val fromList = if (list.iconType != null && list.iconValue != null) list.iconType to list.iconValue else null
        val (type, value) = fromList
            ?: ListIconManager.resolveIcon(context, TokenManager.scopedKey(settings.accountId, list.entityId))
                ?.let { it.type.name.lowercase() to it.value }
            ?: return null
        return when (type) {
            "emoji" -> ListIconSpec.Emoji(value)
            "image" -> ListIconManager.loadBitmap(value)?.let { ListIconSpec.Picture(it) }
                ?: mdiListIcon(context, DEFAULT_LIST_MDI_ICON, sizePx)
            else -> mdiListIcon(context, value, sizePx)
        }
    }

    /** Renders an MDI icon as a white mask so the row can tint it for the theme; emoji when it cannot render. */
    private fun mdiListIcon(context: Context, mdiIcon: String, sizePx: Int): ListIconSpec =
        ListIconManager.renderMdiBitmap(context, mdiIcon, sizePx, android.graphics.Color.WHITE)
            ?.let { ListIconSpec.Tinted(it) }
            ?: ListIconSpec.Emoji(ListIconManager.mapMdiToEmoji(mdiIcon) ?: DEFAULT_LIST_EMOJI)

    companion object {
        private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /**
         * Re-renders every widget instance, e.g. after the app's theme setting changes. Returns at once;
         * the work runs in the background. Use [refreshAllNow] from a coroutine to wait for it.
         */
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            refreshScope.launch { refreshAllNow(appContext) }
        }

        /** The refresh button was tapped: every ToDo widget shows the turning circle, since the read serves all. */
        suspend fun startSpinner(context: Context) {
            GlanceAppWidgetManager(context).getGlanceIds(TodoWidget::class.java).forEach { id ->
                RefreshSpinner.start(context, id, TodoWidgetKeys.REFRESHING_UNTIL_KEY)
                TodoWidget().publish(context, id)
            }
        }

        /** Ends the turning circle on [ids], or on every ToDo widget, and redraws those that showed it. */
        suspend fun stopSpinner(context: Context, ids: Collection<GlanceId>? = null, onlyStale: Boolean = false) {
            (ids ?: GlanceAppWidgetManager(context).getGlanceIds(TodoWidget::class.java)).forEach { id ->
                val set = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[TodoWidgetKeys.REFRESHING_UNTIL_KEY] != null
                if (!set || (onlyStale && !RefreshSpinner.isStale(context, id, TodoWidgetKeys.REFRESHING_UNTIL_KEY))) return@forEach
                RefreshSpinner.stop(context, id, TodoWidgetKeys.REFRESHING_UNTIL_KEY)
                TodoWidget().publish(context, id)
            }
        }

        /** Suspending form of [refreshAll]. */
        suspend fun refreshAllNow(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            manager.getGlanceIds(TodoWidget::class.java).forEach { id ->
                try {
                    // A new stamp changes the state, so a running Glance session recomposes and rereads the theme.
                    updateAppWidgetState(context, id) { prefs ->
                        prefs[TodoWidgetKeys.RENDER_STAMP_KEY] = System.currentTimeMillis()
                    }
                    TodoWidget().publish(context, id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("HAdo", "Widget refresh failed", e)
                }
            }
        }
    }
}

/** What a row needs beyond the item itself: who I am, persons, and whether it is the agenda. */
data class RowContext(
    val me: String?,
    val persons: List<Person>,
    val zone: java.time.ZoneId,
    val agenda: Boolean
)

/** Size of a list icon in a row and in a by-list header. */
private const val LIST_ICON_DP = 18f
private const val DEFAULT_LIST_MDI_ICON = "mdi:clipboard-list"
private const val DEFAULT_LIST_EMOJI = "\uD83D\uDCCB" // clipboard

/** How the widget draws a list's icon. */
internal sealed class ListIconSpec {
    /** Emoji, drawn as text in its own colors. */
    data class Emoji(val text: String) : ListIconSpec()
    /** Font or vector icon rendered as a white mask; tinted for the theme when drawn. */
    class Tinted(val bitmap: Bitmap) : ListIconSpec()
    /** A picture the user chose, drawn as is. */
    class Picture(val bitmap: Bitmap) : ListIconSpec()
}

/** The notes shown under an item's title: the description without its header block, or null when blank. */
internal fun widgetDescriptionNotes(description: String?): String? =
    AlmondiaMeta.parse(description).notes.trim().takeIf { it.isNotEmpty() }

sealed class WidgetRow {
    abstract val stableId: Long

    data class Header(val entityId: String, val name: String, val supportedFeatures: Int?, val isFirstHeader: Boolean) : WidgetRow() {
        override val stableId: Long get() = entityId.hashCode().toLong()
    }

    data class Item(val entityId: String, val item: TodoItem, val listName: String = "", val supportedFeatures: Int? = null) : WidgetRow() {
        override val stableId: Long get() = item.uid.hashCode().toLong()
    }

    data class SectionHeader(val group: AgendaGroup, val label: String, val isFirst: Boolean = false) : WidgetRow() {
        override val stableId: Long get() = ("section_" + group.name).hashCode().toLong()
    }

    /** "+N more in the app" under a group that was cut; [key] is the list's entity id or the agenda group. */
    data class More(val key: String, val count: Int) : WidgetRow() {
        override val stableId: Long get() = (key + "_more").hashCode().toLong()
    }

    data class EmptyHint(val entityId: String) : WidgetRow() {
        override val stableId: Long get() = (entityId + "_empty").hashCode().toLong()
    }
}

object TodoWidgetKeys {
    val ALL_LISTS_KEY = stringPreferencesKey("widget_all_lists")
    val PENDING_TOGGLE_IDS_KEY = stringPreferencesKey("widget_pending_toggle_ids")
    val SETTINGS_JSON_KEY = stringPreferencesKey("widget_settings_json")
    val APP_WIDGET_ID_KEY = stringPreferencesKey("widget_app_widget_id")
    val SERVER_REMOVED_KEY = booleanPreferencesKey("widget_server_removed")
    /** Bumped by TodoWidget.refreshAll so a running session recomposes (theme changes live outside the state). */
    val RENDER_STAMP_KEY = longPreferencesKey("widget_render_stamp")
    /** Set by the refresh button, see [RefreshSpinner]. */
    val REFRESHING_UNTIL_KEY = longPreferencesKey("widget_refreshing_until")
    /** Item limit left behind by an update that came out too large (see TodoWidget.publish); absent normally. */
    val ROW_LIMIT_KEY = intPreferencesKey("widget_row_limit")
}

fun pendingToggleKey(entityId: String, itemUid: String): String = "$entityId|$itemUid"
