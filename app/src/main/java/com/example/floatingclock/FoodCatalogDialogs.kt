@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.floatingclock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview

@Composable
internal fun FoodImportDialog(catalog: FoodCatalog, enabled: Boolean, onDismiss: () -> Unit,
    initialFormMode: Boolean = false, onImport: (List<CatalogFood>) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var formMode by rememberSaveable { mutableStateOf(initialFormMode) }
    var name by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fibre by rememberSaveable { mutableStateOf("") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var energyUnit by rememberSaveable { mutableStateOf("kJ") }
    var energyUnitMenu by remember { mutableStateOf(false) }
    var tag by rememberSaveable { mutableStateOf("") }
    var previewing by rememberSaveable { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val fields = listOf(name, grams, protein, fat, carbs, tag, kcal, fibre)
    val formFields = listOf(name, grams, protein, fat, carbs, tag,
        if (kcal.isBlank()) "" else "$energyUnit $kcal", fibre)
    val input = if (formMode) formFields.joinToString("|") else text
    val ready = if (formMode) listOf(name, grams, protein, fat, carbs).all { it.isNotBlank() } else text.isNotBlank()
    val preview = remember(input, previewing) { if (previewing) FoodCatalogImport.parse(input) else null }
    val close = { if (enabled) { if (text.isNotBlank() || fields.any { it.isNotBlank() }) discarding = true else onDismiss() } }
    ToolboxDialog(onDismissRequest = close, title = { Text(if (previewing) "确认导入" else "导入食品") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(if (formMode && !previewing) 6.dp else 12.dp)) {
                if (preview == null) {
                    DietPageSelector(listOf("粘贴文本", "分栏输入"), if (formMode) 1 else 0, enabled) {
                        formMode = it == 1
                    }
                    if (formMode) {
                        CompactImportField("食品名称", name, enabled) {
                            if (it.length <= MAX_CATALOG_NAME) name = it
                        }
                        ToolboxActionPair(first = { modifier ->
                            ImportDecimalField("分量（g）", grams, enabled, modifier) { grams = it }
                        }, second = { modifier ->
                            ImportDecimalField("热量", kcal, enabled, modifier, trailingContent = {
                                Box {
                                    TextButton(onClick = { energyUnitMenu = true }, enabled = enabled) {
                                        Text("$energyUnit ▾")
                                    }
                                    DropdownMenu(expanded = energyUnitMenu, onDismissRequest = { energyUnitMenu = false }) {
                                        listOf("kJ", "kcal").forEach { unit ->
                                            DropdownMenuItem(text = { Text(unit) }, onClick = {
                                                energyUnit = unit
                                                energyUnitMenu = false
                                            })
                                        }
                                    }
                                }
                            }) { kcal = it }
                        })
                        ToolboxActionPair(first = { modifier ->
                            ImportDecimalField("P（g）", protein, enabled, modifier) { protein = it }
                        }, second = { modifier ->
                            ImportDecimalField("F（g）", fat, enabled, modifier) { fat = it }
                        })
                        ToolboxActionPair(first = { modifier ->
                            ImportDecimalField("C（g）", carbs, enabled, modifier) { carbs = it }
                        }, second = { modifier ->
                            ImportDecimalField("fibre（g）", fibre, enabled, modifier) { fibre = it }
                        })
                        Text("热量和 fibre 可留空", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("选择一个 tag", style = MaterialTheme.typography.bodyMedium)
                        FoodTagChoices(catalog.tags, tag, false, { tag = it.orEmpty() }, enabled)
                    } else {
                        Text("每行一种食品，营养量对应这一份：")
                        Text("食物名称|分量g|P 30g|F 10g|C 30g|tag|kcal 330|fibre 2.50g", style = MaterialTheme.typography.bodySmall)
                        Text("前五列必填；tag 和热量可省略。只填热量时，tag 一栏留空。热量留空则估算。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(text, { if (it.length <= MAX_IMPORT_TEXT) text = it }, Modifier.fillMaxWidth(),
                            label = { Text("粘贴食品数据") }, minLines = 6, maxLines = 12, enabled = enabled,
                            supportingText = { Text("${text.length} / $MAX_IMPORT_TEXT 字符") })
                        Text("fibre 可在最后一列选填；中间省略的列保留 |。", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    val existingKeys = catalog.foods.map { it.key }.toSet()
                    val updates = preview.foods.count { it.key in existingKeys }
                    val newTags = preview.foods.map { it.tag }.filter { it.isNotEmpty() && it !in catalog.tags }.distinct()
                    Text("新增 ${preview.foods.size - updates} 项，更新 $updates 项，错误 ${preview.errors.size} 行。")
                    Text("同名且同分量的食品会更新营养数据和 tag，保留原有份量说明。", style = MaterialTheme.typography.bodySmall)
                    if (newTags.isNotEmpty()) Text("将创建 tag：${newTags.joinToString("、")}")
                    preview.errors.take(30).forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (preview.errors.size > 30) Text("先显示前 30 个错误，请修正后重新预览。")
                    if (preview.errors.isNotEmpty()) Text("请返回修正错误后再导入，当前尚未保存。")
                    preview.foods.take(30).forEach { food ->
                        Text("${if (food.key in existingKeys) "更新" else "新增"} · ${food.name} · ${foodDecimal(food.grams)} g\n" +
                            "P ${foodDecimal(food.protein)} / F ${foodDecimal(food.fat)} / C ${foodDecimal(food.carbs)} g · ${food.tag.ifEmpty { "未分类" }}\n" +
                            "${foodDecimal(food.energy)} kcal${if (food.kcal == null) "（估算）" else ""}",
                            style = MaterialTheme.typography.bodyMedium)
                        food.fibre?.let { Text("fibre ${foodDecimal(it)} g", style = MaterialTheme.typography.bodySmall) }
                    }
                    if (preview.foods.size > 30) Text("预览前 30 项；确认后将导入全部 ${preview.foods.size} 项。")
                }
            }
        },
        confirmButton = {
            DietDialogAction(onClick = { if (preview == null) previewing = true else onImport(preview.foods) },
                enabled = enabled && ready && (preview == null || (preview.errors.isEmpty() && preview.foods.isNotEmpty()))) {
                Text(if (preview == null) "预览" else "确认导入")
            }
        }, dismissButton = {
            DietDialogDismiss({ if (enabled) { if (previewing) previewing = false else close() } }) {
                Text(if (previewing) "返回修改" else "取消")
            }
        })
    if (discarding) CatalogConfirm("放弃导入？", "输入的数据尚未保存。", "放弃", enabled, false,
        { discarding = false }, onDismiss)
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 320, heightDp = 900, fontScale = 1.6f)
@Composable
private fun FoodImportFormPreview() {
    DietTheme {
        FoodImportDialog(FoodCatalog(tags = listOf("动物蛋白", "膳食纤维")), true, {}, initialFormMode = true) {}
    }
}

@Composable
private fun ImportDecimalField(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    CompactImportField(label, value, enabled, modifier, KeyboardType.Decimal, trailingContent) { next ->
        if (next.length <= 12 && next.matches(Regex("[0-9]*(\\.[0-9]{0,2})?"))) {
            onChange(if (next.startsWith('.')) "0$next" else next)
        }
    }
}

/** 去掉浮动标签和默认大内边距，同时保留边框、焦点和至少 48 dp 的触摸区域。 */
@Composable
private fun CompactImportField(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingContent: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = true,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = label },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = innerTextField,
                enabled = enabled,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = interaction,
                placeholder = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                trailingIcon = trailingContent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = enabled,
                        isError = false,
                        interactionSource = interaction,
                        shape = MaterialTheme.shapes.small,
                    )
                },
            )
        },
    )
}

