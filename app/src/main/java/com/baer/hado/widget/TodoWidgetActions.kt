package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.baer.hado.almondia.QuickFilter
import com.baer.hado.almondia.TaskCompletion
import com.baer.hado.almondia.WidgetFilter
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItemStatus
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OpenSettingsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appWidgetId = parameters[PARAM_WIDGET_ID]?.toIntOrNull()
            ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val intent = Intent(context, WidgetSettingsActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        val PARAM_WIDGET_ID = ActionParameters.Key<String>("settings_widget_id")
    }
}

class OpenAppAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

class AddItemAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        Log.d("HAdo", "AddItemAction triggered, params: $parameters")
        val entityId = parameters[PARAM_ENTITY_ID]
        val listName = parameters[PARAM_LIST_NAME] ?: ""
        val supportedFeatures = parameters[PARAM_SUPPORTED_FEATURES]?.toIntOrNull() ?: 0
        val autoFocus = parameters[PARAM_AUTO_FOCUS]?.toBooleanStrictOrNull() ?: false
        val appWidgetId = parameters[PARAM_WIDGET_ID]?.toIntOrNull()
            ?.takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }
        Log.d("HAdo", "AddItemAction entityId=$entityId listName=$listName features=$supportedFeatures autoFocus=$autoFocus")

        if (entityId == null) {
            Log.e("HAdo", "AddItemAction: entityId is null, aborting")
            return
        }

        val intent = Intent(context, AddItemActivity::class.java).apply {
            putExtra("entity_id", entityId)
            putExtra("list_name", listName)
            putExtra("supported_features", supportedFeatures)
            putExtra("auto_focus_input", autoFocus)
            putExtra("app_widget_id", appWidgetId ?: AppWidgetManager.INVALID_APPWIDGET_ID)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        // Brief delay so the list selector press state is visible before activity covers widget
        kotlinx.coroutines.delay(80)
        context.startActivity(intent)
    }

    companion object {
        val PARAM_ENTITY_ID = ActionParameters.Key<String>("add_entity_id")
        val PARAM_LIST_NAME = ActionParameters.Key<String>("add_list_name")
        val PARAM_SUPPORTED_FEATURES = ActionParameters.Key<String>("add_supported_features")
        val PARAM_AUTO_FOCUS = ActionParameters.Key<String>("add_auto_focus")
        val PARAM_WIDGET_ID = ActionParameters.Key<String>("add_widget_id")
    }
}

class QuickAddAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val entityId = parameters[PARAM_ENTITY_ID] ?: return
        val intent = Intent(context, QuickAddActivity::class.java).apply {
            putExtra("entity_id", entityId)
            putExtra("list_name", parameters[PARAM_LIST_NAME] ?: "")
            putExtra("supported_features", parameters[PARAM_SUPPORTED_FEATURES]?.toIntOrNull() ?: 0)
            putExtra("start_voice", parameters[PARAM_START_VOICE]?.toBooleanStrictOrNull() ?: false)
            putExtra(
                "app_widget_id",
                parameters[PARAM_WIDGET_ID]?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        val PARAM_ENTITY_ID = ActionParameters.Key<String>("quick_add_entity_id")
        val PARAM_LIST_NAME = ActionParameters.Key<String>("quick_add_list_name")
        val PARAM_SUPPORTED_FEATURES = ActionParameters.Key<String>("quick_add_supported_features")
        val PARAM_START_VOICE = ActionParameters.Key<String>("quick_add_start_voice")
        val PARAM_WIDGET_ID = ActionParameters.Key<String>("quick_add_widget_id")
    }
}

