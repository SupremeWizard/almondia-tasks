package com.baer.hado.widget

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** The lists kept in a widget's state, and which of them a widget shows. Shared by the widget and its tap actions. */
internal object WidgetLists {

    /** The lists saved under [TodoWidgetKeys.ALL_LISTS_KEY]; empty when missing or unreadable. */
    fun parse(listsJson: String?): List<WidgetListData> = try {
        val type = object : TypeToken<List<WidgetListData>>() {}.type
        Gson().fromJson<List<WidgetListData>>(listsJson ?: "[]", type) ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    /**
     * The task lists a widget shows, in its own order: the selected ones (all when none is selected), sorted by
     * listOrder. Checklists and templates never show here, even when an older selection names them.
     */
    fun shown(all: List<WidgetListData>, settings: WidgetSettings): List<WidgetListData> {
        val tasks = all.filter { it.isTaskList }
        val selected = if (settings.selectedListIds.isNotEmpty()) {
            tasks.filter { it.entityId in settings.selectedListIds }
        } else {
            tasks
        }
        if (settings.listOrder.isEmpty()) return selected
        val orderMap = settings.listOrder.withIndex().associate { (i, id) -> id to i }
        return selected.sortedBy { orderMap[it.entityId] ?: Int.MAX_VALUE }
    }

    /** The item [uid] of list [entityId] with its list, or null when the state no longer holds it. */
    fun find(all: List<WidgetListData>, entityId: String, uid: String): Pair<WidgetListData, com.baer.hado.data.model.TodoItem>? {
        val list = all.firstOrNull { it.entityId == entityId } ?: return null
        val item = list.items.firstOrNull { it.uid == uid } ?: return null
        return list to item
    }
}
