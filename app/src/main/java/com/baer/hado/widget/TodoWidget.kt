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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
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
import com.baer.hado.almondia.QuickFilter
import com.baer.hado.almondia.TaskFilter
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import com.baer.hado.almondia.HeaderCounts
import com.baer.hado.almondia.WidgetFilter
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
import androidx.glance.material3.ColorProviders as M3ColorProviders

data class WidgetListData(
    val entityId: String,
    val name: String,
    val items: List<TodoItem>,
    val iconType: String? = null,  // "emoji", "mdi" or "image"
    val iconValue: String? = null,  // emoji chars, mdi:name, or absolute file path
    val supportedFeatures: Int? = null,
    /** "checklist" or "template" for a list of that kind (see [com.baer.hado.almondia.ListKinds]); null is a task list. */
    val kind: String? = null
) {
    /** False for checklists and templates, which never show as tasks. */
    val isTaskList: Boolean get() = com.baer.hado.almondia.ListKinds.fromStored(kind) == com.baer.hado.almondia.ListKind.TASKS
}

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
        val shownLists = WidgetLists.shown(allLists, settings).let { shown ->
            if (!settings.showCompleted) {
                shown.map { list -> list.copy(items = list.items.filter { !it.isCompleted }) }
            } else {
                shown
            }
        }

        // What the person tapped in the header: one of the counters, and any categories.
        val filter = TodoWidgetKeys.filter(prefs).within(shownLists.map { it.entityId })
        val lists = filter.categories(shownLists) { it.entityId }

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
            types = settings.typeFilter,
            sharedListIds = AppPreferencesManager.loadSharedLists(context, settings.accountId)
        )
        val allSections = Agenda.build(
            lists.map { ListInput(it.entityId, it.name, it.items) },
            taskFilter, mePersonId, java.time.Clock.system(zone)
        )
        // The counters say what a tap on them shows: they follow the settings and the picked categories, in either
        // layout, but not the counter that is on.
        val headerCounts = HeaderCounts.from(allSections)
        val agendaSections = if (rowContext.agenda) filter.sections(allSections) else emptyList()
        val now = java.time.LocalDateTime.now(zone)
        val listsForRows = if (rowContext.agenda) lists else lists.map { list ->
            list.copy(items = list.items.filter { item ->
                val task = ParsedTask.from(list.entityId, list.name, item, zone)
                taskFilter.accepts(task, mePersonId) && filter.quick?.keeps(task, now) != false
            })
        }.filter { filter.quick == null || it.items.isNotEmpty() }

        // Decided at compose time: launching from a callback hits background activity launch limits.
        val openInCompanion = settings.openItemsIn == WidgetSettings.OpenItemsIn.TASKS_AND_REMINDERS &&
            companionResolves(context)
        val titleAction: Action = if (openInCompanion) {
            actionStartActivity(deepLinkIntent(DeepLinks.TITLE))
        } else {
            actionRunCallback<OpenAppAction>()
        }

        // The fixed + adds to the first list shown (an agenda has no single list); the editor offers the rest.
        val candidatesJson = EditorListCandidate.toJson(shownLists)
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

        val hideListHeader = settings.hideSingleListName && shownLists.size == 1 && !rowContext.agenda

        // One icon per list, shared by its header and every row of it.
        val listIconPx = (LIST_ICON_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val listIcons: Map<String, ListIconSpec?> = lists.associate { list ->
            list.entityId to resolveListIcon(context, settings, list, listIconPx)
        }

        // The same colors as the People and Money widgets: cards on a quiet backdrop.
        val feedColors = FeedColors.from(
            dynamicLightColorScheme(context), dynamicDarkColorScheme(context),
            if (forced == null) null else AppPreferencesManager.isDarkTheme(context),
            settings.backgroundOpacity
        )
        val lastSync = prefs[TodoWidgetKeys.LAST_SYNC_KEY] ?: 0L
        val updated: String? = if (lastSync > 0L) {
            context.getString(
                if (prefs[TodoWidgetKeys.SYNC_FAILED_KEY] == true) R.string.feed_stale else R.string.feed_updated,
                feedTimeText(lastSync)
            )
        } else null

        val outerPadding = if (settings.compactMode) 8.dp else 14.dp
        CompositionLocalProvider(LocalFeedColors provides feedColors) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(feedColors.frame)
                .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                .padding(horizontal = outerPadding, vertical = outerPadding)
        ) {
            // Fixed header: never scrolls, always holds the +.
            HeaderBar(
                settings, titleAction, addAction, micAction, headerCounts, updated,
                filter, pickCategories = if (shownLists.size > 1) pickCategoriesAction(context, appWidgetId) else null
            )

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
                val groups = mutableListOf<WidgetGroup>()
                if (rowContext.agenda) {
                    RowBudget.limitAgenda(agendaSections, maxItems).forEach { limited ->
                        val section = limited.section
                        groups.add(
                            WidgetGroup(
                                key = "section_" + section.group.name,
                                label = context.getString(agendaLabel(section.group)),
                                items = section.tasks.map { task ->
                                    val list = lists.first { it.entityId == task.entityId }
                                    WidgetRow.Item(task.entityId, task.item, list.name, list.supportedFeatures, section.group)
                                },
                                more = limited.hidden,
                                section = section.group
                            )
                        )
                        itemRows += section.tasks.size
                    }
                    if (agendaSections.isEmpty()) {
                        groups.add(WidgetGroup(key = "agenda_empty", label = "", items = emptyList(), heading = false, empty = true))
                    }
                } else {
                    val shares = RowBudget.fairShare(listsForRows.map { it.items.size }, maxItems)
                    listsForRows.forEachIndexed { index, list ->
                        // Open items first, then completed ones.
                        val ordered = list.items.filter { !it.isCompleted } + list.items.filter { it.isCompleted }
                        val shown = ordered.take(shares[index])
                        groups.add(
                            WidgetGroup(
                                key = list.entityId,
                                label = list.name,
                                items = shown.map { WidgetRow.Item(list.entityId, it, list.name, list.supportedFeatures) },
                                more = ordered.size - shown.size,
                                list = list,
                                heading = !hideListHeader,
                                open = list.items.count { !it.isCompleted },
                                empty = list.items.isEmpty()
                            )
                        )
                        itemRows += shown.size
                    }
                    if (listsForRows.isEmpty()) {
                        groups.add(WidgetGroup(key = "filter_empty", label = "", items = emptyList(), heading = false, empty = true))
                    }
                }
                lastItemRows = itemRows

                val emptyText = when {
                    filter.quick == QuickFilter.OVERDUE -> R.string.widget_filter_none_overdue
                    filter.quick == QuickFilter.TODAY -> R.string.widget_filter_none_today
                    rowContext.agenda -> R.string.widget_agenda_empty
                    else -> R.string.widget_all_done
                }
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(groups, itemId = { it.stableId }) { group ->
                        GroupCard(group, group.list?.let { listIcons[it.entityId] }, settings, appWidgetId, emptyText) { row ->
                            TodoItemRow(
                                item = row.item,
                                entityId = row.entityId,
                                listName = row.listName,
                                supportedFeatures = row.supportedFeatures,
                                listIcon = listIcons[row.entityId],
                                settings = settings,
                                isPending = pendingToggleIds.contains(pendingToggleKey(row.entityId, row.item.uid)),
                                appWidgetId = appWidgetId,
                                rowContext = rowContext,
                                openInCompanion = openInCompanion,
                                section = row.section
                            )
                        }
                    }
                }
            }
        }
        }
    }

    /**
     * One group as a card: its heading, then its items on the card. The whole card is one entry of the list;
     * [FeedRows] keeps each column within what Glance draws.
     */
    @Composable
    private fun GroupCard(
        group: WidgetGroup,
        icon: ListIconSpec?,
        settings: WidgetSettings,
        appWidgetId: String,
        @StringRes emptyText: Int,
        row: @Composable (WidgetRow.Item) -> Unit
    ) {
        val colors = LocalFeedColors.current
        val compact = settings.compactMode
        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = if (compact) 6.dp else 8.dp)) {
            if (group.heading) GroupHeading(group, icon, settings, appWidgetId)
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(colors.card)
                    .cornerRadius(18.dp)
                    .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 2.dp else 4.dp)
            ) {
                FeedRows(group.items, row)
                if (group.empty) EmptyHintRow(settings, emptyText)
                if (group.more > 0) MoreRow(group.more, settings)
            }
        }
    }

    /**
     * The line over a card. An agenda group gets its own icon, and Overdue is red. A list gets its own icon and
     * how many items are open; tapping it adds an item to that list.
     */
    @Composable
    private fun GroupHeading(group: WidgetGroup, icon: ListIconSpec?, settings: WidgetSettings, appWidgetId: String) {
        val colors = LocalFeedColors.current
        val ink = if (group.section == AgendaGroup.OVERDUE) colors.bad else colors.accent
        val list = group.list
        val base = GlanceModifier.fillMaxWidth().cornerRadius(10.dp)
        val tappable = if (list != null) {
            base.clickable(
                actionRunCallback<AddItemAction>(
                    actionParametersOf(
                        AddItemAction.PARAM_ENTITY_ID to list.entityId,
                        AddItemAction.PARAM_LIST_NAME to list.name,
                        AddItemAction.PARAM_SUPPORTED_FEATURES to (list.supportedFeatures ?: 0).toString(),
                        AddItemAction.PARAM_AUTO_FOCUS to settings.autoFocusOnOpen.toString(),
                        AddItemAction.PARAM_WIDGET_ID to appWidgetId
                    )
                )
            )
        } else base
        Row(
            modifier = tappable.padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = if (settings.compactMode) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val section = group.section
            if (section != null) {
                Image(
                    provider = ImageProvider(sectionIcon(section)),
                    contentDescription = null,
                    modifier = GlanceModifier.size(15.dp),
                    colorFilter = ColorFilter.tint(ink)
                )
                Spacer(GlanceModifier.width(6.dp))
            } else if (icon != null) {
                ListIcon(icon, 16.dp, ink, settings.fontSize.headerSp)
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(
                text = group.label,
                style = TextStyle(fontWeight = FontWeight.Medium, fontSize = settings.fontSize.headerSp.sp, color = ink),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            if (group.open != null) {
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = LocalContext.current.getString(R.string.widget_count_open, group.open),
                    style = TextStyle(fontSize = (settings.fontSize.headerSp - 1f).sp, color = colors.muted),
                    maxLines = 1
                )
            }
        }
    }

    @DrawableRes
    private fun sectionIcon(group: AgendaGroup): Int = when (group) {
        AgendaGroup.OVERDUE -> R.drawable.ic_line_alert
        AgendaGroup.TODAY -> R.drawable.ic_line_sun
        AgendaGroup.NO_DATE -> R.drawable.ic_line_inbox
        AgendaGroup.TOMORROW, AgendaGroup.THIS_WEEK, AgendaGroup.LATER -> R.drawable.ic_line_calendar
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
        counts: HeaderCounts,
        updated: String?,
        filter: WidgetFilter,
        pickCategories: Action?
    ) {
        val context = LocalContext.current
        val compact = settings.compactMode
        val widgetWidth = feedWidgetWidthDp()
        val inside = if (widgetWidth > 0) widgetWidth - 2 * (if (compact) 8 else 14) else 0
        if (settings.showTitle) {
            val buttonSize = if (compact) 32.dp else 36.dp
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 0.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(titleAction),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // ToDo's own logo, in its own colors.
                    Image(
                        provider = ImageProvider(R.drawable.ic_logo_todo),
                        contentDescription = null,
                        modifier = GlanceModifier.size(if (compact) 22.dp else 28.dp)
                    )
                    Spacer(GlanceModifier.width(8.dp))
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
                        if (updated != null) {
                            Text(
                                text = updated,
                                style = TextStyle(
                                    fontSize = (settings.fontSize.headerSp - 1f).sp,
                                    color = GlanceTheme.colors.onSurfaceVariant
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
                if (micAction != null) {
                    HeaderIconButton(R.drawable.ic_widget_mic, R.string.cd_voice_input, micAction, buttonSize)
                }
                if (RefreshSpinner.isOn(currentState<Preferences>(), TodoWidgetKeys.REFRESHING_UNTIL_KEY)) RefreshSpinnerBox(buttonSize)
                else HeaderIconButton(R.drawable.ic_line_refresh, R.string.cd_refresh, actionRunCallback<RefreshAction>(), buttonSize)
                Spacer(GlanceModifier.width(4.dp))
                AddButton(addAction, buttonSize)
            }
            // The counters on a row of their own, like the tabs of the Money widget.
            Box(
                modifier = GlanceModifier.fillMaxWidth().padding(bottom = if (compact) 2.dp else 5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                HeaderFilters(counts, filter, pickCategories, settings, inside)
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
                    val buttons = buttonSize.value.toInt() + if (micAction != null) buttonSize.value.toInt() + 4 else 0
                    HeaderFilters(counts, filter, pickCategories, settings, if (inside > 0) inside - buttons else 0)
                }
                if (micAction != null) {
                    HeaderIconButton(R.drawable.ic_widget_mic, R.string.cd_voice_input, micAction, buttonSize)
                    Spacer(GlanceModifier.width(4.dp))
                }
                AddButton(addAction, buttonSize)
            }
        }
    }

    /**
     * The counters, each a filter: overdue (only when something is late, or while it is on), due today, and all
     * open items. Then the category button, and a clear button while anything is filtered. A filter that is on is
     * filled with a strong color. [widthDp] is the room for the row, 0 when unknown.
     */
    @Composable
    private fun HeaderFilters(
        counts: HeaderCounts, filter: WidgetFilter, pickCategories: Action?, settings: WidgetSettings, widthDp: Int
    ) {
        val context = LocalContext.current
        val colors = LocalFeedColors.current
        val counters = buildList {
            if (counts.overdue > 0 || filter.quick == QuickFilter.OVERDUE) {
                add(Counter(QuickFilter.OVERDUE, R.drawable.ic_line_alert, R.string.widget_count_overdue, counts.overdue))
            }
            add(Counter(QuickFilter.TODAY, R.drawable.ic_line_calendar, R.string.widget_count_today, counts.today))
            add(Counter(QuickFilter.OPEN, R.drawable.ic_line_list, R.string.widget_count_open, counts.open))
        }
        // The one that goes when there is no room for all: open, unless it is the filter that is on.
        val spare = if (filter.quick == QuickFilter.OPEN) QuickFilter.TODAY else QuickFilter.OPEN
        val height = if (settings.compactMode) 22 else 26
        val picked = if (filter.lists.isEmpty()) "" else filter.lists.size.toString()
        val fit = FilterBarFit.of(
            widthDp,
            labels = counters.sortedBy { it.filter == spare }.map { FilterBarFit.Label(context.getString(it.label, it.count), it.count.toString()) },
            categories = picked.takeIf { pickCategories != null },
            clear = filter.isOn,
            pillHeightDp = height,
            text = headerTextWidth(context, settings)
        )
        val shown = if (fit.everyCounter) counters else counters.filter { it.filter != spare }
        // Three counters, the category button and the clear button, with their gaps: 9 of the 10 a Glance Row holds.
        Row(verticalAlignment = Alignment.CenterVertically) {
            shown.forEachIndexed { index, counter ->
                if (index > 0) Spacer(GlanceModifier.width(fit.gapDp.dp))
                val on = filter.quick == counter.filter
                val late = counter.filter == QuickFilter.OVERDUE
                FilterPill(
                    icon = counter.icon.takeIf { fit.icons },
                    label = if (fit.words) context.getString(counter.label, counter.count) else counter.count.toString(),
                    description = when {
                        on -> context.getString(R.string.widget_filter_on, context.getString(counter.label, counter.count))
                        !fit.words -> context.getString(counter.label, counter.count)
                        else -> null
                    },
                    background = when {
                        on && late -> colors.bad
                        on -> colors.accent
                        late -> colors.badBack
                        else -> colors.chip
                    },
                    content = when {
                        on && late -> GlanceTheme.colors.onError
                        on -> GlanceTheme.colors.onPrimary
                        late -> colors.bad
                        else -> colors.text
                    },
                    action = actionRunCallback<QuickFilterAction>(
                        actionParametersOf(QuickFilterAction.PARAM_FILTER to counter.filter.name)
                    ),
                    height = height.dp,
                    padding = fit.paddingDp.dp,
                    settings = settings
                )
            }
            if (pickCategories != null) {
                Spacer(GlanceModifier.width(fit.gapDp.dp))
                val on = filter.lists.isNotEmpty()
                FilterPill(
                    icon = R.drawable.ic_line_categories,
                    label = picked,
                    description = context.getString(R.string.widget_filter_categories),
                    background = if (on) colors.accent else colors.chip,
                    content = if (on) GlanceTheme.colors.onPrimary else colors.text,
                    action = pickCategories,
                    height = height.dp,
                    padding = fit.paddingDp.dp,
                    settings = settings,
                    arrow = fit.arrow
                )
            }
            if (filter.isOn) {
                Spacer(GlanceModifier.width(fit.gapDp.dp))
                Box(
                    modifier = GlanceModifier
                        .size(width = height.dp, height = height.dp + TAP_MARGIN)
                        .clickable(actionRunCallback<ClearFiltersAction>()),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = GlanceModifier.size(height.dp).cornerRadius(height.dp / 2).background(colors.chip),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_line_close),
                            contentDescription = context.getString(R.string.widget_filter_clear),
                            modifier = GlanceModifier.size(14.dp),
                            colorFilter = ColorFilter.tint(colors.text)
                        )
                    }
                }
            }
        }
    }

    /** Opens the list of categories to tick; null when it isn't known which widget this is. */
    private fun pickCategoriesAction(context: Context, appWidgetId: String): Action? =
        appWidgetId.toIntOrNull()?.let { actionStartActivity(CategoryFilterActivity.intent(context, it)) }

    /** Measures the header's text in dp, in the phone's own font and text size. */
    private fun headerTextWidth(context: Context, settings: WidgetSettings): (String) -> Float {
        val metrics = context.resources.displayMetrics
        val paint = android.text.TextPaint().apply {
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            textSize = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, settings.fontSize.headerSp - 1f, metrics
            )
        }
        return { text -> kotlin.math.ceil(paint.measureText(text)) / metrics.density }
    }

    /** One counter of the header: what a tap filters to, and how it is drawn. */
    private class Counter(val filter: QuickFilter, @DrawableRes val icon: Int, @StringRes val label: Int, val count: Int)

    /** A pill to tap. The area that takes the tap is a little taller than the pill. */
    @Composable
    private fun FilterPill(
        @DrawableRes icon: Int?, label: String, description: String?, background: ColorProvider, content: ColorProvider,
        action: Action, height: Dp, padding: Dp, settings: WidgetSettings, arrow: Boolean = false
    ) {
        Box(modifier = GlanceModifier.height(height + TAP_MARGIN).clickable(action), contentAlignment = Alignment.Center) {
            Row(
                modifier = GlanceModifier.height(height).cornerRadius(height / 2).background(background)
                    .padding(horizontal = padding)
                    .let { if (description != null) it.semantics { contentDescription = description } else it },
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Image(
                        provider = ImageProvider(icon),
                        contentDescription = null,
                        modifier = GlanceModifier.size(FilterBarFit.ICON_DP.dp),
                        colorFilter = ColorFilter.tint(content)
                    )
                    if (label.isNotEmpty()) Spacer(GlanceModifier.width(FilterBarFit.ICON_GAP_DP.dp))
                }
                if (label.isNotEmpty()) {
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
                if (arrow) {
                    Spacer(GlanceModifier.width(FilterBarFit.ARROW_GAP_DP.dp))
                    Image(
                        provider = ImageProvider(R.drawable.ic_line_chevron_down),
                        contentDescription = null,
                        modifier = GlanceModifier.size(FilterBarFit.ARROW_DP.dp),
                        colorFilter = ColorFilter.tint(content)
                    )
                }
            }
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
        openInCompanion: Boolean,
        section: AgendaGroup?
    ) {
        val context = LocalContext.current
        val task = ParsedTask.from(entityId, listName, item, rowContext.zone)
        val itemColor = HexColor.parse(task.color)
        val vertPad = settings.itemHeight.rowVerticalPaddingDp.dp + (if (settings.compactMode) 0.dp else 2.dp)
        val checkboxBox = if (settings.compactMode) 32.dp else 36.dp
        val checkboxIcon = if (settings.compactMode) 20.dp else 22.dp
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
        val due = if (item.due != null && !item.isCompleted) dueLabel(context, item, section) else null
        val hasDue = due != null
        val elements = RowLayout.visible(settings.rowOrder, hasIcon = listIcon != null, showHigh = showHigh, hasDue = hasDue)
        // Each tappable part of a row adds about 2 KB to the widget update, so a row has at most two: the row
        // itself (opens the item with "checkbox only", else toggles it) and, with "checkbox only", the checkbox.

        val rowModifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(12.dp)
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
                                ListTile(listIcon, listName, if (settings.compactMode) 24.dp else 28.dp, settings.fontSize.itemSp - 3f)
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
                                    fontWeight = if (item.isCompleted) FontWeight.Normal else FontWeight.Medium,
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
                        WidgetSettings.RowElement.DUE -> {
                            if (due != null) DueMark(due, settings)
                        }
                    }
                }
            }
        }
    }

    /** A list's icon on a tile in the list's own color, like the tiles of the People and Money widgets. */
    @Composable
    private fun ListTile(icon: ListIconSpec, listName: String, size: Dp, emojiSp: Float) {
        if (icon is ListIconSpec.Picture) {
            ListIcon(icon, size, GlanceTheme.colors.primary, emojiSp)
            return
        }
        val tile = LocalFeedColors.current.tile(TileLooks.ofName(listName)?.hue ?: TileLooks.hueOf(listName))
        Box(
            modifier = GlanceModifier.size(size).cornerRadius(size * 0.3f).background(tile.back),
            contentAlignment = Alignment.Center
        ) {
            ListIcon(icon, size * 0.6f, tile.ink, emojiSp)
        }
    }

    /** When an item is due: a red pill when it is late, a pill for a time of day, plain words for a day. */
    @Composable
    private fun DueMark(due: DueLabel, settings: WidgetSettings) {
        val colors = LocalFeedColors.current
        if (due.kind == DueKind.PLAIN) {
            Text(
                text = due.text,
                style = TextStyle(fontSize = (settings.fontSize.itemSp - 3f).sp, color = colors.muted),
                maxLines = 1
            )
            return
        }
        val late = due.kind == DueKind.LATE
        val ink = if (late) colors.bad else colors.onSelected
        Row(
            modifier = GlanceModifier
                .cornerRadius(11.dp)
                .background(if (late) colors.badBack else colors.selected)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (late) {
                Image(
                    provider = ImageProvider(R.drawable.ic_line_alert),
                    contentDescription = null,
                    modifier = GlanceModifier.size(12.dp),
                    colorFilter = ColorFilter.tint(ink)
                )
                Spacer(GlanceModifier.width(4.dp))
            }
            Text(
                text = due.text,
                style = TextStyle(fontWeight = FontWeight.Medium, fontSize = (settings.fontSize.itemSp - 4f).sp, color = ink),
                maxLines = 1
            )
        }
    }

    private fun dueLabel(context: Context, item: TodoItem, section: AgendaGroup?): DueLabel? {
        val clock = java.time.format.DateTimeFormatter.ofPattern(
            if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        )
        val shortDate = java.time.format.DateTimeFormatter.ofPattern("MMM d")
        return DueLabels.of(
            today = java.time.LocalDate.now(),
            dueDate = item.dueDate,
            dueTime = item.dueDateTime,
            overdue = item.isOverdue,
            section = section,
            clock = { it.format(clock) },
            shortDate = { it.format(shortDate) },
            words = object : DueWords {
                override fun daysAgo(days: Long) = context.getString(R.string.due_days_ago, days)
                override val yesterday get() = context.getString(R.string.due_yesterday)
                override val today get() = context.getString(R.string.due_today)
                override val tomorrow get() = context.getString(R.string.due_tomorrow)
                override fun todayAt(time: String) = context.getString(R.string.due_today_time, time)
                override fun tomorrowAt(time: String) = context.getString(R.string.due_tomorrow_time, time)
                override fun inDays(days: Long) = context.getString(R.string.due_in_days, days)
            }
        )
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

        /** How much taller than a filter pill the area around it is that takes the tap. */
        private val TAP_MARGIN = 10.dp

        /** Draws one widget again from what is saved, in the background. */
        fun redraw(context: Context, appWidgetId: Int) {
            val appContext = context.applicationContext
            refreshScope.launch {
                try {
                    TodoWidget().publish(appContext, GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("HAdo", "Redraw of widget $appWidgetId failed", e)
                }
            }
        }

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

/**
 * One card of the widget: an agenda group or a list, with the items drawn in it. A card is one entry of the
 * widget's list, the way the People and Money widgets draw theirs.
 */
internal data class WidgetGroup(
    val key: String,
    val label: String,
    val items: List<WidgetRow.Item>,
    /** Items left out to keep the update small; they are in the app. */
    val more: Int = 0,
    val section: AgendaGroup? = null,
    /** Set in the by-list layout when the list's name is shown above its card. */
    val list: WidgetListData? = null,
    val heading: Boolean = true,
    val open: Int? = null,
    /** Nothing to draw: the card says so. */
    val empty: Boolean = false
) {
    val stableId: Long get() = key.hashCode().toLong()
}

sealed class WidgetRow {
    abstract val stableId: Long

    data class Header(val entityId: String, val name: String, val supportedFeatures: Int?, val isFirstHeader: Boolean) : WidgetRow() {
        override val stableId: Long get() = entityId.hashCode().toLong()
    }

    data class Item(
        val entityId: String,
        val item: TodoItem,
        val listName: String = "",
        val supportedFeatures: Int? = null,
        /** The agenda group the row stands in; null in the by-list layout. */
        val section: AgendaGroup? = null
    ) : WidgetRow() {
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
    /** When the lists were last read. Absent until the first read after an update of the app. */
    val LAST_SYNC_KEY = longPreferencesKey("widget_last_sync")
    /** True when the last read failed: what is shown is from [LAST_SYNC_KEY]. */
    val SYNC_FAILED_KEY = booleanPreferencesKey("widget_sync_failed")
    /** The counter that is on in the header, by [QuickFilter] name; absent when none is. */
    val QUICK_FILTER_KEY = stringPreferencesKey("widget_quick_filter")
    /** The categories (list ids) picked in the header; absent when all show. */
    val FILTER_LISTS_KEY = stringSetPreferencesKey("widget_filter_lists")

    fun filter(prefs: Preferences): WidgetFilter =
        WidgetFilter(QuickFilter.parse(prefs[QUICK_FILTER_KEY]), prefs[FILTER_LISTS_KEY].orEmpty())

    fun putFilter(prefs: MutablePreferences, filter: WidgetFilter) {
        val quick = filter.quick
        if (quick == null) prefs.remove(QUICK_FILTER_KEY) else prefs[QUICK_FILTER_KEY] = quick.name
        if (filter.lists.isEmpty()) prefs.remove(FILTER_LISTS_KEY) else prefs[FILTER_LISTS_KEY] = filter.lists
    }
}

fun pendingToggleKey(entityId: String, itemUid: String): String = "$entityId|$itemUid"
