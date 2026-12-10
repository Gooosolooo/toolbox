package com.example.floatingclock

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONException

internal data class HourglassSession(val id: String, val module: String, val start: Long, val end: Long)

internal class HourglassActiveSession(val module: String, private val start: Long, val elapsedStart: Long) {
    private val id = UUID.randomUUID().toString()

    fun snapshot(now: Long) = HourglassSession(id, module, start, start + (now - elapsedStart).coerceAtLeast(0L))
}

internal data class HourglassBackupSnapshot(
    val modules: List<String>,
    val sessions: List<HourglassSession>,
    val activeSessionId: String?,
)

internal data class HourglassModuleTime(val module: String, val duration: Long)

internal data class HourglassDay(val date: LocalDate, val modules: List<HourglassModuleTime>) {
    val duration: Long get() = modules.sumOf { it.duration }
}

internal data class HourglassLive(val module: String, val moduleTotal: Long? = null, val date: LocalDate? = null)

internal enum class HourglassRecording { STOPPED, STARTING, RUNNING, STOPPING }

internal data class HourglassPosition(val x: Float, val y: Float)

internal val defaultHourglassModules = listOf("社媒", "游戏")

internal fun isHourglassModuleName(name: String): Boolean =
    name.codePointCount(0, name.length) in 1..4 &&
        name.codePoints().allMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }

internal fun LocalDate.hourglassStart(zone: ZoneId): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

internal fun hourglassDays(sessions: Iterable<HourglassSession>, zone: ZoneId): List<HourglassDay> {
    val days = mutableMapOf<LocalDate, MutableMap<String, Long>>()
    for (session in sessions) {
        var start = session.start
        while (start < session.end) {
            val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            val end = minOf(session.end, day.plusDays(1).hourglassStart(zone))
            val totals = days.getOrPut(day) { mutableMapOf() }
            totals[session.module] = (totals[session.module] ?: 0L) + (end - start)
            start = end
        }
    }
    return days.entries.sortedByDescending { it.key }.map { (date, totals) ->
        val modules = totals.map { HourglassModuleTime(it.key, it.value) }
            .sortedWith(compareByDescending<HourglassModuleTime> { it.duration }.thenBy { it.module })
        HourglassDay(date, modules)
    }
}