class ToggleItemAction : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val entityId = parameters[PARAM_ENTITY_ID] ?: return
        val itemUid = parameters[PARAM_ITEM_UID] ?: return
        val wasCompleted = parameters[PARAM_COMPLETED]?.toBooleanStrictOrNull() ?: return
        val actionStartedAt = System.currentTimeMillis()

        val newStatus = if (wasCompleted) "needs_action" else "completed"
        val tokenManager = TokenManager(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val accountId = WidgetSettingsManager.accountIdFor(context, appWidgetId, tokenManager)
        val newItemStatus = if (wasCompleted) TodoItemStatus.NEEDS_ACTION else TodoItemStatus.COMPLETED
        val previousItemStatus = if (wasCompleted) TodoItemStatus.COMPLETED else TodoItemStatus.NEEDS_ACTION

        // Apply state immediately and lock the item while HA sync is in flight.
        updateItemUiInWidgets(context, tokenManager, accountId, entityId, itemUid, status = newItemStatus, pending = true)

        withContext(Dispatchers.IO) {
            try {
                if (tokenManager.isDemoMode) {
                    LocalTodoStore(context).updateItemStatus(entityId, itemUid, newStatus == "completed")
                } else {
                    checkNotNull(accountId) { "Widget server was removed" }
                    val httpClient = WidgetHttpClient(context, accountId)
                    val wasSuccessful = TaskCompletion.setCompleted(
                        WidgetCompletionApi(httpClient), entityId, itemUid, completed = !wasCompleted
                    )
                    if (!wasSuccessful) {
                        throw IllegalStateException("Widget toggle sync failed")
                    }
                }

                waitForMinimumToggleLock(actionStartedAt)
                updateItemUiInWidgets(context, tokenManager, accountId, entityId, itemUid, pending = false)
                TodoWidgetWorker.enqueueOneTime(context)
            } catch (e: Exception) {
                Log.w("HAdo", "Widget toggle sync failed, reverting optimistic state", e)
                waitForMinimumToggleLock(actionStartedAt)
                updateItemUiInWidgets(context, tokenManager, accountId, entityId, itemUid, status = previousItemStatus, pending = false)
            }
        }
    }

    private suspend fun waitForMinimumToggleLock(startedAt: Long) {
        val elapsed = System.currentTimeMillis() - startedAt
        val remaining = MIN_TOGGLE_LOCK_MS - elapsed
        if (remaining > 0) {
            delay(remaining)
        }
    }

    private suspend fun updateItemUiInWidgets(
        context: Context,
        tokenManager: TokenManager,
        accountId: String?,
        entityId: String,
        itemUid: String,
        status: TodoItemStatus? = null,
        pending: Boolean? = null
    ) {
        val gson = Gson()
        val listType = object : TypeToken<List<WidgetListData>>() {}.type
        val pendingType = object : TypeToken<List<String>>() {}.type
        val widgetManager = GlanceAppWidgetManager(context)
        val pendingKey = pendingToggleKey(entityId, itemUid)

        widgetManager.getGlanceIds(TodoWidget::class.java).forEach { widgetId ->
            // Same entity id on another server is a different list.
            val widgetAccountId = WidgetSettingsManager.accountIdFor(
                context, widgetManager.getAppWidgetId(widgetId), tokenManager
            )
            if (widgetAccountId != accountId) return@forEach
            updateAppWidgetState(context, widgetId) { prefs ->
                val listsJson = prefs[TodoWidgetKeys.ALL_LISTS_KEY] ?: "[]"
                if (status != null) {
                    val lists: List<WidgetListData> = gson.fromJson(listsJson, listType)
                    val updated = lists.map { list ->
                        if (list.entityId == entityId) {
                            list.copy(items = list.items.map { item -> item.withStatus(itemUid, status) })
                        } else list
                    }
                    prefs[TodoWidgetKeys.ALL_LISTS_KEY] = gson.toJson(updated)
                }

                if (pending != null) {
                    val pendingJson = prefs[TodoWidgetKeys.PENDING_TOGGLE_IDS_KEY] ?: "[]"
                    val pendingIds = gson.fromJson<List<String>>(pendingJson, pendingType).toMutableSet()
                    if (pending) pendingIds += pendingKey else pendingIds -= pendingKey
                    prefs[TodoWidgetKeys.PENDING_TOGGLE_IDS_KEY] = gson.toJson(pendingIds.toList())
                }
            }

            TodoWidget().publish(context, widgetId)
        }
    }

    companion object {
        private const val MIN_TOGGLE_LOCK_MS = 750L
        val PARAM_ENTITY_ID = ActionParameters.Key<String>("entity_id")
        val PARAM_ITEM_UID = ActionParameters.Key<String>("item_uid")
        val PARAM_COMPLETED = ActionParameters.Key<String>("completed")
    }
}

