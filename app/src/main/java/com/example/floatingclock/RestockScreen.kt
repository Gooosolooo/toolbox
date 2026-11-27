package com.example.floatingclock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

@Composable
internal fun RestockScreen(
    lists: List<RestockList>,
    today: LocalDate,
    onAction: (RestockAction) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFocus: (String, String, Int, Boolean) -> Unit = { _, _, _, _ -> },
    activeSession: ShoppingSession? = null,
    requestedId: String? = null,
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var addingProduct by rememberSaveable { mutableStateOf(false) }
    var deleteList by rememberSaveable { mutableStateOf(false) }
    var removeProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingList by rememberSaveable { mutableStateOf(false) }
    val selected = lists.find { it.id == selectedId }
    var minutes by rememberSaveable(selectedId) { mutableStateOf("15") }
    val duration = minutes.toIntOrNull()?.takeIf { it in 1..120 }
    val timing = selected != null && activeSession?.itemId == selected.id
    LaunchedEffect(requestedId) {
        if (requestedId != null) selectedId = requestedId
    }
    BackHandler(enabled && selected != null) { selectedId = null }

    Column(modifier.fillMaxSize().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selected == null) {
            OutlinedButton(onClick = { creating = true }, enabled = enabled) {
                Text(stringResource(R.string.restock_create))
            }
            if (lists.isEmpty()) {
                Text(stringResource(R.string.restock_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lists, key = RestockList::id) { list ->
                    Surface(shape = MaterialTheme.shapes.medium, onClick = { selectedId = list.id }) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(list.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.restock_days, list.durationDays))
                            }
                            Text(restockStatus(list, today), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (list.active) Text(stringResource(
                                R.string.restock_progress, list.products.count(RestockProduct::bought), list.products.size,
                            ))
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { selectedId = null }) {
                                Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.restock_back))
                            }
                            Text(selected.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.restock_days, selected.durationDays))
                            IconButton(enabled = enabled, onClick = { editingList = true }) {
                                Icon(painterResource(R.drawable.ic_tool_more), stringResource(R.string.restock_edit))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(restockStatus(selected, today), Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (selected.active) OutlinedButton(
                                enabled = enabled && (timing || duration != null),
                                onClick = { onFocus(selected.id, selected.name, duration ?: 15, true) },
                            ) { Text(stringResource(R.string.restock_query)) }
                        }
                        if (selected.active) {
                            Text(stringResource(
                                R.string.restock_progress, selected.products.count(RestockProduct::bought), selected.products.size,
                            ))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = enabled, onClick = { addingProduct = true }) {
                                Text(stringResource(R.string.restock_add_product))
                            }
                            if (!selected.active) Button(
                                enabled = enabled && selected.products.isNotEmpty(),
                                onClick = { onAction(RestockAction.Start(selected.id)) },
                            ) {
                                Text(stringResource(if (selected.startedOn == null) R.string.restock_start else R.string.restock_restart))
                            }
                        }
                        if (selected.products.isEmpty()) Text(stringResource(R.string.restock_no_products))
                    }
                }
                items(selected.products, key = RestockProduct::id) { product ->
                    var expanded by rememberSaveable(product.id) { mutableStateOf(false) }
                    var note by rememberSaveable(product.id) { mutableStateOf(product.note) }
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 54.dp)
                                    .combinedClickable(
                                        enabled = enabled,
                                        role = Role.Button,
                                        onLongClickLabel = stringResource(R.string.shopping_rename),
                                        onLongClick = { renameProductId = product.id },
                                        onClick = { expanded = !expanded },
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = product.bought, enabled = enabled && selected.active,
                                    onCheckedChange = { onAction(RestockAction.SetBought(selected.id, product.id, it)) },
                                )
                                Text(product.name, Modifier.weight(1f).padding(horizontal = 8.dp))
                                TextButton(enabled = enabled, onClick = { removeProductId = product.id }) {
                                    Text(stringResource(R.string.restock_remove))
                                }
                            }
                            if (expanded) OutlinedTextField(
                                note,
                                { value ->
                                    note = value.take(4_000)
                                    onAction(RestockAction.SetProductNote(selected.id, product.id, note))
                                },
                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                label = { Text(stringResource(R.string.restock_product_note)) },
                                minLines = 2, maxLines = 4, enabled = enabled,
                            )
                        }
                    }
                }
                item(key = "delete") {
                    TextButton(enabled = enabled, onClick = { deleteList = true }) {
                        Text(stringResource(R.string.restock_delete))
                    }
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selected.active) OutlinedTextField(
                    minutes, { minutes = it.filter(Char::isDigit).take(3) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled && !timing, label = { Text(stringResource(R.string.shopping_duration)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = duration == null,
                )
                val seconds = selected.records.sumOf { it.seconds }
                Text(stringResource(R.string.shopping_total,
                    stringResource(R.string.shopping_time_minutes_seconds, seconds / 60, seconds % 60)))
            }
        }
    }
    if (editingList && selected != null) RestockEditorDialog(
        creatingList = true,
        initialName = selected.name,
        initialDays = selected.durationDays.toString(),
        title = R.string.restock_edit,
        onDismiss = { editingList = false },
        onSave = { name, days ->
            onAction(RestockAction.Edit(selected.id, name, days))
            editingList = false
        },
    )
    val renaming = selected?.products?.find { it.id == renameProductId }
    if (renaming != null) {
        var name by rememberSaveable(renaming.id) { mutableStateOf(renaming.name) }
        AlertDialog(
            onDismissRequest = { renameProductId = null },
            title = { Text(stringResource(R.string.shopping_rename)) },
            text = {
                OutlinedTextField(name, { name = it.take(120) }, singleLine = true,
                    label = { Text(stringResource(R.string.shopping_name)) })
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    onAction(RestockAction.RenameProduct(selected.id, renaming.id, name))
                    renameProductId = null
                }) { Text(stringResource(R.string.shopping_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameProductId = null }) { Text(stringResource(R.string.shopping_cancel)) }
            },
        )
    }
    if (creating) RestockEditorDialog(
        creatingList = true,
        onDismiss = { creating = false },
        onSave = { name, days ->
            onAction(RestockAction.Create(name, days))
            creating = false
        },
    )
    if (addingProduct && selected != null) RestockEditorDialog(
        creatingList = false,
        onDismiss = { addingProduct = false },
        onSave = { name, _ ->
            onAction(RestockAction.AddProduct(selected.id, name))
            addingProduct = false
        },
    )
    if (deleteList && selected != null) AlertDialog(
        onDismissRequest = { deleteList = false },
        title = { Text(stringResource(R.string.restock_delete_confirm, selected.name)) },
        confirmButton = {
            TextButton(onClick = {
                onAction(RestockAction.Delete(selected.id))
                deleteList = false
            }) { Text(stringResource(R.string.shopping_delete)) }
        },
        dismissButton = {
            TextButton(onClick = { deleteList = false }) { Text(stringResource(R.string.shopping_cancel)) }
        },
    )
    val removing = selected?.products?.find { it.id == removeProductId }
    if (removing != null) AlertDialog(
        onDismissRequest = { removeProductId = null },
        title = { Text(stringResource(R.string.restock_remove_confirm, removing.name)) },
        confirmButton = {
            TextButton(onClick = {
                onAction(RestockAction.RemoveProduct(selected.id, removing.id))
                removeProductId = null
            }) { Text(stringResource(R.string.restock_remove)) }
        },
        dismissButton = {
            TextButton(onClick = { removeProductId = null }) { Text(stringResource(R.string.shopping_cancel)) }
        },
    )
}

