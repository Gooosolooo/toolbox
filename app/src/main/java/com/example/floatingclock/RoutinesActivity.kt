package com.example.floatingclock

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch

class RoutinesActivity : ComponentActivity() {
    private val store by lazy { RoutinesStore.get(applicationContext) }
    private var routines by mutableStateOf<List<Routine>>(emptyList())
    private var loading by mutableStateOf(true)
    private var saving by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var loadFailed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                RoutinesRoute(routines, loading, saving, error, loadFailed,
                    onRetry = ::load, onDismissError = { error = null },
                    onSave = ::save, onBack = ::finish)
            }
        }
        load()
    }

    private fun load() {
        loading = true
        error = null
        lifecycleScope.launch {
            try {
                routines = store.load()
                loadFailed = false
            } catch (exception: IOException) {
                Log.w("RoutinesActivity", "Could not load routines", exception)
                loadFailed = true
                error = getString(R.string.routines_load_error)
            } finally {
                loading = false
            }
        }
    }

    private fun save(updated: List<Routine>, onSaved: () -> Unit) {
        if (saving || loading || loadFailed) return
        saving = true
        lifecycleScope.launch {
            try {
                store.save(updated)
                routines = updated
                onSaved()
            } catch (exception: IOException) {
                Log.w("RoutinesActivity", "Could not save routines", exception)
                error = getString(R.string.routines_save_error)
            } finally {
                saving = false
            }
        }
    }
}

