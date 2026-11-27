package com.example.floatingclock

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class HourglassActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[HourglassViewModel::class.java] }
    private val store by lazy { HourglassStore.get(this) }
    private var overlayAllowed by mutableStateOf(false)
    private var startFailed by mutableStateOf(false)
    private var startFromTile = false
    private val overlaySettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        overlayAllowed = Settings.canDrawOverlays(this)
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        readTileRequest(intent)
        setContent {
            ToolboxTheme {
                val history by model.history.collectAsStateWithLifecycle()
                val enabled by store.enabled.collectAsStateWithLifecycle()
                val recording by store.recording.collectAsStateWithLifecycle()
                val capsuleHidden by store.capsuleHidden.collectAsStateWithLifecycle()
                val storageError by store.storageError.collectAsStateWithLifecycle()
                var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
                val selected = history.days.firstOrNull { it.date.toString() == selectedDate }
                BackHandler(selectedDate != null) { selectedDate = null }
                HourglassScreen(
                    history = history,
                    day = selected,
                    showingDetail = selectedDate != null,
                    enabled = enabled,
                    recording = recording,
                    overlayAllowed = overlayAllowed,
                    capsuleHidden = capsuleHidden,
                    startFailed = startFailed,
                    storageError = storageError,
                    onBack = { if (selectedDate != null) selectedDate = null else finish() },
                    onToggle = ::setRecording,
                    onGrantOverlay = ::openOverlaySettings,
                    onShowCapsule = { store.capsuleHidden.value = false },
                    onDayClick = { selectedDate = it.toString() },
                    onRetry = model::refresh,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        overlayAllowed = Settings.canDrawOverlays(this)
        model.refresh()
        if (startFromTile) {
            startFromTile = false
            startFailed = !store.startRecording()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTileRequest(intent)
    }

    private fun readTileRequest(intent: Intent) {
        if (intent.action == ACTION_START_RECORDING) {
            startFromTile = true
            intent.action = null
        }
    }

    private fun setRecording(checked: Boolean) {
        startFailed = false
        if (!checked) {
            store.stopRecording()
            return
        }
        startFailed = !store.startRecording()
        if (!startFailed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openOverlaySettings() {
        overlaySettings.launch(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }

    internal companion object {
        const val ACTION_START_RECORDING = "com.example.floatingclock.hourglass.START_RECORDING"
    }
}

internal data class HourglassHistory(
    val days: List<HourglassDay> = emptyList(),
    val zone: ZoneId = ZoneId.systemDefault(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

internal class HourglassViewModel(application: Application) : AndroidViewModel(application) {
    private val store = HourglassStore.get(application)
    private val refreshes = MutableStateFlow(0L)
    val history = combine(store.revision, refreshes) { _, _ ->
        val zone = ZoneId.systemDefault()
        try {
            HourglassHistory(store.history(zone), zone, loading = false)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: RuntimeException) {
            Log.w("HourglassViewModel", "Unable to load screen time history", exception)
            HourglassHistory(zone = zone, loading = false, failed = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), HourglassHistory())

    fun refresh() {
        refreshes.value += 1
    }
}

@Composable
private fun HourglassScreen(
    history: HourglassHistory,
    day: HourglassDay?,
    showingDetail: Boolean,
    enabled: Boolean,
    recording: HourglassRecording,
    overlayAllowed: Boolean,
    capsuleHidden: Boolean,
    startFailed: Boolean,
    storageError: Boolean,
    onBack: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onGrantOverlay: () -> Unit,
    onShowCapsule: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onRetry: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.search_back))
                }
                Text(
                    day?.let { formatHourglassDate(it.date) } ?: stringResource(R.string.hourglass_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!showingDetail) {
                    item {
                        val running = recording == HourglassRecording.RUNNING
                        val status = when {
                            recording == HourglassRecording.STARTING -> R.string.hourglass_status_starting
                            recording == HourglassRecording.STOPPING -> R.string.hourglass_status_stopping
                            running && !overlayAllowed -> R.string.hourglass_status_overlay_missing
                            running && capsuleHidden -> R.string.hourglass_status_capsule_hidden
                            running -> R.string.hourglass_status_active
                            startFailed -> R.string.hourglass_start_error
                            enabled -> R.string.hourglass_status_interrupted
                            else -> R.string.hourglass_status_inactive
                        }
                        HourglassSettings(recording, overlayAllowed, capsuleHidden, status, onToggle, onGrantOverlay, onShowCapsule)
                    }
                    item {
                        Text(stringResource(R.string.hourglass_history), style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (storageError) {
                    item { Text(stringResource(R.string.hourglass_storage_error), color = MaterialTheme.colorScheme.error) }
                }
                when {
                    history.loading -> item { Text(stringResource(R.string.hourglass_loading)) }
                    history.failed -> item {
                        Text(stringResource(R.string.hourglass_history_error))
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.hourglass_retry)) }
                    }
                    showingDetail && day != null -> {
                        item { HourglassDaySummary(day) }
                        items(day.usages, key = { it.id }) { usage ->
                            HourglassUsageRow(usage, history.zone)
                        }
                    }
                    history.days.isEmpty() || showingDetail -> item {
                        Text(stringResource(R.string.hourglass_history_empty))
                    }
                    else -> items(history.days, key = { it.date.toEpochDay() }) { entry ->
                        Surface(
                            onClick = { onDayClick(entry.date) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(formatHourglassDate(entry.date), style = MaterialTheme.typography.titleMedium)
                                Text(hourglassDuration(LocalContext.current, entry.duration))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourglassSettings(
    recording: HourglassRecording,
    overlayAllowed: Boolean,
    capsuleHidden: Boolean,
    status: Int,
    onToggle: (Boolean) -> Unit,
    onGrantOverlay: () -> Unit,
    onShowCapsule: () -> Unit,
) {
    val label = stringResource(R.string.hourglass_recording)
    val running = recording == HourglassRecording.RUNNING
    Surface(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    label,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Switch(
                    checked = running,
                    enabled = running || recording == HourglassRecording.STOPPED,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
            Text(stringResource(status), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (running && !overlayAllowed) {
                TextButton(onClick = onGrantOverlay) {
                    Text(stringResource(R.string.hourglass_overlay_permission))
                }
            } else if (running && capsuleHidden) {
                TextButton(onClick = onShowCapsule) { Text(stringResource(R.string.hourglass_show_capsule)) }
            }
        }
    }
}

@Composable
private fun HourglassDaySummary(day: HourglassDay) {
    val duration = hourglassDuration(LocalContext.current, day.duration)
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.hourglass_usage_total, duration), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.hourglass_unlock_count, day.unlocks))
    }
}

@Composable
private fun HourglassUsageRow(usage: HourglassUsage, zone: ZoneId) {
    val context = LocalContext.current
    val clock = android.text.format.DateFormat.getTimeFormat(context).apply {
        timeZone = java.util.TimeZone.getTimeZone(zone.id)
    }
    val start = clock.format(java.util.Date(usage.start))
    val end = clock.format(java.util.Date(usage.end))
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.hourglass_usage_time_range, start, end))
            Text(hourglassDuration(context, usage.duration), style = MaterialTheme.typography.titleMedium)
            if (usage.continued || !usage.unlocked) {
                val label = if (usage.continued) R.string.hourglass_continued else R.string.hourglass_partial
                Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun formatHourglassDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

internal fun hourglassDuration(context: Context, milliseconds: Long, compact: Boolean = false): String {
    val seconds = milliseconds / 1_000
    val hours = seconds / 3_600
    val minutes = seconds / 60
    return when {
        compact && hours > 0 -> context.getString(R.string.hourglass_hours, hours, minutes % 60)
        compact && minutes > 0 -> context.getString(R.string.hourglass_compact_minutes, minutes)
        hours > 0 -> context.getString(R.string.hourglass_full_duration, hours, minutes % 60, seconds % 60)
        minutes > 0 -> context.getString(R.string.hourglass_minutes, minutes, seconds % 60)
        milliseconds in 1..999 -> context.getString(R.string.hourglass_short_duration)
        else -> context.getString(R.string.hourglass_seconds, seconds)
    }
}

@Preview(showBackground = true)
@Composable
private fun HourglassPreview() {
    val zone = ZoneId.systemDefault()
    val start = Instant.parse("2026-11-24T06:16:00Z").toEpochMilli()
    val history = HourglassHistory(
        hourglassDays(listOf(HourglassSession("preview", start, start + 755_000, true)), zone),
        zone,
        loading = false,
    )
    ToolboxTheme {
        HourglassScreen(
            history = history, day = null, showingDetail = false, enabled = true,
            recording = HourglassRecording.RUNNING, overlayAllowed = true, capsuleHidden = true,
            startFailed = false, storageError = false, onBack = {}, onToggle = {},
            onGrantOverlay = {}, onShowCapsule = {}, onDayClick = {}, onRetry = {},
        )
    }
}
