package com.example.floatingclock

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

internal object ShoppingBackup {
    private const val FORMAT_VERSION = 2

    fun snapshot(state: ShoppingState, bootCount: Int, exportedAt: Instant, elapsedAtExport: Long): JSONObject {
        val activeSession = state.session?.let { session ->
            val remaining = session.remaining(bootCount, elapsedAtExport, exportedAt.toEpochMilli())
            val status = when {
                remaining == 0L -> "expired"
                session.pausedRemaining != null -> "paused"
                else -> "running"
            }
            JSONObject()
                .put("id", session.id)
                .put("itemId", session.itemId.ifBlank { null } ?: JSONObject.NULL)
                .put("name", session.name)
                .put("startedAt", session.startedAt)
                .put("status", status)
                .put("durationMillis", session.duration)
                .put("elapsedMillis", session.duration - remaining)
                .put("remainingMillis", remaining)
        }
        val items = JSONArray()
        state.items.forEach { item ->
            items.put(item.toShoppingJson().put("totalSeconds", item.records.sumOf { it.seconds }))
        }
        return JSONObject()
            .put("format", "toolbox-shopping")
            .put("version", FORMAT_VERSION)
            .put("exportedAt", exportedAt.toString())
            .put("items", items)
            .put("restockLists", JSONArray().apply {
                state.restockLists.forEach { put(it.toRestockJson()) }
            })
            .put("activeSession", activeSession ?: JSONObject.NULL)
    }
}
