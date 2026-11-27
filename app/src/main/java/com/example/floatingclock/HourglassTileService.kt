package com.example.floatingclock

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class HourglassTileService : TileService() {
    private val store by lazy { HourglassStore.get(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch { store.recording.collect(::renderTile) }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::toggleRecording) else toggleRecording()
    }

    private fun toggleRecording() {
        when (store.recording.value) {
            HourglassRecording.RUNNING -> store.stopRecording()
            HourglassRecording.STOPPED -> if (!store.startRecording()) openToStart()
            HourglassRecording.STARTING, HourglassRecording.STOPPING -> Unit
        }
    }

    private fun renderTile(recording: HourglassRecording) {
        val tile = qsTile ?: return
        tile.state = when (recording) {
            HourglassRecording.RUNNING -> Tile.STATE_ACTIVE
            HourglassRecording.STOPPED -> Tile.STATE_INACTIVE
            HourglassRecording.STARTING, HourglassRecording.STOPPING -> Tile.STATE_UNAVAILABLE
        }
        tile.updateTile()
    }

    @Suppress("DEPRECATION") // The Intent overload is required through Android 13.
    private fun openToStart() {
        val intent = Intent(this, HourglassActivity::class.java)
            .setAction(HourglassActivity.ACTION_START_RECORDING)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
