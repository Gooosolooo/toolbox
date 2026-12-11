package com.example.floatingclock

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object ToolboxBackup {
    private const val FORMAT_VERSION = 1

    suspend fun export(context: Context, destination: Uri) {
        val shoppingStore = withContext(Dispatchers.IO) { ShoppingStore.get(context) }
        val hourglassStore = HourglassStore.get(context)
        val exportedAt = Instant.now()
        val elapsedAtExport = SystemClock.elapsedRealtime()
        val shopping = shoppingStore.state.value
        val bootCount = shoppingStore.bootCount
        val hourglass = hourglassStore.backupSnapshot(elapsedAtExport)
        val foodCatalog = FoodCatalogStore.get(context).load()
        withContext(Dispatchers.IO) {
            val contents = snapshot(exportedAt, elapsedAtExport, shopping, bootCount, hourglass, foodCatalog).toString(2)
            val output = context.contentResolver.openOutputStream(destination, "wt")
                ?: throw IOException("Backup destination unavailable")
            output.bufferedWriter(Charsets.UTF_8).use { it.write(contents) }
        }
    }

    internal fun snapshot(
        exportedAt: Instant,
        elapsedAtExport: Long,
        shopping: ShoppingState,
        bootCount: Int,
        hourglass: HourglassBackupSnapshot,
        foodCatalog: FoodCatalog = FoodCatalog(),
    ): JSONObject = JSONObject()
        .put("format", "toolbox-backup")
        .put("version", FORMAT_VERSION)
        .put("exportedAt", exportedAt.toString())
        .put("foodCatalog", FoodCatalogStore.encode(foodCatalog))
        .put("shopping", ShoppingBackup.snapshot(shopping, bootCount, exportedAt, elapsedAtExport))
        .put("hourglass", JSONObject()
            .put("modules", JSONArray(hourglass.modules))
            .put("sessions", JSONArray().apply {
                hourglass.sessions.forEach { record ->
                    put(JSONObject()
                        .put("id", record.id)
                        .put("module", record.module)
                        .put("startedAt", record.start)
                        .put("endedAt", record.end)
                        .put("durationMillis", record.end - record.start))
                }
            })
            .put("activeSessionId", hourglass.activeSessionId ?: JSONObject.NULL))
}
