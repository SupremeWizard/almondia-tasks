package com.baer.hado.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.baer.hado.R
import com.baer.hado.almondia.ItemForm
import com.baer.hado.almondia.TaskCompletion
import com.baer.hado.data.local.AddItemPosition
import com.baer.hado.data.local.AppPreferencesManager
import com.baer.hado.data.local.LocalTodoStore
import com.baer.hado.data.local.TokenManager
import com.baer.hado.data.model.TodoItem
import com.baer.hado.data.model.TodoItemStatus
import com.baer.hado.data.model.TodoListFeature
import com.baer.hado.ui.theme.HadoTheme
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Translucent activity that floats the structured item editor over the home screen, for a widget
 * item tap (mode "edit") or the widget's add button (mode "add").
 *
 * Extras: "mode" ("edit" | "add"), "entity_id" (may be null in add mode: first candidate list),
 * "list_name", "supported_features", "item_json" (Gson [TodoItem], edit only), "app_widget_id",
 * "candidate_lists" (Gson JSON array of {"entity_id", "name", "supported_features"}).
 */
class ItemEditorActivity : ComponentActivity() {

    // Outlives the activity so the HA/local write completes after finish(); the mutex keeps order.
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveMutex = Mutex()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light bar icons over the dim in both themes, and no nav scrim on top of the dim.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)

        val itemJson = intent.getStringExtra(EXTRA_ITEM_JSON)
        val mode = intent.getStringExtra(EXTRA_MODE) ?: if (itemJson != null) MODE_EDIT else MODE_ADD
        val requestedEntityId = intent.getStringExtra(EXTRA_ENTITY_ID)?.takeIf { it.isNotBlank() }
        val listName = intent.getStringExtra(EXTRA_LIST_NAME)?.takeIf { it.isNotBlank() }
        val supportedFeatures = intent.getIntExtra(EXTRA_SUPPORTED_FEATURES, 0)
        val targetAppWidgetId = intent.getIntExtra(EXTRA_APP_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            .takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }

        val tokenManager = TokenManager(this)
        val isLocalMode = tokenManager.isDemoMode
        val accountId = targetAppWidgetId?.let { WidgetSettingsManager.accountIdFor(this, it, tokenManager) }

        val original = if (mode == MODE_EDIT) {
            itemJson?.let {
                try {
                    Gson().fromJson(it, TodoItem::class.java)
                } catch (_: Exception) {
                    null
                }
            }
        } else null

        val candidates = parseCandidateLists(intent.getStringExtra(EXTRA_CANDIDATE_LISTS))
        val lists = buildList {
            if (requestedEntityId != null) {
                val known = candidates.firstOrNull { it.entityId == requestedEntityId }
                add(
                    known?.copy(
                        name = listName ?: known.name,
                        supportedFeatures = if (supportedFeatures != 0) supportedFeatures else known.supportedFeatures
                    ) ?: EditorList(
                        requestedEntityId,
                        listName ?: EditorList.displayName(requestedEntityId),
                        supportedFeatures
                    )
                )
            }
            candidates.forEach { c -> if (none { it.entityId == c.entityId }) add(c) }
        }
        val entityId = requestedEntityId ?: lists.firstOrNull()?.entityId

        // A widget whose server was removed must not fall back to another server.
        if (entityId == null || (mode == MODE_EDIT && original == null) ||
            (targetAppWidgetId != null && !isLocalMode && accountId == null)
        ) {
            finish()
            return
        }

        val settings = targetAppWidgetId?.let { WidgetSettingsManager.load(this, it) } ?: WidgetSettings()
        val me = AlmondiaStore.mePersonId(this, accountId, settings)
        val persons = AlmondiaStore.persons(this, accountId)
        val newItemDefaults = ItemForm.newItem(settings.quickAddPriority, settings.quickAddType, me)

        val editFeatures = lists.firstOrNull { it.entityId == entityId }?.supportedFeatures ?: supportedFeatures
        val canDelete = original != null && !original.uid.startsWith("temp_") &&
            TodoListFeature.hasFeature(editFeatures, TodoListFeature.DELETE_TODO_ITEM)
        val canComplete = original != null && !original.uid.startsWith("temp_") &&
            TodoListFeature.hasFeature(editFeatures, TodoListFeature.UPDATE_TODO_ITEM)

        setContent {
            HadoTheme {
                ItemEditorSheet(
                    item = original,
                    // The list is read-only in edit mode: only the item's own list is offered.
                    lists = if (original != null) lists.filter { it.entityId == entityId } else lists,
                    initialEntityId = entityId,
                    persons = persons,
                    newItemDefaults = newItemDefaults,
                    createdBy = me,
                    onDismiss = { finish() },
                    onSave = { result ->
                        if (original != null) {
                            persistEdit(entityId, original, result.item, isLocalMode, accountId, targetAppWidgetId)
                        } else {
                            persistAdd(result.entityId, result.item, isLocalMode, accountId, targetAppWidgetId)
                        }
                        finish()
                    },
                    onDelete = if (canDelete && original != null) {
                        {
                            persistDelete(entityId, original, isLocalMode, accountId, targetAppWidgetId)
                            finish()
                        }
                    } else null,
                    onToggleComplete = if (canComplete && original != null) {
                        {
                            persistCompletion(entityId, original, !original.isCompleted, isLocalMode, accountId, targetAppWidgetId)
                            finish()
                        }
                    } else null
                )
            }
        }
    }

    private fun refreshWidgets(appWidgetId: Int?) {
        if (appWidgetId != null) {
            TodoWidgetWorker.enqueueOneTime(applicationContext, appWidgetId)
        } else {
            TodoWidgetWorker.enqueueOneTime(applicationContext)
        }
    }

    private suspend fun toast(messageResId: Int) {
        val appContext = applicationContext
        withContext(Dispatchers.Main) {
            Toast.makeText(appContext, messageResId, Toast.LENGTH_SHORT).show()
        }
    }

    /** Same calls as the former item detail popup: todo.update_item with only the changed fields. */
    private fun persistEdit(
        entityId: String,
        original: TodoItem,
        updated: TodoItem,
        isLocalMode: Boolean,
        accountId: String?,
        appWidgetId: Int?
    ) {
        if (updated.summary == original.summary && updated.description == original.description && updated.due == original.due) {
            return
        }
        val appContext = applicationContext
        saveScope.launch {
            saveMutex.withLock {
                // Optimistic: reflect the edit in any widget showing this list right away.
                WidgetStateMutator.updateItem(appContext, accountId, entityId, updated, appWidgetId)

                if (isLocalMode) {
                    LocalTodoStore(appContext).updateItemDetails(
                        entityId,
                        original.uid,
                        rename = updated.summary,
                        description = if (updated.description != original.description) updated.description ?: "" else null,
                        due = if (updated.due != original.due) updated.due ?: "" else null
                    )
                } else {
                    val body = mutableMapOf("entity_id" to entityId, "item" to original.uid)
                    if (updated.summary != original.summary) {
                        body["rename"] = updated.summary
                    }
                    if (updated.description != original.description) {
                        body["description"] = updated.description ?: ""
                    }
                    val newDue = updated.due
                    if (newDue != original.due) {
                        if (newDue == null) {
                            body["due_date"] = ""
                        } else if (ItemForm.dueHasTime(newDue)) {
                            body["due_datetime"] = newDue.replace("T", " ")
                        } else {
                            body["due_date"] = newDue
                        }
                    }
                    if (body.size > 2) {
                        val ok = try {
                            WidgetHttpClient(appContext, accountId)
                                .post("api/services/todo/update_item", Gson().toJson(body))
                                ?.use { resp ->
                                    if (!resp.isSuccessful) Log.e("HAdo", "Editor update failed: ${resp.code}")
                                    resp.isSuccessful
                                } == true
                        } catch (e: Exception) {
                            Log.e("HAdo", "Editor update failed", e)
                            false
                        }
                        if (!ok) toast(R.string.error_toggle_failed)
                    }
                }
                refreshWidgets(appWidgetId)
            }
        }
    }

    /** Same calls as quick add: todo.add_item, then resolve the new uid and move it to the top if needed. */
    private fun persistAdd(
        entityId: String,
        newItem: TodoItem,
        isLocalMode: Boolean,
        accountId: String?,
        appWidgetId: Int?
    ) {
        val appContext = applicationContext
        val position = AppPreferencesManager.loadAddItemPosition(appContext)
        saveScope.launch {
            saveMutex.withLock {
                if (isLocalMode) {
                    val item = LocalTodoStore(appContext).addItem(
                        entityId, newItem.summary, newItem.description, due = newItem.due, position = position
                    )
                    WidgetStateMutator.addItem(appContext, accountId, entityId, item, position, appWidgetId)
                } else {
                    addToHomeAssistant(entityId, newItem, accountId, appWidgetId, position)
                }
                refreshWidgets(appWidgetId)
            }
        }
    }

    private suspend fun addToHomeAssistant(
        entityId: String,
        newItem: TodoItem,
        accountId: String?,
        appWidgetId: Int?,
        position: AddItemPosition
    ) {
        val appContext = applicationContext
        val gson = Gson()
        val httpClient = WidgetHttpClient(appContext, accountId)

        // Optimistic: show the item on the widget right away, revert on failure.
        val tempItem = newItem.copy(uid = "temp_${System.nanoTime()}", status = TodoItemStatus.NEEDS_ACTION)
        WidgetStateMutator.addItem(appContext, accountId, entityId, tempItem, position, appWidgetId)

        val added = try {
            val knownUids = fetchListItems(httpClient, gson, entityId)?.map { it.uid }?.toSet() ?: emptySet()
            val due = newItem.due
            val body = buildMap {
                put("entity_id", entityId)
                put("item", newItem.summary)
                newItem.description?.let { put("description", it) }
                if (due != null) {
                    if (ItemForm.dueHasTime(due)) put("due_datetime", due.replace("T", " ")) else put("due_date", due)
                }
            }
            val ok = httpClient.post("api/services/todo/add_item", gson.toJson(body))?.use { resp ->
                if (!resp.isSuccessful) Log.e("HAdo", "Editor add failed: ${resp.code}")
                resp.isSuccessful
            } == true
            if (ok) {
                resolveAddedItem(httpClient, gson, entityId, knownUids, newItem.summary) ?: AddedItem(tempItem, true)
            } else null
        } catch (e: Exception) {
            Log.e("HAdo", "Editor add failed", e)
            null
        }

        if (added == null) {
            WidgetStateMutator.removeItem(appContext, accountId, entityId, tempItem.uid, appWidgetId)
            toast(R.string.error_add_failed)
            return
        }

        if (added.item.uid != tempItem.uid) {
            if (position == AddItemPosition.TOP && !added.alreadyFirstActive) {
                httpClient.moveTodoItem(entityId, added.item.uid, null)
            }
            WidgetStateMutator.replaceItem(appContext, accountId, entityId, tempItem.uid, added.item, appWidgetId)
        }
    }

    private fun persistDelete(
        entityId: String,
        item: TodoItem,
        isLocalMode: Boolean,
        accountId: String?,
        appWidgetId: Int?
    ) {
        val appContext = applicationContext
        saveScope.launch {
            saveMutex.withLock {
                WidgetStateMutator.removeItem(appContext, accountId, entityId, item.uid, appWidgetId)
                if (isLocalMode) {
                    LocalTodoStore(appContext).removeItem(entityId, item.uid)
                } else {
                    val ok = try {
                        val body = Gson().toJson(mapOf("entity_id" to entityId, "item" to item.uid))
                        WidgetHttpClient(appContext, accountId).post("api/services/todo/remove_item", body)
                            ?.use { resp ->
                                if (!resp.isSuccessful) Log.e("HAdo", "Editor delete failed: ${resp.code}")
                                resp.isSuccessful
                            } == true
                    } catch (e: Exception) {
                        Log.e("HAdo", "Editor delete failed", e)
                        false
                    }
                    // The refresh below brings the item back on the widget.
                    if (!ok) toast(R.string.error_delete_failed)
                }
                refreshWidgets(appWidgetId)
            }
        }
    }

    /** Completes through almondia_policy.task_action (rolls repeats forward), like the widget checkbox. */
    private fun persistCompletion(
        entityId: String,
        item: TodoItem,
        completed: Boolean,
        isLocalMode: Boolean,
        accountId: String?,
        appWidgetId: Int?
    ) {
        val appContext = applicationContext
        saveScope.launch {
            saveMutex.withLock {
                val status = if (completed) TodoItemStatus.COMPLETED else TodoItemStatus.NEEDS_ACTION
                WidgetStateMutator.updateItem(appContext, accountId, entityId, item.copy(status = status), appWidgetId)
                if (isLocalMode) {
                    LocalTodoStore(appContext).updateItemStatus(entityId, item.uid, completed)
                } else {
                    val ok = try {
                        TaskCompletion.setCompleted(
                            WidgetCompletionApi(WidgetHttpClient(appContext, accountId)), entityId, item.uid, completed
                        )
                    } catch (e: Exception) {
                        Log.e("HAdo", "Editor completion failed", e)
                        false
                    }
                    if (!ok) {
                        WidgetStateMutator.updateItem(appContext, accountId, entityId, item, appWidgetId)
                        toast(R.string.error_toggle_failed)
                    }
                }
                refreshWidgets(appWidgetId)
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_ENTITY_ID = "entity_id"
        const val EXTRA_LIST_NAME = "list_name"
        const val EXTRA_SUPPORTED_FEATURES = "supported_features"
        const val EXTRA_ITEM_JSON = "item_json"
        const val EXTRA_APP_WIDGET_ID = "app_widget_id"
        const val EXTRA_CANDIDATE_LISTS = "candidate_lists"
        const val MODE_EDIT = "edit"
        const val MODE_ADD = "add"

        /** Lenient parse of the candidate_lists extra; malformed entries are skipped. */
        internal fun parseCandidateLists(json: String?): List<EditorList> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                JsonParser.parseString(json).asJsonArray.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val id = o.get("entity_id")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name = o.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                        ?: EditorList.displayName(id)
                    val features = o.get("supported_features")?.takeIf { it.isJsonPrimitive }
                        ?.let { runCatching { it.asInt }.getOrNull() } ?: 0
                    EditorList(id, name, features)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}