@Composable
internal fun FoodTagsDialog(catalog: FoodCatalog, enabled: Boolean, onDismiss: () -> Unit,
    onChange: ((FoodCatalog) -> FoodCatalog, () -> Unit) -> Unit) {
    var stage by rememberSaveable { mutableStateOf("list") }
    var source by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val reset = { stage = "list"; source = ""; name = ""; error = null }
    val close = { if (enabled) onDismiss() }
    val title = when (stage) { "new" -> "添加 tag"; "edit" -> "编辑 tag"; "delete" -> "删除或迁移 tag"; else -> "管理 tag" }
    ToolboxDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (stage) {
                "list" -> {
                    Text("每种食品只选一个 tag。点击 tag 可以改名、删除或迁移。")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        catalog.tags.forEachIndexed { index, tag ->
                            FoodTagChip(index, "$tag · ${catalog.foods.count { it.tag == tag }} 项", false, enabled) {
                                source = tag; name = tag; stage = "edit"
                            }
                        }
                    }
                    Text("未分类 · ${catalog.foods.count { it.tag.isEmpty() }} 项（系统保留）", style = MaterialTheme.typography.bodySmall)
                    DietOutlinedButton(onClick = { stage = "new"; name = "" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("添加 tag") }
                }
                "new", "edit" -> {
                    OutlinedTextField(name, { if (it.length <= MAX_CATALOG_NAME) name = it; error = null },
                        Modifier.fillMaxWidth(), label = { Text("tag 名称") }, singleLine = true, enabled = enabled)
                    if (stage == "edit") {
                        Text("改名会同步更新关联食品。", style = MaterialTheme.typography.bodySmall)
                        DietDialogAction({ destination = ""; stage = "delete" }, Modifier.fillMaxWidth(), enabled, true) { Text("删除或迁移") }
                    }
                }
                "delete" -> {
                    Text("“$source”关联 ${catalog.foods.count { it.tag == source }} 项食品。食品会保留，移到所选 tag 后删除原 tag。")
                    FoodTagChoices(catalog.tags, destination, false, { destination = it.orEmpty() }, enabled, excludedTag = source)
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        DietDialogAction(onClick = {
            try {
                when (stage) {
                    "list" -> close()
                    "delete" -> onChange({ it.removeTag(source, destination) }, reset)
                    else -> {
                        val target = catalogTag(name)
                        require(target.isNotEmpty()) { "请填写 tag 名称；未分类为系统保留名称" }
                        if (stage == "new") onChange({ current ->
                            require(target !in current.tags) { "已存在同名 tag" }
                            current.copy(tags = current.tags + target)
                        }, reset)
                        else onChange({ it.renameTag(source, target) }, reset)
                    }
                }
            } catch (exception: IllegalArgumentException) { error = exception.message }
        }, enabled = enabled, destructive = stage == "delete") {
            Text(when (stage) { "list" -> "关闭"; "delete" -> if (destination.isEmpty()) "转为未分类并删除" else "迁移并删除"; else -> "保存" })
        }
    }, dismissButton = if (stage == "list") null else ({ DietDialogDismiss({ if (enabled) reset() }) { Text("返回") } }))
}
