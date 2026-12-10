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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HourglassActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[HourglassViewModel::class.java] }
    private val store by lazy { HourglassStore.get(this) }
    private var overlayAllowed by mutableStateOf(false)
    private var shortcutOpenCount by mutableIntStateOf(0)
    private var widgetStart: Job? = null
    private val overlaySettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        overlayAllowed = Settings.canDrawOverlays(this)
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                val history by model.history.collectAsStateWithLifecycle()
                val modules by store.modules.collectAsStateWithLifecycle()
                val recording by store.recording.collectAsStateWithLifecycle()
                val live by store.live.collectAsStateWithLifecycle()
                val hidden by store.capsuleHidden.collectAsStateWithLifecycle()
                val startError by store.startError.collectAsStateWithLifecycle()
                val storageError by store.storageError.collectAsStateWithLifecycle()
                var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
                var showAdd by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(shortcutOpenCount) {
                    if (shortcutOpenCount > 0) {
                        selectedDate = null
                        showAdd = false
                    }
                }
                BackHandler(selectedDate != null) { selectedDate = null }
                HourglassScreen(
                    state = HourglassScreenState(
                        history, modules, recording, live, overlayAllowed, hidden, startError, storageError,
                    ),
                    selectedDate = selectedDate,
                    onBack = { if (selectedDate != null) selectedDate = null else finish() },
                    onSelectModule = { startModule(it, requestNotifications = true) },
                    onStop = store::stopRecording,
                    onAddModule = { showAdd = true },
                    onGrantOverlay = ::openOverlaySettings,
                    onShowCapsule = { store.capsuleHidden.value = false },
                    onDayClick = { selectedDate = it.toString() },
                    onRetry = model::refresh,
                )
                if (showAdd) {
                    AddHourglassModuleDialog(
                        modules = modules,
                        onDismiss = { showAdd = false },
                        onAdd = { if (store.addModule(it)) showAdd = false },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        overlayAllowed = Settings.canDrawOverlays(this)
        model.refresh()
    }

    override fun onPostResume() {
        super.onPostResume()
        val request = intent
        val module = request.getStringExtra(EXTRA_WIDGET_MODULE) ?: return
        widgetStart = lifecycleScope.launch {
            store.recording.first { it == HourglassRecording.RUNNING || it == HourglassRecording.STOPPED }
            // Consume an explicit widget tap once and only while this Activity can start the service.
            request.removeExtra(EXTRA_WIDGET_MODULE)
            shortcutOpenCount += 1
            startModule(module, requestNotifications = false)
        }
    }

    override fun onPause() {
        widgetStart?.cancel()
        widgetStart = null
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun startModule(module: String, requestNotifications: Boolean) {
        val wasStopped = store.recording.value == HourglassRecording.STOPPED
        val started = store.startRecording(module)
        if (started && wasStopped && requestNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openOverlaySettings() {
        overlaySettings.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    }

    internal companion object {
        const val EXTRA_WIDGET_MODULE = "com.example.floatingclock.hourglass.WIDGET_MODULE"
    }
}

internal data class HourglassHistory(
    val days: List<HourglassDay> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

internal class HourglassViewModel(application: Application) : AndroidViewModel(application) {
    private val store = HourglassStore.get(application)
    private val refreshes = MutableStateFlow(0L)
    val history = combine(store.revision, refreshes) { _, _ ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        try {
            HourglassHistory(store.history(zone), today, loading = false)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: RuntimeException) {
            Log.w("HourglassViewModel", "Unable to load module statistics", exception)
            HourglassHistory(today = today, loading = false, failed = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), HourglassHistory())

    fun refresh() {
        refreshes.value += 1
    }
}

private data class HourglassScreenState(
    val history: HourglassHistory,
    val modules: List<String>,
    val recording: HourglassRecording = HourglassRecording.STOPPED,
    val live: HourglassLive? = null,
    val overlayAllowed: Boolean = true,
    val capsuleHidden: Boolean = false,
    val startError: Boolean = false,
    val storageError: Boolean = false,
)

@Composable
private fun HourglassScreen(
    state: HourglassScreenState,
    selectedDate: String?,
    onBack: () -> Unit,
    onSelectModule: (String) -> Unit,
    onStop: () -> Unit,
    onAddModule: () -> Unit,
    onGrantOverlay: () -> Unit,
    onShowCapsule: () -> Unit,
    onDayClick: (LocalDate) -> Unit,
    onRetry: () -> Unit,
) {
    val days = hourglassDisplayDays(state.history, state.live)
    val day = days.firstOrNull { it.date.toString() == selectedDate }
    val context = LocalContext.current
    val shape = MaterialTheme.shapes.medium
    val busy = state.recording == HourglassRecording.STARTING || state.recording == HourglassRecording.STOPPING
    val date = state.live?.date ?: state.history.today
    val today = days.firstOrNull { it.date == date }?.modules.orEmpty()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding()) {
            ToolboxTopBar(
                day?.let { formatHourglassDate(it.date) } ?: stringResource(R.string.hourglass_title),
                onBack, Modifier.padding(start = 4.dp, end = 16.dp),
            )
            key(selectedDate) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (selectedDate == null) {
                        item { HourglassStatus(state, onStop, onGrantOverlay, onShowCapsule) }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.hourglass_modules), Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = onAddModule) { Text(stringResource(R.string.hourglass_add_module)) }
                            }
                        }
                        items(state.modules.chunked(2), key = { it.first() }) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { module ->
                                    HourglassModuleButton(
                                        module, today.firstOrNull { it.module == module }?.duration ?: 0L,
                                        selected = module == state.live?.module, enabled = !busy,
                                        onClick = { onSelectModule(module) }, modifier = Modifier.weight(1f),
                                    )
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        item {
                            Text(stringResource(R.string.hourglass_statistics), Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    if (state.storageError) {
                        item { ToolboxStatusCard(stringResource(R.string.hourglass_storage_error), error = true) }
                    }
                    when {
                        state.history.loading -> item { ToolboxStatusCard(stringResource(R.string.hourglass_loading)) }
                        state.history.failed -> item {
                            ToolboxStatusCard(stringResource(R.string.hourglass_history_error), error = true) {
                                TextButton(onClick = onRetry) { Text(stringResource(R.string.hourglass_retry)) }
                            }
                        }
                        day != null -> item { HourglassDayCharts(day) }
                        days.isEmpty() || selectedDate != null -> item {
                            ToolboxStatusCard(stringResource(R.string.hourglass_history_empty))
                        }
                        else -> items(days, key = { it.date.toEpochDay() }) { entry ->
                            Surface(onClick = { onDayClick(entry.date) }, modifier = Modifier.fillMaxWidth(), shape = shape, border = toolboxCardBorder()) {
                                Row(
                                    Modifier.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(formatHourglassDate(entry.date), Modifier.weight(1f))
                                    Text(hourglassDuration(context, entry.duration),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun hourglassDisplayDays(history: HourglassHistory, live: HourglassLive?): List<HourglassDay> {
    val total = live?.moduleTotal ?: return history.days
    val date = live.date ?: return history.days
    if (total == 0L) return history.days
    val current = history.days.firstOrNull { it.date == date }?.modules.orEmpty()
    val modules = (current.filterNot { it.module == live.module } + HourglassModuleTime(live.module, total))
        .sortedWith(compareByDescending<HourglassModuleTime> { it.duration }.thenBy { it.module })
    return listOf(HourglassDay(date, modules)) + history.days.filterNot { it.date == date }
}

@Composable
private fun HourglassStatus(
    state: HourglassScreenState,
    onStop: () -> Unit,
    onGrantOverlay: () -> Unit,
    onShowCapsule: () -> Unit,
) {
    val running = state.recording == HourglassRecording.RUNNING
    val label = when (state.recording) {
        HourglassRecording.STARTING -> R.string.hourglass_status_starting
        HourglassRecording.STOPPING -> R.string.hourglass_status_stopping
        HourglassRecording.RUNNING -> R.string.hourglass_status_active
        HourglassRecording.STOPPED -> R.string.hourglass_status_inactive
    }
    Surface(shape = MaterialTheme.shapes.medium, border = toolboxCardBorder(), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                    if (running) {
                        state.live?.let { Text(it.module, style = MaterialTheme.typography.titleMedium) }
                    }
                }
                if (running) Button(onClick = onStop, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.hourglass_end))
                }
            }
            if (state.startError) {
                Text(stringResource(R.string.hourglass_start_error), color = MaterialTheme.colorScheme.error)
            }
            if (running && !state.overlayAllowed) {
                TextButton(onClick = onGrantOverlay) { Text(stringResource(R.string.hourglass_overlay_permission)) }
            } else if (running && state.capsuleHidden) {
                TextButton(onClick = onShowCapsule) { Text(stringResource(R.string.hourglass_show_capsule)) }
            }
        }
    }
}

@Composable
private fun HourglassModuleButton(
    module: String,
    duration: Long,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick, modifier = modifier.semantics { this.selected = selected }, enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else toolboxCardBorder(),
        color = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.heightIn(min = 62.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(module, style = MaterialTheme.typography.titleMedium)
            Text(hourglassDuration(LocalContext.current, duration), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AddHourglassModuleDialog(modules: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val name = input.trim()
    val duplicate = name in modules
    val valid = isHourglassModuleName(name) && !duplicate
    ToolboxDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hourglass_add_module)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.hourglass_module_name)) },
                supportingText = {
                    Text(stringResource(if (duplicate) R.string.hourglass_module_duplicate else R.string.hourglass_module_rule))
                },
                singleLine = true,
                isError = name.isNotEmpty() && !valid,
            )
        },
        confirmButton = {
            ToolboxDialogAction(onClick = { onAdd(name) }, enabled = valid) { Text(stringResource(R.string.hourglass_add)) }
        },
        dismissButton = {
            ToolboxDialogDismiss(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

internal fun formatHourglassDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

internal fun hourglassDuration(context: Context, milliseconds: Long): String {
    val minutes = milliseconds / 60_000L
    return when {
        minutes >= 60L -> context.getString(R.string.hourglass_hours, minutes / 60L, minutes % 60L)
        milliseconds in 1..59_999 -> context.getString(R.string.hourglass_short_duration)
        else -> context.getString(R.string.hourglass_compact_minutes, minutes)
    }
}

internal fun hourglassElapsed(milliseconds: Long): String {
    val seconds = milliseconds / 1_000L
    val minutes = seconds / 60L
    return if (minutes >= 60L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", minutes / 60L, minutes % 60L, seconds % 60L)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds % 60L)
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 320, fontScale = 1.6f)
@Composable
private fun HourglassModulesPreview() = ToolboxTheme {
    val day = LocalDate.of(2026, 12, 2)
    HourglassScreen(
        HourglassScreenState(
            HourglassHistory(listOf(HourglassDay(day.minusDays(1), listOf(HourglassModuleTime("社媒", 4_800_000)))),
                day, loading = false),
            listOf("社媒", "游戏", "阅读", "视频"),
            HourglassRecording.RUNNING, HourglassLive("社媒", 2_880_000, day),
        ),
        null, {}, {}, {}, {}, {}, {}, {}, {},
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun HourglassEmptyPreview() = ToolboxTheme {
    HourglassScreen(
        HourglassScreenState(HourglassHistory(loading = false), defaultHourglassModules),
        null, {}, {}, {}, {}, {}, {}, {}, {},
    )
}

@Preview(showBackground = true, widthDp = 320, fontScale = 1.6f)
@Composable
private fun HourglassHistoryErrorPreview() = ToolboxTheme {
    HourglassScreen(
        HourglassScreenState(HourglassHistory(loading = false, failed = true), defaultHourglassModules),
        null, {}, {}, {}, {}, {}, {}, {}, {},
    )
}