@Composable
private fun RoutinesRoute(
    routines: List<Routine>, loading: Boolean, saving: Boolean, error: String?, loadFailed: Boolean,
    onRetry: () -> Unit, onDismissError: () -> Unit,
    onSave: (List<Routine>, () -> Unit) -> Unit, onBack: () -> Unit,
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var newRoutineId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var resetting by rememberSaveable { mutableStateOf(false) }
    val selected = routines.find { it.id == selectedId }
    val back = { if (!saving) { if (selectedId != null) selectedId = null else onBack() } }
    val closeEditor = { editing = false; newRoutineId = null }
    BackHandler(enabled = !editing, onBack = back)
    val changeRoutine: (Routine, () -> Unit) -> Unit = { updated, done ->
        onSave(routines.map { if (it.id == updated.id) updated else it }, done)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val editorRoutine = selected ?: newRoutineId?.let { Routine(id = it, name = "") }
        if (editing && editorRoutine != null && !loading && !loadFailed) {
            RoutineEditor(editorRoutine, newRoutineId != null, saving, closeEditor,
                onDelete = if (newRoutineId == null) ({ deleting = true }) else null,
                onSave = { updated ->
                    val next = if (newRoutineId != null) routines + updated
                    else routines.map { if (it.id == updated.id) updated else it }
                    onSave(next) { selectedId = updated.id; closeEditor() }
                })
        } else {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                RoutineTopBar(selected?.name ?: stringResource(R.string.routines_title), !saving, back) {
                    if (selected != null && !loading && !loadFailed) {
                        OutlinedButton(onClick = { editing = true }, enabled = !saving) {
                            Text(stringResource(R.string.routines_edit))
                        }
                    }
                }
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                when {
                    loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    loadFailed -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text(error ?: stringResource(R.string.routines_load_error))
                        Button(onClick = onRetry) { Text(stringResource(R.string.routines_retry)) }
                    }
                    selected == null -> RoutinesList(routines, !saving, { selectedId = it },
                        { newRoutineId = UUID.randomUUID().toString(); editing = true }, Modifier.weight(1f))
                    else -> RoutineDetail(selected, !saving,
                        onToggle = { id -> changeRoutine(selected.copy(steps = selected.steps.map {
                            if (it.id == id) it.copy(completed = !it.completed) else it
                        }), {}) },
                        onEdit = { editing = true },
                        onComplete = { changeRoutine(selected.copy(steps = selected.steps.map { it.copy(completed = true) }), {}) },
                        onReset = { resetting = true }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    if ((deleting || resetting) && selected != null) {
        RoutineConfirmDialog(
            title = stringResource(if (deleting) R.string.routines_delete else R.string.routines_reset),
            message = stringResource(if (deleting) R.string.routines_delete_prompt else R.string.routines_reset_prompt),
            confirmLabel = stringResource(R.string.routines_confirm), enabled = !saving, destructive = deleting,
            onDismiss = { deleting = false; resetting = false },
            onConfirm = {
                if (deleting) onSave(routines.filterNot { it.id == selected.id }) {
                    deleting = false; selectedId = null; closeEditor()
                } else changeRoutine(selected.copy(steps = selected.steps.map { it.copy(completed = false) })) {
                    resetting = false
                }
            },
        )
    }
    if (error != null && !loadFailed) {
        AlertDialog(onDismissRequest = onDismissError,
            title = { RoutineDialogTitle(stringResource(R.string.routines_save_failed)) }, text = { Text(error) },
            confirmButton = { Button(onClick = onDismissError) { Text(stringResource(R.string.routines_ok)) } })
    }
}

@Composable
internal fun RoutinesList(
    routines: List<Routine>, enabled: Boolean, onOpen: (String) -> Unit, onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (routines.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.routines_empty), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)) {
                items(routines, key = { it.id }) { routine ->
                    Surface(onClick = { onOpen(routine.id) }, enabled = enabled,
                        shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(routine.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(stringResource(R.string.routines_progress, routine.completedCount, routine.steps.size) +
                                if (routine.completed) " · " + stringResource(R.string.routines_completed) else "",
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Button(onClick = onCreate, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(stringResource(R.string.routines_create))
        }
    }
}

@Composable
internal fun RoutineDetail(
    routine: Routine, enabled: Boolean, onToggle: (String) -> Unit, onEdit: () -> Unit,
    onComplete: () -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.routines_progress, routine.completedCount, routine.steps.size),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (routine.completed) Text(stringResource(R.string.routines_completed), fontSize = 14.sp,
            color = colorResource(R.color.routines_completed_ink))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)) {
            if (routine.steps.isEmpty()) item {
                Text(stringResource(R.string.routines_no_steps), Modifier.padding(vertical = 24.dp), fontSize = 14.sp)
            }
            itemsIndexed(routine.steps, key = { _, step -> step.id }) { index, step ->
                Surface(shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    RoutineStepRow(step, index + 1, enabled, { onToggle(step.id) })
                }
            }
        }
        if (routine.steps.isEmpty()) {
            Button(onClick = onEdit, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(stringResource(R.string.routines_add_step))
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onReset, enabled = enabled && routine.completedCount > 0,
                    modifier = Modifier.weight(1f)) { Text(stringResource(R.string.routines_reset)) }
                if (!routine.completed) Button(onClick = onComplete, enabled = enabled, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.routines_complete_all))
                }
            }
        }
    }
}

