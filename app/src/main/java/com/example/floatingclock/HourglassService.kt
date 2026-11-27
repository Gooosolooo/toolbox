package com.example.floatingclock

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HourglassService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { HourglassStore.get(this) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val overlay by lazy { HourglassOverlay(this, store) }
    private var registered = false
    private var active: ActiveUse? = null
    private var ticker: Job? = null
    private var wakeCheck: Job? = null
    private var overlayLabel: String? = null

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    wakeCheck?.cancel()
                    finishUse()
                }
                Intent.ACTION_SCREEN_ON -> checkWake(unlocked = false)
                Intent.ACTION_USER_PRESENT -> checkWake(unlocked = true)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            store.stopRecording()
            finishUse()
            return START_NOT_STICKY
        }
        if (!store.enabled.value) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!registered) {
            try {
                startForeground(NOTIFICATION_ID, notification())
            } catch (exception: IllegalStateException) {
                Log.w(TAG, "Unable to enter foreground for screen time recording", exception)
                stopSelf()
                return START_NOT_STICKY
            } catch (exception: SecurityException) {
                Log.w(TAG, "Foreground screen time recording permission unavailable", exception)
                stopSelf()
                return START_NOT_STICKY
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(this, screenEvents, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
            scope.launch { store.capsuleHidden.collect { renderOverlay() } }
        }
        store.onRecordingStarted()
        if (isUsable()) startUse(unlocked = false)
        return START_STICKY
    }

    override fun onDestroy() {
        if (registered) unregisterReceiver(screenEvents)
        finishUse()
        scope.cancel()
        store.onRecordingStopped()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (overlayLabel != null) overlay.reposition()
    }

    private fun isUsable(): Boolean = power.isInteractive && !keyguard.isKeyguardLocked

    private fun checkWake(unlocked: Boolean) {
        wakeCheck?.cancel()
        if (unlocked && isUsable()) {
            startUse(unlocked = true)
            return
        }
        wakeCheck = scope.launch {
            // Let the keyguard settle before distinguishing a wake from an unlock.
            delay(WAKE_CHECK_MS)
            if (isUsable()) startUse(unlocked)
        }
    }

    private fun startUse(unlocked: Boolean) {
        if (!store.enabled.value) return
        val current = active
        if (current != null) {
            if (unlocked && !current.unlocked) {
                current.unlocked = true
                store.save(current.snapshot())
            }
            return
        }
        val session = ActiveUse(System.currentTimeMillis(), SystemClock.elapsedRealtime(), unlocked)
        active = session
        store.capsuleHidden.value = false
        store.save(session.snapshot())
        ticker = scope.launch {
            var lastCheckpoint = session.elapsedStart
            var previousBounds: Pair<Long, Long>? = null
            var savedToday: Long? = null
            var lastRead = session.elapsedStart
            while (isActive) {
                if (!isUsable()) {
                    finishUse()
                    break
                }
                val elapsedNow = SystemClock.elapsedRealtime()
                val snapshot = session.snapshot(elapsedNow)
                if (elapsedNow - lastCheckpoint >= CHECKPOINT_MS) {
                    store.save(snapshot)
                    lastCheckpoint = elapsedNow
                }
                val zone = ZoneId.systemDefault()
                val day = LocalDate.now(zone)
                val bounds = day.hourglassStart(zone) to day.plusDays(1).hourglassStart(zone)
                if (bounds != previousBounds || (savedToday == null && elapsedNow - lastRead >= CHECKPOINT_MS)) {
                    previousBounds = bounds
                    lastRead = elapsedNow
                    savedToday = try {
                        store.totalBetween(bounds.first, bounds.second, snapshot.id)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: RuntimeException) {
                        Log.w(TAG, "Unable to read today's screen time", exception)
                        null
                    }
                }
                val inDay = (minOf(snapshot.end, bounds.second) - maxOf(snapshot.start, bounds.first))
                    .coerceAtLeast(0L)
                updateOverlay(elapsedNow - session.elapsedStart, savedToday?.plus(inDay))
                delay(TICK_MS)
            }
        }
    }

    private fun finishUse() {
        val session = active
        active = null
        ticker?.cancel()
        ticker = null
        overlayLabel = null
        overlay.render(null)
        if (session != null) store.save(session.snapshot())
    }

    private fun updateOverlay(elapsed: Long, today: Long?) {
        val seconds = elapsed / TICK_MS
        overlayLabel = getString(
            R.string.hourglass_overlay,
            String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
            today?.let { hourglassDuration(this, it, compact = true) } ?: getString(R.string.hourglass_unavailable),
        )
        renderOverlay()
    }

    private fun renderOverlay() {
        overlay.render(overlayLabel.takeUnless { store.capsuleHidden.value })
    }

    private fun notification(): Notification {
        val title = getString(R.string.hourglass_title)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, title, NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, HourglassActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, HourglassService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tool_hourglass)
            .setContentTitle(title)
            .setContentText(getString(R.string.hourglass_notification_active))
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.hourglass_stop), stop).build())
            .build()
    }

    private class ActiveUse(val start: Long, val elapsedStart: Long, var unlocked: Boolean) {
        private val id = UUID.randomUUID().toString()

        fun snapshot(now: Long = SystemClock.elapsedRealtime()) =
            HourglassSession(id, start, start + (now - elapsedStart).coerceAtLeast(0L), unlocked)
    }

    private companion object {
        const val TAG = "HourglassService"
        const val ACTION_STOP = "com.example.floatingclock.hourglass.STOP"
        const val CHANNEL_ID = "hourglass_recording"
        const val NOTIFICATION_ID = 4103
        const val TICK_MS = 1_000L
        const val WAKE_CHECK_MS = 400L
        const val CHECKPOINT_MS = 15_000L
    }
}