private fun TodoItem.withStatus(itemUid: String, status: TodoItemStatus): TodoItem {
    return if (uid == itemUid) copy(status = status) else this
}

/** A counter in the header was tapped: show only its items, or everything again when it was already on. */
class QuickFilterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val tapped = QuickFilter.parse(parameters[PARAM_FILTER]) ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            TodoWidgetKeys.putFilter(prefs, TodoWidgetKeys.filter(prefs).tapped(tapped))
        }
        TodoWidget().publish(context, glanceId)
    }

    companion object {
        val PARAM_FILTER = ActionParameters.Key<String>("quick_filter")
    }
}

/** The clear button beside the filters: no counter and no category picked any more. */
class ClearFiltersAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs -> TodoWidgetKeys.putFilter(prefs, WidgetFilter()) }
        TodoWidget().publish(context, glanceId)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val app = context.applicationContext
        TodoWidget.startSpinner(app)
        TodoWidgetWorker.enqueueOneTime(app)
        FeedWidgets.scope.launch {
            delay(RefreshSpinner.SHOWN_MS + 1_000)
            // The read never came back (the system held the work, or it keeps retrying): put the button back.
            TodoWidget.stopSpinner(app, onlyStale = true)
        }
    }
}

/**
 * What a row hands to [ViewItemAction]: only which item it is. Every row of the widget travels to the launcher
 * in one update with a hard size limit (about 1 MB), so the item's text and the list picker's choices are
 * looked up in the widget's state when the row is tapped instead of being copied into every row.
 */
internal fun viewItemParameters(entityId: String, itemUid: String, appWidgetId: String): ActionParameters =
    actionParametersOf(
        ViewItemAction.PARAM_ENTITY_ID to entityId,
        ViewItemAction.PARAM_ITEM_UID to itemUid,
        ViewItemAction.PARAM_WIDGET_ID to appWidgetId
    )

class ViewItemAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val entityId = parameters[PARAM_ENTITY_ID] ?: return
        val prefs = try {
            getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        } catch (e: Exception) {
            Log.w("HAdo", "ViewItemAction: widget state not readable", e)
            null
        }
        val allLists = WidgetLists.parse(prefs?.get(TodoWidgetKeys.ALL_LISTS_KEY))
        val found = parameters[PARAM_ITEM_UID]?.let { WidgetLists.find(allLists, entityId, it) }
        // Rows drawn by an older version still carry the item itself.
        val itemJson = found?.let { Gson().toJson(it.second) } ?: parameters[PARAM_ITEM_JSON]
        if (itemJson == null) {
            Log.w("HAdo", "ViewItemAction: item is no longer in the widget's state")
            return
        }
        val settings = try {
            WidgetSettingsManager.parseJson(prefs?.get(TodoWidgetKeys.SETTINGS_JSON_KEY))
        } catch (_: Exception) {
            WidgetSettings()
        }
        val shown = WidgetLists.shown(allLists, settings)
        context.startActivity(
            itemEditorIntent(
                context = context,
                mode = ItemEditorExtras.MODE_EDIT,
                entityId = entityId,
                listName = found?.first?.name ?: parameters[PARAM_LIST_NAME] ?: "",
                supportedFeatures = found?.first?.supportedFeatures
                    ?: parameters[PARAM_SUPPORTED_FEATURES]?.toIntOrNull() ?: 0,
                itemJson = itemJson,
                appWidgetId = parameters[PARAM_WIDGET_ID]?.toIntOrNull()
                    ?: prefs?.get(TodoWidgetKeys.APP_WIDGET_ID_KEY)?.toIntOrNull()
                    ?: AppWidgetManager.INVALID_APPWIDGET_ID,
                candidateListsJson = if (shown.isNotEmpty()) EditorListCandidate.toJson(shown)
                else parameters[PARAM_CANDIDATE_LISTS] ?: "[]"
            )
        )
    }

    companion object {
        val PARAM_ENTITY_ID = ActionParameters.Key<String>("view_entity_id")
        val PARAM_ITEM_UID = ActionParameters.Key<String>("view_item_uid")
        val PARAM_WIDGET_ID = ActionParameters.Key<String>("view_widget_id")
        // Only read, for rows drawn before 1.5.3; no longer written.
        val PARAM_LIST_NAME = ActionParameters.Key<String>("view_list_name")
        val PARAM_SUPPORTED_FEATURES = ActionParameters.Key<String>("view_supported_features")
        val PARAM_ITEM_JSON = ActionParameters.Key<String>("view_item_json")
        val PARAM_CANDIDATE_LISTS = ActionParameters.Key<String>("view_candidate_lists")
    }
}