@Composable
private fun RoutineStepRow(
    step: RoutineStep, number: Int, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
) {
    val completedState = stringResource(if (step.completed) R.string.routines_step_done else R.string.routines_step_pending)
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(step.completed, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
        .semantics { stateDescription = completedState }
        .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoutineStepNumber(number, step.completed)
        Text(step.description, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun RoutineStepNumber(number: Int, completed: Boolean, modifier: Modifier = Modifier) {
    // Both dimensions grow together for larger fonts and multi-digit numbers.
    val diameter = with(LocalDensity.current) { (number.toString().length * 8 + 12).sp.toDp() }.coerceAtLeast(24.dp)
    Surface(shape = CircleShape, modifier = modifier.size(diameter),
        color = if (completed) colorResource(R.color.routines_completed_fill) else MaterialTheme.colorScheme.surface,
        border = if (completed) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Box(contentAlignment = Alignment.Center) {
            Text(number.toString(), fontSize = 12.sp, lineHeight = 16.sp,
                color = if (completed) colorResource(R.color.routines_completed_ink) else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Only the current edit draft is saved; the store remains the source of persisted SOPs. */
private val routineDraftSaver = listSaver<Routine, String>(
    save = { routine ->
        listOf(routine.id, routine.name) + routine.steps.flatMap {
            listOf(it.id, it.description, it.completed.toString())
        }
    },
    restore = { values ->
        Routine(values[0], values[1], values.drop(2).chunked(3).map {
            RoutineStep(it[0], it[1], it[2].toBoolean())
        })
    },
)

@Composable
internal fun RoutineEditor(
    routine: Routine, creating: Boolean, saving: Boolean,
    onExit: () -> Unit, onDelete: (() -> Unit)?, onSave: (Routine) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by rememberSaveable(routine.id, stateSaver = routineDraftSaver) { mutableStateOf(routine) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var addedStepId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(addedStepId) {
        val index = draft.steps.indexOfFirst { it.id == addedStepId }
        if (index >= 0) listState.animateScrollToItem(index + 2)
        addedStepId = null
    }
    val valid = draft.name.isNotBlank() && draft.steps.all { it.description.isNotBlank() }
    val exit = { if (!saving) { if (draft != routine) discard = true else onExit() } }
    BackHandler(onBack = exit)
    Column(modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RoutineTopBar(if (creating) stringResource(R.string.routines_create) else routine.name, !saving, exit) {
            if (onDelete != null) Box {
                IconButton(onClick = { menuExpanded = true }, enabled = !saving) {
                    Icon(painterResource(R.drawable.ic_tool_more), stringResource(R.string.routines_options))
                }
                DropdownMenu(expanded = menuExpanded && !saving, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(text = {
                        Text(stringResource(R.string.routines_delete), color = MaterialTheme.colorScheme.error)
                    }, onClick = { menuExpanded = false; onDelete() })
                }
            }
        }
        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 8.dp)) {
            item(key = "name") {
                OutlinedTextField(draft.name, { draft = draft.copy(name = it) },
                    modifier = Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                    label = { Text(stringResource(R.string.routines_name)) })
            }
            item(key = "steps") {
                Text(stringResource(R.string.routines_steps, draft.steps.size), fontSize = 16.sp,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            }
            if (draft.steps.isEmpty()) item(key = "empty") {
                Text(stringResource(R.string.routines_no_steps), fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(draft.steps, key = { _, step -> step.id }) { index, step ->
                RoutineStepEditor(step, index + 1, draft.steps.size, !saving,
                    onDescription = { description ->
                        draft = draft.copy(steps = draft.steps.map {
                            if (it.id == step.id) it.copy(description = description) else it
                        })
                    },
                    onMove = { offset ->
                        val reordered = draft.steps.toMutableList()
                        val source = reordered.indexOfFirst { it.id == step.id }
                        val target = source + offset
                        if (source >= 0 && target in reordered.indices) {
                            val moved = reordered.removeAt(source)
                            reordered.add(target, moved)
                            draft = draft.copy(steps = reordered)
                        }
                    },
                    onRemove = { draft = draft.copy(steps = draft.steps.filterNot { it.id == step.id }) })
            }
        }
        if (!valid) Text(stringResource(R.string.routines_required_hint), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(enabled = !saving, modifier = Modifier.weight(1f), onClick = {
                val step = RoutineStep(description = "")
                draft = draft.copy(steps = draft.steps + step)
                addedStepId = step.id
            }) { Text(stringResource(R.string.routines_add_step)) }
            Button(enabled = !saving && valid, modifier = Modifier.weight(1f), onClick = {
                onSave(draft.copy(name = draft.name.trim(),
                    steps = draft.steps.map { it.copy(description = it.description.trim()) }))
            }) { Text(stringResource(R.string.routines_save)) }
        }
    }
    if (discard) RoutineConfirmDialog(
        title = stringResource(R.string.routines_discard_title),
        message = stringResource(R.string.routines_discard_message),
        confirmLabel = stringResource(R.string.routines_discard),
        enabled = !saving, onDismiss = { discard = false }, onConfirm = { discard = false; onExit() })
}

@Composable
private fun RoutineStepEditor(
    step: RoutineStep, number: Int, total: Int, enabled: Boolean,
    onDescription: (String) -> Unit, onMove: (Int) -> Unit, onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top) {
        RoutineStepNumber(number, false, Modifier.padding(top = 18.dp))
        OutlinedTextField(step.description, onDescription, modifier = Modifier.weight(1f), enabled = enabled,
            label = { Text(stringResource(R.string.routines_step_description)) }, minLines = 1, maxLines = 5)
        Box(Modifier.padding(top = 8.dp)) {
            IconButton(onClick = { expanded = true }, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_tool_more), stringResource(R.string.routines_step_options, number))
            }
            DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.routines_move_up)) }, enabled = number > 1,
                    onClick = { expanded = false; onMove(-1) })
                DropdownMenuItem(text = { Text(stringResource(R.string.routines_move_down)) }, enabled = number < total,
                    onClick = { expanded = false; onMove(1) })
                DropdownMenuItem(text = { Text(stringResource(R.string.routines_remove)) },
                    onClick = { expanded = false; onRemove() })
            }
        }
    }
}

@Composable
private fun RoutineTopBar(title: String, enabled: Boolean, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.routines_back))
        }
        Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        actions()
    }
}

