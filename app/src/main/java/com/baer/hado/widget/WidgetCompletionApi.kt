package com.baer.hado.widget

import com.baer.hado.almondia.CompletionApi
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [CompletionApi] over the widget's OkHttp client. */
class WidgetCompletionApi(private val client: WidgetHttpClient) : CompletionApi {
    private val gson = Gson()

    override suspend fun taskAction(entityId: String, uid: String, action: String): Int? =
        withContext(Dispatchers.IO) {
            val body = gson.toJson(mapOf("entity_id" to entityId, "uid" to uid, "action" to action))
            client.post("api/services/almondia_policy/task_action", body)?.use { it.code }
        }

    override suspend fun todoUpdateStatus(entityId: String, uid: String, status: String): Int? =
        withContext(Dispatchers.IO) {
            val body = gson.toJson(mapOf("entity_id" to entityId, "item" to uid, "status" to status))
            client.post("api/services/todo/update_item", body)?.use { it.code }
        }
}