/** The header's fixed +: opens the item editor in add mode. An empty entity id means no default list. */
class AddInEditorAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        // Brief delay so the button's press state is visible before the editor covers the widget.
        delay(80)
        context.startActivity(
            itemEditorIntent(
                context = context,
                mode = ItemEditorExtras.MODE_ADD,
                entityId = parameters[PARAM_ENTITY_ID]?.takeIf { it.isNotEmpty() },
                listName = parameters[PARAM_LIST_NAME] ?: "",
                supportedFeatures = parameters[PARAM_SUPPORTED_FEATURES]?.toIntOrNull() ?: 0,
                itemJson = null,
                appWidgetId = parameters[PARAM_WIDGET_ID]?.toIntOrNull() ?: AppWidgetManager.INVALID_APPWIDGET_ID,
                candidateListsJson = parameters[PARAM_CANDIDATE_LISTS] ?: "[]"
            )
        )
    }

    companion object {
        val PARAM_ENTITY_ID = ActionParameters.Key<String>("editor_add_entity_id")
        val PARAM_LIST_NAME = ActionParameters.Key<String>("editor_add_list_name")
        val PARAM_SUPPORTED_FEATURES = ActionParameters.Key<String>("editor_add_supported_features")
        val PARAM_WIDGET_ID = ActionParameters.Key<String>("editor_add_widget_id")
        val PARAM_CANDIDATE_LISTS = ActionParameters.Key<String>("editor_add_candidate_lists")
    }
}

/** Intent extras of [ItemEditorActivity] (see itemEditorIntent). */
object ItemEditorExtras {
    const val MODE = "mode"
    const val MODE_EDIT = "edit"
    const val MODE_ADD = "add"
    const val ENTITY_ID = "entity_id"
    const val LIST_NAME = "list_name"
    const val SUPPORTED_FEATURES = "supported_features"
    const val ITEM_JSON = "item_json"
    const val APP_WIDGET_ID = "app_widget_id"
    const val CANDIDATE_LISTS = "candidate_lists"
}

/** One list the editor may offer in its list picker; serialized into the candidate_lists extra. */
data class EditorListCandidate(
    @SerializedName("entity_id") val entityId: String,
    @SerializedName("name") val name: String,
    @SerializedName("supported_features") val supportedFeatures: Int
) {
    companion object {
        /** JSON array of the lists a widget shows, in its display order. */
        fun toJson(lists: List<WidgetListData>): String =
            Gson().toJson(lists.map { EditorListCandidate(it.entityId, it.name, it.supportedFeatures ?: 0) })
    }
}

/**
 * The one place that builds the intent for the structured item editor.
 * [mode] is [ItemEditorExtras.MODE_EDIT] (with [itemJson], the item's list as [entityId]) or
 * [ItemEditorExtras.MODE_ADD] ([entityId] is the default list, or null when the widget shows none).
 */
fun itemEditorIntent(
    context: Context,
    mode: String,
    entityId: String?,
    listName: String,
    supportedFeatures: Int,
    itemJson: String?,
    appWidgetId: Int,
    candidateListsJson: String
): Intent = Intent(context, ItemEditorActivity::class.java).apply {
    putExtra(ItemEditorExtras.MODE, mode)
    putExtra(ItemEditorExtras.ENTITY_ID, entityId)
    putExtra(ItemEditorExtras.LIST_NAME, listName)
    putExtra(ItemEditorExtras.SUPPORTED_FEATURES, supportedFeatures)
    if (itemJson != null) putExtra(ItemEditorExtras.ITEM_JSON, itemJson)
    putExtra(ItemEditorExtras.APP_WIDGET_ID, appWidgetId)
    putExtra(ItemEditorExtras.CANDIDATE_LISTS, candidateListsJson)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
}