@Composable
private fun RoutineDialogTitle(title: String) {
    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun RoutineConfirmDialog(
    title: String, message: String, confirmLabel: String, enabled: Boolean,
    onDismiss: () -> Unit, onConfirm: () -> Unit, destructive: Boolean = false,
) {
    AlertDialog(onDismissRequest = { if (enabled) onDismiss() },
        title = { RoutineDialogTitle(title) }, text = { Text(message) },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDismiss, enabled = enabled, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.routines_cancel))
                }
                Button(onClick = onConfirm, enabled = enabled, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        contentColor = if (destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary)) {
                    Text(confirmLabel)
                }
            }
        })
}

private fun routinePreviewData(): Routine = Routine(name = "睡前收拾", steps = listOf(
    RoutineStep(description = "收走桌面和地面的垃圾", completed = true),
    RoutineStep(description = "餐具放回厨房", completed = true),
    RoutineStep(description = "散落物品放回原处"),
    RoutineStep(description = "擦一下桌面"),
    RoutineStep(description = "垃圾袋放到门口"),
))

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun RoutinesListPreview() {
    ToolboxTheme { Surface(color = MaterialTheme.colorScheme.background) {
        RoutinesList(listOf(routinePreviewData(), Routine(name = "周末卫生")), true, {}, {}, Modifier.fillMaxSize().padding(16.dp))
    } }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun RoutinesEmptyPreview() {
    ToolboxTheme { RoutinesList(emptyList(), true, {}, {}, Modifier.fillMaxSize().padding(16.dp)) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun RoutineDetailPreview() {
    ToolboxTheme { RoutineDetail(routinePreviewData(), true, {}, {}, {}, {},
        Modifier.fillMaxSize().padding(16.dp)) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640, fontScale = 1.3f)
@Composable
private fun RoutineCompletedPreview() {
    val routine = routinePreviewData().let { it.copy(steps = it.steps.map { step -> step.copy(completed = true) }) }
    ToolboxTheme { RoutineDetail(routine, true, {}, {}, {}, {},
        Modifier.fillMaxSize().padding(16.dp)) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun RoutineEditorPreview() {
    ToolboxTheme { Surface(color = MaterialTheme.colorScheme.background) {
        RoutineEditor(routinePreviewData(), false, false, {}, {}, {}, Modifier.fillMaxSize())
    } }
}

@Preview(showBackground = true, widthDp = 320, heightDp = 640, fontScale = 1.5f)
@Composable
private fun RoutineEditorLargeFontPreview() {
    ToolboxTheme { Surface(color = MaterialTheme.colorScheme.background) {
        RoutineEditor(routinePreviewData(), false, false, {}, {}, {}, Modifier.fillMaxSize())
    } }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun RoutineCreatePreview() {
    ToolboxTheme { Surface(color = MaterialTheme.colorScheme.background) {
        RoutineEditor(Routine(name = ""), true, false, {}, null, {}, Modifier.fillMaxSize())
    } }
}