@Composable
private fun restockStatus(list: RestockList, today: LocalDate): String {
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val deadline = list.deadline
    return when {
        list.finishedOn != null -> stringResource(R.string.restock_finished, list.finishedOn.format(dateFormat))
        deadline == null -> stringResource(R.string.restock_not_started)
        today.isAfter(deadline) -> stringResource(R.string.restock_overdue, ChronoUnit.DAYS.between(deadline, today))
        today == deadline -> stringResource(R.string.restock_due_today)
        else -> stringResource(R.string.restock_deadline, deadline.format(dateFormat))
    }
}

@Composable
private fun RestockEditorDialog(
    creatingList: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
    initialName: String = "",
    initialDays: String = "",
    title: Int = if (creatingList) R.string.restock_create else R.string.restock_add_product,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var duration by rememberSaveable { mutableStateOf(initialDays) }
    val days = duration.toIntOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    name, { name = it.take(120) }, singleLine = true,
                    label = { Text(stringResource(if (creatingList) R.string.restock_name else R.string.shopping_name)) },
                )
                if (creatingList) OutlinedTextField(
                    duration, { duration = it.filter(Char::isDigit).take(9) }, singleLine = true,
                    label = { Text(stringResource(R.string.restock_duration)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = duration.isNotEmpty() && days == null,
                    supportingText = {
                        val hint = if (initialDays.isNotEmpty()) {
                            R.string.restock_edit_duration_hint
                        } else R.string.restock_duration_hint
                        Text(stringResource(hint))
                    },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (!creatingList || days != null),
                onClick = { onSave(name.trim(), days ?: 1) }) {
                Text(stringResource(R.string.shopping_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.shopping_cancel)) } },
    )
}

@Preview(showBackground = true, widthDp = 390, locale = "zh")
@Composable
private fun RestockOverviewPreview() {
    val today = LocalDate.of(2026, 11, 18)
    val examples = listOf(
        RestockList(
            name = "食品", durationDays = 5,
            products = listOf(RestockProduct(name = "牛奶", bought = true), RestockProduct(name = "鸡蛋")),
            startedOn = today, deadline = today.plusDays(5),
        ),
        RestockList(name = "日用品", durationDays = 10),
        RestockList(name = "零食", durationDays = 3, startedOn = today.minusDays(5), deadline = today.minusDays(2)),
    )
    ToolboxTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            RestockScreen(examples, today, {}, Modifier.padding(16.dp))
        }
    }
}

@Preview(showBackground = true, widthDp = 390, locale = "zh")
@Composable
private fun RestockEmptyPreview() {
    ToolboxTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            RestockScreen(emptyList(), LocalDate.of(2026, 11, 18), {}, Modifier.padding(16.dp))
        }
    }
}

