package com.baer.hado.almondia

/** The two Home Assistant calls completion can use. Each returns the HTTP status, or null on a network failure. */
interface CompletionApi {
    suspend fun taskAction(entityId: String, uid: String, action: String): Int?
    suspend fun todoUpdateStatus(entityId: String, uid: String, status: String): Int?
}

object TaskCompletion {

    /**
     * Completes an item through `almondia_policy.task_action` (rolls repeating items forward and logs the
     * action). Falls back to `todo.update_item status=completed` only when HA says the service does not
     * exist (400 or 404), so plain Home Assistant installs keep working.
     */
    suspend fun complete(api: CompletionApi, entityId: String, uid: String): Boolean {
        val code = api.taskAction(entityId, uid, "done") ?: return false
        if (code in 200..299) return true
        if (code == 400 || code == 404) {
            val fallback = api.todoUpdateStatus(entityId, uid, "completed") ?: return false
            return fallback in 200..299
        }
        return false
    }

    /** Un-checking keeps the upstream path. */
    suspend fun reopen(api: CompletionApi, entityId: String, uid: String): Boolean {
        val code = api.todoUpdateStatus(entityId, uid, "needs_action") ?: return false
        return code in 200..299
    }

    suspend fun setCompleted(api: CompletionApi, entityId: String, uid: String, completed: Boolean): Boolean =
        if (completed) complete(api, entityId, uid) else reopen(api, entityId, uid)
}
