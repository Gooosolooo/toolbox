package com.example.floatingclock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogEditor(food: CatalogFood?, recipe: CatalogRecipe?, id: String, recipeMode: Boolean,
    tags: List<String>, enabled: Boolean, onBack: () -> Unit, onSaveFood: (CatalogFood) -> Unit,
    onSaveRecipe: (CatalogRecipe) -> Unit, onDelete: (() -> Unit)?) {
    var name by rememberSaveable { mutableStateOf(food?.name ?: recipe?.name ?: "") }
    var note by rememberSaveable { mutableStateOf(recipe?.note ?: "") }
    var grams by rememberSaveable { mutableStateOf(food?.grams?.let(::foodDecimal) ?: "") }
    var protein by rememberSaveable { mutableStateOf(food?.protein?.let(::foodDecimal) ?: "") }
    var fat by rememberSaveable { mutableStateOf(food?.fat?.let(::foodDecimal) ?: "") }
    var carbs by rememberSaveable { mutableStateOf(food?.carbs?.let(::foodDecimal) ?: "") }
    var kcal by rememberSaveable { mutableStateOf(food?.kcal?.let(::foodDecimal) ?: "") }
    var fibre by rememberSaveable { mutableStateOf(food?.fibre?.let(::foodDecimal) ?: "") }
    var portion by rememberSaveable { mutableStateOf(food?.portion ?: "") }
    var tag by rememberSaveable { mutableStateOf(food?.tag ?: "") }
    var tagPicker by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val original = listOf(food?.name ?: recipe?.name ?: "", recipe?.note ?: "", food?.grams?.let(::foodDecimal) ?: "",
        food?.protein?.let(::foodDecimal) ?: "", food?.fat?.let(::foodDecimal) ?: "", food?.carbs?.let(::foodDecimal) ?: "",
        food?.kcal?.let(::foodDecimal) ?: "", food?.portion ?: "", food?.tag ?: "", food?.fibre?.let(::foodDecimal) ?: "")
    val dirty = listOf(name, note, grams, protein, fat, carbs, kcal, portion, tag, fibre) != original
    val back = { if (enabled) { if (dirty) discarding = true else onBack() } }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize()) {
        ToolboxTopBar(if (recipeMode) "菜谱" else "食品", back, enabled = enabled)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { if (it.length <= MAX_CATALOG_NAME) name = it }, Modifier.fillMaxWidth(),
                label = { Text(if (recipeMode) "菜谱名称" else "食品名称") }, singleLine = true, enabled = enabled)
            if (recipeMode) {
                OutlinedTextField(note, { if (it.length <= MAX_RECIPE_NOTE) note = it }, Modifier.fillMaxWidth(),
                    label = { Text("备注") }, minLines = 8, enabled = enabled,
                    supportingText = { Text("${note.length} / $MAX_RECIPE_NOTE") })
            } else {
                Text("以下营养量都对应这一份食品。P 表示总蛋白质。", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                CatalogNumberField("分量（g）", grams, { grams = it }, enabled)
                OutlinedTextField(portion, { if (it.length <= MAX_CATALOG_NAME) portion = it }, Modifier.fillMaxWidth(),
                    label = { Text("常见份量说明（选填，如一碗、一个）") }, enabled = enabled, singleLine = true)
                CatalogNumberField("P · 总蛋白质（g）", protein, { protein = it }, enabled)
                CatalogNumberField("F · 脂肪（g）", fat, { fat = it }, enabled)
                CatalogNumberField("C · 碳水（g）", carbs, { carbs = it }, enabled)
                CatalogNumberField("fibre · 膳食纤维（g，选填）", fibre, { fibre = it }, enabled)
                CatalogNumberField("热量（kcal，选填）", kcal, { kcal = it }, enabled)
                Text("热量留空时按 P×4＋C×4＋F×9 估算。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                DietOutlinedButton(onClick = { tagPicker = true }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                    Text("tag：${tag.ifEmpty { "未分类" }}")
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            DietButton(onClick = {
                try {
                    val normalized = catalogName(name)
                    if (recipeMode) onSaveRecipe(CatalogRecipe(id, normalized, note))
                    else {
                        val weight = foodNumber(grams)
                        require(weight > 0) { "分量必须大于 0" }
                        onSaveFood(CatalogFood(id, normalized, weight, foodNumber(protein, "P"),
                            foodNumber(fat, "F"), foodNumber(carbs, "C"), tag,
                            kcal.takeIf { it.isNotBlank() }?.let { foodNumber(it, "kcal", "kcal") }, portion.trim(),
                            fibre.takeIf { it.isNotBlank() }?.let { foodNumber(it, "fibre") }))
                    }
                } catch (exception: IllegalArgumentException) { error = exception.message }
            }, enabled = enabled && name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("保存") }
            if (onDelete != null) DietDialogAction({ deleting = true }, Modifier.fillMaxWidth(), enabled, destructive = true) {
                Text(if (recipeMode) "删除菜谱" else "删除食品")
            }
        }
    }
    if (tagPicker) ToolboxDialog(onDismissRequest = { tagPicker = false }, title = { Text("选择一个 tag") },
        text = {
            Column {
                FoodTagChoices(tags, tag, false, { tag = it.orEmpty(); tagPicker = false }, enabled)
                Text("可在食品库的“管理 tag”中添加或修改。", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { DietDialogDismiss({ tagPicker = false }) { Text("取消") } })
    if (deleting) CatalogConfirm("确认删除", "删除后无法撤销。", "删除", enabled, true,
        { deleting = false }, { onDelete?.invoke() })
    if (discarding) CatalogConfirm("放弃修改？", "尚未保存的内容将被丢弃。", "放弃修改", enabled, false,
        { discarding = false }, onBack)
}

@Composable
private fun CatalogNumberField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(value, { if (it.length <= 24) onChange(it) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable
internal fun CatalogConfirm(title: String, message: String, action: String, enabled: Boolean,
    destructive: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    ToolboxDialog(onDismissRequest = { if (enabled) onDismiss() }, title = { Text(title) },
        text = { Text(message) }, confirmButton = {
            DietDialogAction(onConfirm, enabled = enabled, destructive = destructive) { Text(action) }
        }, dismissButton = { DietDialogDismiss({ if (enabled) onDismiss() }) { Text("取消") } })
}

@Preview(showBackground = true, widthDp = 320, heightDp = 640, fontScale = 1.6f)
@Composable
private fun RecipeEditorPreview() {
    DietTheme { CatalogEditor(null, CatalogRecipe(name = "番茄炒蛋", note = "先炒鸡蛋，再炒番茄。"), "preview",
        true, emptyList(), true, {}, {}, {}, {}) }
}
