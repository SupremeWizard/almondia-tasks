package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import android.content.Intent
import com.baer.hado.almondia.DeepLinks
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.currentState
import androidx.glance.Image
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.baer.hado.R
import com.baer.hado.almondia.Agenda
import com.baer.hado.almondia.AgendaGroup
import com.baer.hado.almondia.AssignedFilter
import com.baer.hado.almondia.HexColor
import com.baer.hado.almondia.ListInput
import com.baer.hado.almondia.ParsedTask
import com.baer.hado.almondia.CategoryColors
import com.baer.hado.almondia.Person
import com.baer.hado.almondia.Persons
import com.baer.hado.almondia.TaskFilter
import com.baer.hado.almondia.TaskPriority
import com.baer.hado.almondia.TaskType
import androidx.glance.unit.ColorProvider
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException

data class WidgetListData(
    val entityId: String,
    val name: String,
    val items: List<TodoItem>,
    val iconType: String? = null,  // "emoji" or "image"
    val iconValue: String? = null,  // emoji chars or absolute file path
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
            manager.updateAppWidget(appWidgetId, compose(context, id, manager.getAppWidgetOptions(appWidgetId)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("HAdo", "Direct widget render failed", e)
        }
        update(context, id)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                WidgetContent()
            }
        }
    }

    @Composable
    private fun WidgetContent() {
        val prefs = currentState<Preferences>()
        val listsJson = prefs[TodoWidgetKeys.ALL_LISTS_KEY] ?: "[]"
        val pendingToggleJson = prefs[TodoWidgetKeys.PENDING_TOGGLE_IDS_KEY] ?: "[]"
        val settingsJson = prefs[TodoWidgetKeys.SETTINGS_JSON_KEY]
        val appWidgetId = prefs[TodoWidgetKeys.APP_WIDGET_ID_KEY] ?: ""

        val allLists = try {
            val type = object : TypeToken<List<WidgetListData>>() {}.type
            Gson().fromJson<List<WidgetListData>>(listsJson, type)
        } catch (_: Exception) {
            emptyList()
        }

        val settings = try {
            WidgetSettingsManager.parseJson(settingsJson)
        } catch (_: Exception) {
            WidgetSettings()
        }

        val pendingToggleIds = try {
            val type = object : TypeToken<List<String>>() {}.type
            Gson().fromJson<List<String>>(pendingToggleJson, type).toSet()
        } catch (_: Exception) {
            emptySet()
        }
        val context = LocalContext.current

        // Apply display filters
        val lists = allLists.let { raw ->
            val selectedLists = if (settings.selectedListIds.isNotEmpty()) {
                raw.filter { it.entityId in settings.selectedListIds }
            } else {
                raw
            }
            val orderedLists = if (settings.listOrder.isNotEmpty()) {
                val orderMap = settings.listOrder.withIndex().associate { (i, id) -> id to i }
                selectedLists.sortedBy { orderMap[it.entityId] ?: Int.MAX_VALUE }
            } else {
                selectedLists
            }
            if (!settings.showCompleted) {
                orderedLists.map { list -> list.copy(items = list.items.filter { !it.isCompleted }) }
            } else {
                orderedLists
            }
        }

        // Almondia: who I am, persons, category colors, and the per-widget filters.
        val zone = java.time.ZoneId.systemDefault()
        val mePersonId = AlmondiaStore.mePersonId(context, settings.accountId, settings)
        val rowContext = RowContext(
            me = mePersonId,
            persons = AlmondiaStore.persons(context, settings.accountId),
            colors = AlmondiaStore.colors(context, settings.accountId),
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

        val hideListHeader = settings.hideSingleListName && lists.size == 1 && !rowContext.agenda
        val singleAddTarget = hideListHeader || rowContext.agenda
        val showMic = settings.showWidgetMic && VoiceInput.isAvailable(context)

        val outerPadding = if (settings.compactMode) 6.dp else 12.dp
        val headerBottomPad = if (settings.compactMode) 4.dp else 8.dp
        val isDarkTheme = (LocalContext.current.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val bgModifier = if (settings.backgroundOpacity < 1.0f) {
            val baseColor = if (isDarkTheme) Color.Black else Color.White
            GlanceModifier.background(color = baseColor.copy(alpha = settings.backgroundOpacity))
        } else {
            GlanceModifier.background(colorProvider = GlanceTheme.colors.widgetBackground)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(bgModifier)
                .cornerRadius(16.dp)
                .padding(vertical = outerPadding)
        ) {
            // Top bar
            if (settings.showTitle) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(bottom = headerBottomPad, start = outerPadding, end = outerPadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .clickable(titleAction),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            provider = ImageProvider(R.mipmap.ic_launcher_monochrome),
                            contentDescription = null,
                            modifier = GlanceModifier.size(48.dp),
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary)
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = settings.customTitle.ifBlank { LocalContext.current.getString(R.string.widget_default_title) },
                            style = TextStyle(
                                fontWeight = FontWeight.Bold,
                                fontSize = settings.fontSize.titleSp.sp,
                                color = GlanceTheme.colors.onSurface
                            ),
                            maxLines = 1
                        )
                    }
                    if (singleAddTarget) {
                        QuickAddButtons(lists.first(), appWidgetId, showMic)
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = LocalContext.current.getString(R.string.cd_refresh),
                        modifier = GlanceModifier
                            .size(22.dp)
                            .clickable(actionRunCallback<RefreshAction>()),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant)
                    )
                }
            }

            if (lists.isEmpty()) {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = LocalContext.current.getString(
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
                val rows = mutableListOf<WidgetRow>()
                if (rowContext.agenda) {
                    val ctx = LocalContext.current
                    agendaSections.forEach { section ->
                        rows.add(WidgetRow.SectionHeader(section.group, ctx.getString(agendaLabel(section.group))))
                        section.tasks.forEach { task ->
                            val list = lists.first { it.entityId == task.entityId }
                            rows.add(WidgetRow.Item(task.entityId, task.item, list.name, list.supportedFeatures))
                        }
                    }
                    if (agendaSections.isEmpty()) rows.add(WidgetRow.EmptyHint("agenda"))
                }
                val anyListHasIcon = settings.showListIcons && lists.any { list ->
                    (list.iconType != null && list.iconValue != null) ||
                        ListIconManager.resolveIcon(context, TokenManager.scopedKey(settings.accountId, list.entityId)) != null
                }
                if (!rowContext.agenda) listsForRows.forEachIndexed { index, list ->
                    if (!hideListHeader) {
                        rows.add(WidgetRow.Header(list.entityId, list.name, list.iconType, list.iconValue, list.supportedFeatures, isFirstHeader = index == 0))
                    }
                    val activeItems = list.items.filter { !it.isCompleted }
                    val completedItems = list.items.filter { it.isCompleted }
                    if (activeItems.isEmpty() && completedItems.isEmpty()) {
                        rows.add(WidgetRow.EmptyHint(list.entityId))
                    }
                    for (item in activeItems) {
                        rows.add(WidgetRow.Item(list.entityId, item, list.name, list.supportedFeatures))
                    }
                    for (item in completedItems) {
                        rows.add(WidgetRow.Item(list.entityId, item, list.name, list.supportedFeatures))
                    }
                }
                // Without header and top bar the widget has no other add entry point.
                if (singleAddTarget && !settings.showTitle) {
                    rows.add(WidgetRow.AddRow(lists.first().entityId))
                }

                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(rows, itemId = { it.stableId }) { row ->
                        when (row) {
                            is WidgetRow.Header -> ListHeader(row.entityId, row.name, row.iconType, row.iconValue, row.supportedFeatures, row.isFirstHeader, settings, anyListHasIcon, appWidgetId, showMic)
                            is WidgetRow.Item -> TodoItemRow(row.item, row.entityId, row.listName, row.supportedFeatures, settings, pendingToggleIds.contains(pendingToggleKey(row.entityId, row.item.uid)), appWidgetId, rowContext, openInCompanion)
                            is WidgetRow.SectionHeader -> SectionHeaderRow(row.label, settings)
                            is WidgetRow.EmptyHint -> EmptyHintRow(settings, if (rowContext.agenda) R.string.widget_agenda_empty else R.string.widget_all_done)
                            is WidgetRow.AddRow -> AddRow(lists.first(), settings, appWidgetId, showMic)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ListHeader(entityId: String, name: String, iconType: String?, iconValue: String?, supportedFeatures: Int?, isFirstHeader: Boolean, settings: WidgetSettings, anyListHasIcon: Boolean, appWidgetId: String, showMic: Boolean) {
        val topPad = when {
            settings.compactMode && isFirstHeader -> 10.dp
            settings.compactMode -> 6.dp
            isFirstHeader -> 16.dp
            else -> 10.dp
        }
        val bottomPad = if (settings.compactMode) 6.dp else 8.dp
        val iconSize = (settings.fontSize.titleSp * 1.4f).dp
        val context = LocalContext.current
        val fallbackIcon = if (settings.showListIcons && (iconType == null || iconValue == null)) {
            ListIconManager.resolveIcon(context, TokenManager.scopedKey(settings.accountId, entityId))
        } else {
            null
        }
        val effectiveIconType = fallbackIcon?.type?.name?.lowercase() ?: iconType
        val effectiveIconValue = fallbackIcon?.value ?: iconValue

        val hzPad = if (settings.compactMode) 6.dp else 12.dp

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(start = hzPad, end = hzPad - 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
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
                    .padding(top = topPad, bottom = bottomPad),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Icon: emoji as text, image as bitmap, mdi as emoji fallback, or placeholder for alignment
                if (settings.showListIcons) {
                    if (effectiveIconType == "emoji" && effectiveIconValue != null) {
                        Text(
                            text = effectiveIconValue,
                            style = TextStyle(fontSize = settings.fontSize.titleSp.sp),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.width(6.dp))
                    } else if (effectiveIconType == "mdi" && effectiveIconValue != null) {
                        Text(
                            text = ListIconManager.mapMdiToEmoji(effectiveIconValue) ?: "📋",
                            style = TextStyle(fontSize = settings.fontSize.titleSp.sp),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.width(6.dp))
                    } else if (effectiveIconType == "image" && effectiveIconValue != null) {
                        val bitmap = BitmapFactory.decodeFile(effectiveIconValue)
                        if (bitmap != null) {
                            Image(
                                provider = ImageProvider(bitmap),
                                contentDescription = null,
                                modifier = GlanceModifier
                                    .size(iconSize)
                                    .cornerRadius(iconSize / 2)
                            )
                            Spacer(GlanceModifier.width(6.dp))
                        } else {
                            val defaultIcon = ListIconManager.resolveIcon(context, TokenManager.scopedKey(settings.accountId, entityId))
                            if (defaultIcon?.type == ListIconManager.IconType.EMOJI) {
                                Text(
                                    text = defaultIcon.value,
                                    style = TextStyle(fontSize = settings.fontSize.titleSp.sp),
                                    maxLines = 1
                                )
                                Spacer(GlanceModifier.width(6.dp))
                            } else if (anyListHasIcon) {
                                Spacer(GlanceModifier.width(iconSize + 6.dp))
                            }
                        }
                    } else if (anyListHasIcon) {
                        // Placeholder spacer to align with lists that have icons
                        Spacer(GlanceModifier.width(iconSize + 6.dp))
                    }
                }
                Text(
                    text = name,
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = settings.fontSize.titleSp.sp,
                        color = GlanceTheme.colors.onSurface
                    ),
                    maxLines = 1
                )
            }
            QuickAddButtons(entityId, name, supportedFeatures, appWidgetId, showMic)
        }
    }

    @Composable
    private fun QuickAddButtons(list: WidgetListData, appWidgetId: String, showMic: Boolean) {
        QuickAddButtons(list.entityId, list.name, list.supportedFeatures, appWidgetId, showMic)
    }

    @Composable
    private fun QuickAddButtons(entityId: String, name: String, supportedFeatures: Int?, appWidgetId: String, showMic: Boolean) {
        if (showMic) {
            WidgetIconButton(
                R.drawable.ic_widget_mic,
                R.string.cd_voice_input,
                quickAddAction(entityId, name, supportedFeatures, appWidgetId, startVoice = true)
            )
        }
        WidgetIconButton(
            R.drawable.ic_widget_add,
            R.string.cd_add_item,
            quickAddAction(entityId, name, supportedFeatures, appWidgetId, startVoice = false)
        )
    }

    @Composable
    private fun WidgetIconButton(@DrawableRes icon: Int, @StringRes description: Int, action: Action) {
        Box(
            modifier = GlanceModifier.size(36.dp).cornerRadius(18.dp).clickable(action),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = LocalContext.current.getString(description),
                modifier = GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary)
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
    private fun AddRow(list: WidgetListData, settings: WidgetSettings, appWidgetId: String, showMic: Boolean) {
        val hzPad = if (settings.compactMode) 6.dp else 12.dp
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(start = if (hzPad > 8.dp) (hzPad - 8.dp) else 2.dp, end = hzPad - 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(quickAddAction(list.entityId, list.name, list.supportedFeatures, appWidgetId, startVoice = false)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = GlanceModifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_add),
                        contentDescription = null,
                        modifier = GlanceModifier.size(20.dp),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary)
                    )
                }
                Text(
                    text = LocalContext.current.getString(R.string.cd_add_item),
                    style = TextStyle(
                        fontSize = settings.fontSize.itemSp.sp,
                        color = GlanceTheme.colors.primary
                    ),
                    maxLines = 1
                )
            }
            if (showMic) {
                WidgetIconButton(
                    R.drawable.ic_widget_mic,
                    R.string.cd_voice_input,
                    quickAddAction(list.entityId, list.name, list.supportedFeatures, appWidgetId, startVoice = true)
                )
            }
        }
    }

    @Composable
    private fun TodoItemRow(item: TodoItem, entityId: String, listName: String, supportedFeatures: Int?, settings: WidgetSettings, isPending: Boolean, appWidgetId: String, rowContext: RowContext, openInCompanion: Boolean) {
        val task = ParsedTask.from(entityId, listName, item, rowContext.zone)
        val itemColor = HexColor.parse(task.color)
        val vertPad = settings.itemHeight.rowVerticalPaddingDp.dp
        val hzPad = if (settings.compactMode) 6.dp else 12.dp
        val overdueModifier = if (item.isOverdue) {
            GlanceModifier.background(color = Color(0x18D32F2F))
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
        } else actionRunCallback<ViewItemAction>(
            actionParametersOf(
                ViewItemAction.PARAM_ENTITY_ID to entityId,
                ViewItemAction.PARAM_LIST_NAME to listName,
                ViewItemAction.PARAM_SUPPORTED_FEATURES to (supportedFeatures ?: 0).toString(),
                ViewItemAction.PARAM_ITEM_UID to item.uid,
                ViewItemAction.PARAM_ITEM_JSON to Gson().toJson(item),
                ViewItemAction.PARAM_WIDGET_ID to appWidgetId
            )
        )

        val startPad = if (hzPad > 8.dp) (hzPad - 8.dp) else 2.dp
        val rowModifier = GlanceModifier
            .fillMaxWidth()
            .then(overdueModifier)
            .padding(start = startPad, top = vertPad, end = hzPad, bottom = vertPad)
            .let { if (!settings.checkboxOnly && !isPending) it.clickable(toggleAction) else it }

        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(40.dp)
                    .let { if (settings.checkboxOnly && !isPending) it.clickable(toggleAction) else it },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(
                        when {
                            isPending -> R.drawable.ic_widget_refresh
                            item.isCompleted -> R.drawable.ic_widget_checked
                            else -> R.drawable.ic_widget_unchecked
                        }
                    ),
                    contentDescription = null,
                    modifier = GlanceModifier.size(if (isPending) 18.dp else 20.dp),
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
            Column(modifier = GlanceModifier.defaultWeight()
                .let { if (settings.checkboxOnly && !isPending) it.clickable(viewAction) else it }
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.summary,
                        style = TextStyle(
                            fontSize = settings.fontSize.itemSp.sp,
                            color = if (item.isCompleted) GlanceTheme.colors.outline
                            else GlanceTheme.colors.onSurface,
                            textDecoration = if (item.isCompleted) TextDecoration.LineThrough
                            else TextDecoration.None
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    if (item.due != null && !item.isCompleted) {
                        val dueText = buildWidgetDueText(LocalContext.current, item)
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = dueText,
                            style = TextStyle(
                                fontSize = (settings.fontSize.itemSp - 2).sp,
                                color = if (item.isOverdue) GlanceTheme.colors.error
                                else GlanceTheme.colors.onSurfaceVariant
                            ),
                            maxLines = 1
                        )
                    }
                }
                if (!item.isCompleted) ChipLine(task, rowContext, settings)
                if (!task.subtitle.isNullOrBlank() && !item.isCompleted) {
                    Text(
                        text = task.subtitle!!,
                        style = TextStyle(
                            fontSize = (settings.fontSize.itemSp - 2).sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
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

    @Composable
    private fun SectionHeaderRow(label: String, settings: WidgetSettings) {
        val hzPad = if (settings.compactMode) 6.dp else 12.dp
        Text(
            text = label,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = settings.fontSize.headerSp.sp,
                color = GlanceTheme.colors.primary
            ),
            maxLines = 1,
            modifier = GlanceModifier.fillMaxWidth().padding(start = hzPad, end = hzPad, top = 8.dp, bottom = 2.dp)
        )
    }

    /** One line of small chips under the title; draws nothing when there is nothing to show. */
    @Composable
    private fun ChipLine(task: ParsedTask, ctx: RowContext, settings: WidgetSettings) {
        val initials = task.assigned?.takeIf { it != ctx.me }?.let { Persons.initials(it, ctx.persons) }
        val categoryColor = if (ctx.agenda) {
            Color(HexColor.parse(CategoryColors.forList(ctx.colors, task.entityId)) ?: NEUTRAL_CATEGORY)
        } else null
        val typeIcon = when (task.type) {
            TaskType.REMINDER -> R.drawable.ic_chip_bell
            TaskType.ALARM -> R.drawable.ic_chip_alarm
            TaskType.TASK -> null
        }
        val showHigh = task.priority == TaskPriority.HIGH
        val showLow = task.priority == TaskPriority.LOW
        if (categoryColor == null && typeIcon == null && !task.repeat && !showHigh && !showLow && initials == null) return
        val chipSp = (settings.fontSize.itemSp - 5).coerceAtLeast(9f).sp
        val iconSize = 12.dp
        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            if (categoryColor != null) {
                Box(modifier = GlanceModifier.size(8.dp).cornerRadius(4.dp).background(categoryColor)) {}
                Spacer(GlanceModifier.width(5.dp))
            }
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
            if (showHigh) {
                Box(
                    modifier = GlanceModifier.background(Color(0xFFD32F2F)).cornerRadius(8.dp)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = LocalContext.current.getString(R.string.priority_high),
                        style = TextStyle(fontSize = chipSp, fontWeight = FontWeight.Bold, color = ColorProvider(Color.White)),
                        maxLines = 1
                    )
                }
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

    @Composable
    private fun EmptyHintRow(settings: WidgetSettings, @StringRes textRes: Int = R.string.widget_all_done) {
        Text(
            text = LocalContext.current.getString(textRes),
            style = TextStyle(
                fontSize = (settings.fontSize.itemSp - 2).sp,
                color = GlanceTheme.colors.outline
            ),
            modifier = GlanceModifier.padding(start = 36.dp, top = 0.dp, bottom = 0.dp)
        )
    }
}

/** What a row needs beyond the item itself: who I am, persons, category colors, and whether it is the agenda. */
data class RowContext(
    val me: String?,
    val persons: List<Person>,
    val colors: Map<String, String>,
    val zone: java.time.ZoneId,
    val agenda: Boolean
)

private const val NEUTRAL_CATEGORY = 0xFF8A8F98.toInt()

sealed class WidgetRow {
    abstract val stableId: Long

    data class Header(val entityId: String, val name: String, val iconType: String?, val iconValue: String?, val supportedFeatures: Int?, val isFirstHeader: Boolean) : WidgetRow() {
        override val stableId: Long get() = entityId.hashCode().toLong()
    }

    data class Item(val entityId: String, val item: TodoItem, val listName: String = "", val supportedFeatures: Int? = null) : WidgetRow() {
        override val stableId: Long get() = item.uid.hashCode().toLong()
    }

    data class SectionHeader(val group: AgendaGroup, val label: String) : WidgetRow() {
        override val stableId: Long get() = ("section_" + group.name).hashCode().toLong()
    }

    data class EmptyHint(val entityId: String) : WidgetRow() {
        override val stableId: Long get() = (entityId + "_empty").hashCode().toLong()
    }

    data class AddRow(val entityId: String) : WidgetRow() {
        override val stableId: Long get() = (entityId + "_add").hashCode().toLong()
    }
}

object TodoWidgetKeys {
    val ALL_LISTS_KEY = stringPreferencesKey("widget_all_lists")
    val PENDING_TOGGLE_IDS_KEY = stringPreferencesKey("widget_pending_toggle_ids")
    val SETTINGS_JSON_KEY = stringPreferencesKey("widget_settings_json")
    val APP_WIDGET_ID_KEY = stringPreferencesKey("widget_app_widget_id")
    val SERVER_REMOVED_KEY = booleanPreferencesKey("widget_server_removed")
}

fun pendingToggleKey(entityId: String, itemUid: String): String = "$entityId|$itemUid"
