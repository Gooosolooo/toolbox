package com.example.floatingclock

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class HourglassService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { HourglassStore.get(this) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val overlay = lazy { HourglassOverlay(this, store) }
    private var registered = false
    private var startFailed = false
    private var active: HourglassActiveSession? = null
    private var ticker: Job? = null
    private var overlayLabel: String? = null

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) endRecording()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            endRecording()
            return START_NOT_STICKY
        }
        val module = intent?.getStringExtra(EXTRA_MODULE)
        if (module == null || module !in store.modules.value) {
            if (active == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, notification(module))
        } catch (exception: IllegalStateException) {
            failStart(exception)
            return START_NOT_STICKY
        } catch (exception: SecurityException) {
            failStart(exception)
            return START_NOT_STICKY
        }
        if (!registered) {
            ContextCompat.registerReceiver(
                this, screenEvents, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            registered = true
            scope.launch { store.capsuleHidden.collect { renderOverlay() } }
        }
        if (power.isInteractive) {
            startUse(module)
        } else {
            endRecording()
        }
        return START_NOT_STICKY
    }

    private fun failStart(exception: RuntimeException) {
        startFailed = true
        Log.w(TAG, "Unable to start module recording", exception)
        endRecording()
    }

    override fun onDestroy() {
        if (registered) unregisterReceiver(screenEvents)
        finishUse()
        scope.cancel()
        store.onRecordingStopped(startFailed)
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (overlay.isInitialized()) overlay.value.reposition()
    }

    private fun startUse(module: String) {
        if (active?.module == module) return
        val now = SystemClock.elapsedRealtime()
        val wallNow = System.currentTimeMillis()
        finishUse(now)
        val session = HourglassActiveSession(module, wallNow, now)
        active = session
        store.capsuleHidden.value = false
        store.onRecordingStarted(session)
        ticker = scope.launch { track(session) }
    }

    private suspend fun track(session: HourglassActiveSession) {
        var lastCheckpoint = session.elapsedStart
        var previousBounds: Pair<Long, Long>? = null
        var savedToday: Long? = null
        var lastRead = session.elapsedStart
        while (currentCoroutineContext().isActive) {
            if (!power.isInteractive) {
                endRecording()
                return
            }
            val elapsedNow = SystemClock.elapsedRealtime()
            val snapshot = session.snapshot(elapsedNow)
            val zone = ZoneId.systemDefault()
            val day = LocalDate.now(zone)
            val bounds = day.hourglassStart(zone) to day.plusDays(1).hourglassStart(zone)
            if (elapsedNow - lastCheckpoint >= CHECKPOINT_MS || (previousBounds != null && bounds != previousBounds)) {
                store.save(snapshot)
                lastCheckpoint = elapsedNow
            }
            if (bounds != previousBounds || (savedToday == null && elapsedNow - lastRead >= CHECKPOINT_MS)) {
                previousBounds = bounds
                lastRead = elapsedNow
                savedToday = try {
                    store.totalBetween(session.module, bounds.first, bounds.second, snapshot.id)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: RuntimeException) {
                    Log.w(TAG, "Unable to read module time", exception)
                    null
                }
            }
            val inDay = (minOf(snapshot.end, bounds.second) - maxOf(snapshot.start, bounds.first)).coerceAtLeast(0L)
            val total = savedToday?.plus(inDay)
            store.setLiveTotal(session.module, total, day)
            overlayLabel = getString(
                R.string.hourglass_overlay,
                hourglassElapsed(elapsedNow - session.elapsedStart),
                session.module,
                total?.let { hourglassDuration(this, it) } ?: getString(R.string.hourglass_unavailable),
            )
            renderOverlay()
            delay(TICK_MS)
        }
    }

    private fun endRecording() {
        store.onRecordingFinishing()
        finishUse()
        stopSelf()
    }

    private fun finishUse(now: Long = SystemClock.elapsedRealtime()) {
        val session = active
        active = null
        ticker?.cancel()
        ticker = null
        overlayLabel = null
        renderOverlay()
        if (session != null) {
            store.save(session.snapshot(now))
            store.onSessionFinished()
        }
    }

    private fun renderOverlay() {
        val label = overlayLabel.takeUnless { store.capsuleHidden.value }
        if (label != null || overlay.isInitialized()) overlay.value.render(label)
    }

    private fun notification(module: String): Notification {
        val title = getString(R.string.hourglass_title)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, title, NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, HourglassActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, HourglassService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tool_hourglass)
            .setContentTitle(title)
            .setContentText(getString(R.string.hourglass_notification_active, module))
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.hourglass_stop), stop).build())
            .build()
    }

    internal companion object {
        const val EXTRA_MODULE = "com.example.floatingclock.hourglass.MODULE"
        private const val TAG = "HourglassService"
        private const val ACTION_STOP = "com.example.floatingclock.hourglass.STOP"
        private const val CHANNEL_ID = "hourglass_recording"
        private const val NOTIFICATION_ID = 4103
        private const val TICK_MS = 1_000L
        private const val CHECKPOINT_MS = 15_000L
    }
}