internal class HourglassStore private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("hourglass_settings", Context.MODE_PRIVATE)
    private val database = object : SQLiteOpenHelper(
        context, File(context.noBackupFilesDir, "hourglass.db").absolutePath, null, 2,
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE module_sessions (
                    id TEXT PRIMARY KEY NOT NULL,
                    module TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    ended_at INTEGER NOT NULL CHECK (ended_at >= started_at)
                )""".trimIndent()
            )
            db.execSQL("CREATE INDEX module_sessions_module_end ON module_sessions(module, ended_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion == 1) {
                onCreate(db)
                db.execSQL("DROP TABLE IF EXISTS sessions")
            }
        }
    }

    // Serialize checkpoints, final writes and reads across service instances.
    private val executor = Executors.newSingleThreadExecutor()
    private val mutableRevision = MutableStateFlow(0L)
    val revision = mutableRevision.asStateFlow()
    private val mutableStorageError = MutableStateFlow(false)
    val storageError = mutableStorageError.asStateFlow()
    private val mutableModules = MutableStateFlow(
        defaultHourglassModules + readNames(MODULES_KEY).filterNot { it in defaultHourglassModules }
    )
    val modules = mutableModules.asStateFlow()
    private val mutableRecording = MutableStateFlow(HourglassRecording.STOPPED)
    val recording = mutableRecording.asStateFlow()
    private val mutableStartError = MutableStateFlow(false)
    val startError = mutableStartError.asStateFlow()
    private val mutableLive = MutableStateFlow<HourglassLive?>(null)
    val live = mutableLive.asStateFlow()
    val capsuleHidden = MutableStateFlow(false)
    private var activeSession: HourglassActiveSession? = null

    fun addModule(name: String): Boolean {
        if (!isHourglassModuleName(name) || name in modules.value) return false
        val updated = modules.value + name
        preferences.edit().putString(MODULES_KEY, JSONArray(updated).toString()).apply()
        mutableModules.value = updated
        return true
    }

    fun widgetModules(widgetId: Int): List<String> =
        if (preferences.contains(widgetKey(widgetId))) {
            readNames(widgetKey(widgetId)).filter { it in modules.value }.take(4)
        } else {
            modules.value.take(4)
        }

    fun saveWidgetModules(widgetId: Int, names: List<String>) {
        val selected = names.distinct().filter { it in modules.value }.take(4)
        preferences.edit().putString(widgetKey(widgetId), JSONArray(selected).toString()).apply()
    }

    fun removeWidgetModules(widgetIds: IntArray) {
        val edit = preferences.edit()
        widgetIds.forEach { edit.remove(widgetKey(it)) }
        edit.apply()
    }

    private fun widgetKey(widgetId: Int) = "widget_modules_$widgetId"

    private fun readNames(key: String): List<String> {
        val json = preferences.getString(key, null) ?: return emptyList()
        return try {
            val names = JSONArray(json)
            List(names.length()) { names.optString(it) }.filter(::isHourglassModuleName).distinct()
        } catch (exception: JSONException) {
            Log.w(TAG, "Unable to read hourglass modules", exception)
            emptyList()
        }
    }

    fun startRecording(module: String): Boolean {
        if (module !in modules.value) return false
        val previous = recording.value
        if (previous == HourglassRecording.STARTING || previous == HourglassRecording.STOPPING) return false
        if (previous == HourglassRecording.RUNNING && live.value?.module == module) return true
        mutableStartError.value = false
        mutableRecording.value = HourglassRecording.STARTING
        val intent = Intent(context, HourglassService::class.java).putExtra(HourglassService.EXTRA_MODULE, module)
        try {
            if (context.startForegroundService(intent) != null) return true
        } catch (exception: IllegalStateException) {
            Log.w(TAG, "Foreground recording could not start", exception)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Foreground recording permission unavailable", exception)
        }
        mutableRecording.value = previous
        mutableStartError.value = true
        return false
    }

    fun stopRecording() {
        if (recording.value != HourglassRecording.RUNNING) return
        onRecordingFinishing()
        if (!context.stopService(Intent(context, HourglassService::class.java))) onRecordingStopped()
    }

    fun onRecordingStarted(session: HourglassActiveSession) {
        activeSession = session
        mutableLive.value = HourglassLive(session.module)
        mutableRecording.value = HourglassRecording.RUNNING
    }

    fun setLiveTotal(module: String, total: Long?, date: LocalDate) {
        mutableLive.value = HourglassLive(module, total, date)
    }

    fun onRecordingFinishing() {
        mutableRecording.value = HourglassRecording.STOPPING
    }

    fun onSessionFinished() {
        activeSession = null
    }

    fun onRecordingStopped(startFailed: Boolean = false) {
        activeSession = null
        capsuleHidden.value = false
        mutableLive.value = null
        mutableStartError.value = startFailed
        mutableRecording.value = HourglassRecording.STOPPED
    }

    fun capsulePosition(): HourglassPosition =
        HourglassPosition(preferences.getFloat("capsule_x", 0.5f), preferences.getFloat("capsule_y", 0f))

    fun saveCapsulePosition(position: HourglassPosition) {
        preferences.edit().putFloat("capsule_x", position.x).putFloat("capsule_y", position.y).apply()
    }

    fun save(session: HourglassSession) {
        if (session.end <= session.start) return
        executor.execute {
            try {
                val values = ContentValues().apply {
                    put("id", session.id)
                    put("module", session.module)
                    put("started_at", session.start)
                    put("ended_at", session.end)
                }
                check(database.writableDatabase.insertWithOnConflict(
                    "module_sessions", null, values, SQLiteDatabase.CONFLICT_REPLACE,
                ) != -1L)
                mutableStorageError.value = false
                mutableRevision.value += 1
            } catch (exception: RuntimeException) {
                Log.w(TAG, "Unable to save module time", exception)
                mutableStorageError.value = true
            }
        }
    }

    suspend fun history(zone: ZoneId): List<HourglassDay> = read { db -> hourglassDays(readSessions(db), zone) }

    // Capture on the service's main thread before the queued database read.
    suspend fun backupSnapshot(elapsedAtExport: Long): HourglassBackupSnapshot {
        val names = modules.value
        val active = activeSession?.snapshot(elapsedAtExport)
        return read { db ->
            val saved = readSessions(db)
            val sessions = if (active == null) saved else saved.filterNot { it.id == active.id } + active
            HourglassBackupSnapshot(names, sessions.sortedBy { it.start }, active?.id)
        }
    }

    private fun readSessions(db: SQLiteDatabase): List<HourglassSession> =
        db.rawQuery("SELECT id, module, started_at, ended_at FROM module_sessions", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(HourglassSession(cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getLong(3)))
                }
            }
        }

    suspend fun totalBetween(module: String, start: Long, end: Long, excludedId: String): Long = read { db ->
        db.rawQuery(
            """SELECT COALESCE(SUM(MIN(ended_at, CAST(? AS INTEGER)) - MAX(started_at, CAST(? AS INTEGER))), 0)
                FROM module_sessions WHERE module = ? AND ended_at > ? AND started_at < ? AND id != ?""".trimIndent(),
            arrayOf(end.toString(), start.toString(), module, start.toString(), end.toString(), excludedId),
        ).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }
    }

    private suspend fun <T> read(query: (SQLiteDatabase) -> T): T =
        suspendCancellableCoroutine { continuation ->
            executor.execute {
                if (continuation.isActive) {
                    try {
                        continuation.resume(query(database.readableDatabase))
                    } catch (exception: RuntimeException) {
                        continuation.resumeWithException(exception)
                    }
                }
            }
        }

    companion object {
        private const val TAG = "HourglassStore"
        private const val MODULES_KEY = "manual_modules"
        private var instance: HourglassStore? = null

        @Synchronized
        fun get(context: Context): HourglassStore =
            instance ?: HourglassStore(context.applicationContext).also { instance = it }
    }
}
