package com.example.floatingclock

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

internal data class HourglassSession(
    val id: String,
    val start: Long,
    val end: Long,
    val unlocked: Boolean,
)

internal data class HourglassUsage(
    val id: String,
    val start: Long,
    val end: Long,
    val unlocked: Boolean,
    val continued: Boolean,
) {
    val duration: Long get() = end - start
}

internal data class HourglassDay(val date: LocalDate, val usages: List<HourglassUsage>) {
    val duration: Long get() = usages.sumOf { it.duration }
    val unlocks: Int get() = usages.count { it.unlocked }
}

internal fun LocalDate.hourglassStart(zone: ZoneId): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

internal fun hourglassDays(sessions: List<HourglassSession>, zone: ZoneId): List<HourglassDay> {
    val days = mutableMapOf<LocalDate, MutableList<HourglassUsage>>()
    sessions.forEach { session ->
        var start = session.start
        do {
            val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            val end = minOf(session.end, day.plusDays(1).hourglassStart(zone))
            val continued = start != session.start
            days.getOrPut(day) { mutableListOf() }.add(
                HourglassUsage(session.id, start, end, session.unlocked && !continued, continued)
            )
            start = end
        } while (start < session.end)
    }
    return days.entries.sortedByDescending { it.key }.map { (date, usages) ->
        HourglassDay(date, usages.sortedByDescending { it.start })
    }
}

internal enum class HourglassRecording { STOPPED, STARTING, RUNNING, STOPPING }

internal data class HourglassPosition(val x: Float, val y: Float)

internal class HourglassStore private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("hourglass_settings", Context.MODE_PRIVATE)
    private val database = object : SQLiteOpenHelper(
        context, File(context.noBackupFilesDir, "hourglass.db").absolutePath, null, 1,
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE sessions (
                    id TEXT PRIMARY KEY NOT NULL,
                    started_at INTEGER NOT NULL,
                    ended_at INTEGER NOT NULL CHECK (ended_at >= started_at),
                    unlocked INTEGER NOT NULL
                )""".trimIndent()
            )
            db.execSQL("CREATE INDEX sessions_ended_at ON sessions(ended_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Version 1 is the initial schema.
        }
    }
    // Order checkpoint writes, final writes and reads even across service restarts.
    private val executor = Executors.newSingleThreadExecutor()
    private val mutableRevision = MutableStateFlow(0L)
    val revision = mutableRevision.asStateFlow()
    private val mutableStorageError = MutableStateFlow(false)
    val storageError = mutableStorageError.asStateFlow()
    private val mutableEnabled = MutableStateFlow(preferences.getBoolean("enabled", false))
    val enabled = mutableEnabled.asStateFlow()
    private val mutableRecording = MutableStateFlow(HourglassRecording.STOPPED)
    val recording = mutableRecording.asStateFlow()
    val capsuleHidden = MutableStateFlow(false)

    fun startRecording(): Boolean {
        if (recording.value != HourglassRecording.STOPPED) return true
        mutableRecording.value = HourglassRecording.STARTING
        val wasEnabled = enabled.value
        setEnabled(true)
        try {
            ContextCompat.startForegroundService(context, Intent(context, HourglassService::class.java))
            return true
        } catch (exception: IllegalStateException) {
            Log.w(TAG, "Foreground recording could not start", exception)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Foreground recording permission unavailable", exception)
        }
        setEnabled(wasEnabled)
        onRecordingStopped()
        return false
    }

    fun stopRecording() {
        setEnabled(false)
        mutableRecording.value = HourglassRecording.STOPPING
        if (!context.stopService(Intent(context, HourglassService::class.java))) onRecordingStopped()
    }

    fun onRecordingStarted() {
        mutableRecording.value = HourglassRecording.RUNNING
    }

    fun onRecordingStopped() {
        capsuleHidden.value = false
        mutableRecording.value = HourglassRecording.STOPPED
    }

    private fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("enabled", enabled).apply()
        mutableEnabled.value = enabled
    }

    fun capsulePosition(): HourglassPosition {
        return HourglassPosition(preferences.getFloat("capsule_x", 0.5f), preferences.getFloat("capsule_y", 0f))
    }

    fun saveCapsulePosition(position: HourglassPosition) {
        preferences.edit().putFloat("capsule_x", position.x).putFloat("capsule_y", position.y).apply()
    }

    fun save(session: HourglassSession) {
        executor.execute {
            try {
                val values = ContentValues().apply {
                    put("id", session.id)
                    put("started_at", session.start)
                    put("ended_at", session.end)
                    put("unlocked", if (session.unlocked) 1 else 0)
                }
                check(database.writableDatabase.insertWithOnConflict(
                    "sessions", null, values, SQLiteDatabase.CONFLICT_REPLACE,
                ) != -1L)
                mutableStorageError.value = false
                mutableRevision.value += 1
            } catch (exception: RuntimeException) {
                Log.w(TAG, "Unable to save screen time", exception)
                mutableStorageError.value = true
            }
        }
    }

    suspend fun history(zone: ZoneId): List<HourglassDay> = read { db ->
        val sessions = db.rawQuery("SELECT id, started_at, ended_at, unlocked FROM sessions", null)
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            HourglassSession(
                                cursor.getString(0), cursor.getLong(1), cursor.getLong(2), cursor.getInt(3) != 0,
                            )
                        )
                    }
                }
            }
        hourglassDays(sessions, zone)
    }

    suspend fun totalBetween(start: Long, end: Long, excludedId: String): Long = read { db ->
        db.rawQuery(
            """SELECT COALESCE(SUM(MIN(ended_at, CAST(? AS INTEGER)) - MAX(started_at, CAST(? AS INTEGER))), 0)
                FROM sessions WHERE ended_at > ? AND started_at < ? AND id != ?""".trimIndent(),
            arrayOf(end.toString(), start.toString(), start.toString(), end.toString(), excludedId),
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
        private var instance: HourglassStore? = null

        @Synchronized
        fun get(context: Context): HourglassStore =
            instance ?: HourglassStore(context.applicationContext).also { instance = it }
    }
}
