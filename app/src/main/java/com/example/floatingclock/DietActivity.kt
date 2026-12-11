@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.example.floatingclock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import java.util.UUID
import kotlinx.coroutines.launch

class DietActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        val model = ViewModelProvider(this)[DietViewModel::class.java]
        setContent { DietTheme { DietRoute(model, ::finish) } }
    }
}

@Composable
private fun DietRoute(model: DietViewModel, onBack: () -> Unit) {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    var recipeTab by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var tagsOpen by rememberSaveable { mutableStateOf(false) }
    var foodSearch by rememberSaveable { mutableStateOf("") }
    var recipeSearch by rememberSaveable { mutableStateOf("") }
    val foodListState = rememberLazyListState()
    val recipeListState = rememberLazyListState()
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    val catalog = model.catalog
    val enabled = !model.loading && !model.saving && !model.loadFailed
    BackHandler(enabled = model.saving) { /* Finish the atomic write before leaving this screen. */ }
    LaunchedEffect(catalog.tags) { if (tag != null && tag != "" && tag !in catalog.tags) tag = null }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (editingId == null) {
                ToolboxTopBar("饮食", onBack, enabled = !model.saving)
            }
            if (model.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                model.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                model.loadFailed -> ToolboxStatusCard(model.error ?: "读取失败", true) {
                    DietOutlinedButton(onClick = model::load) { Text("重试") }
                }
                editingId != null -> key(editingId, recipeTab) {
                    val food = catalog.foods.find { it.id == editingId }
                    val recipe = catalog.recipes.find { it.id == editingId }
                    CatalogEditor(food, recipe, editingId!!, recipeTab, catalog.tags, !model.saving,
                        onBack = { editingId = null },
                        onSaveFood = { updated ->
                            model.change({ current ->
                                require(current.foods.none { it.id != updated.id && it.key == updated.key }) {
                                    "已存在同名同分量的食品，请编辑原条目"
                                }
                                current.copy(foods = if (current.foods.any { it.id == updated.id }) {
                                    current.foods.map { if (it.id == updated.id) updated else it }
                                } else current.foods + updated)
                            }, { editingId = null })
                        },
                        onSaveRecipe = { updated ->
                            model.change({ current -> current.copy(recipes =
                                if (current.recipes.any { it.id == updated.id }) current.recipes.map { if (it.id == updated.id) updated else it }
                                else current.recipes + updated) }, { editingId = null })
                        },
                        onDelete = if (food != null || recipe != null) ({
                            val id = editingId
                            model.change({ it.copy(foods = it.foods.filterNot { item -> !recipeTab && item.id == id },
                                recipes = it.recipes.filterNot { item -> recipeTab && item.id == id }) }, { editingId = null })
                        }) else null)
                }
                else -> {
                    DietPageSelector(listOf("食品库", "菜谱"), pager.currentPage, enabled) { page ->
                        scope.launch { pager.animateScrollToPage(page) }
                    }
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f), userScrollEnabled = enabled) { page ->
                        val recipes = page == 1
                        val search = if (recipes) recipeSearch else foodSearch
                        val openEditor: (String) -> Unit = { id ->
                            recipeTab = recipes
                            editingId = id
                        }
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = search,
                                onValueChange = {
                                    if (recipes) {
                                        recipeSearch = it
                                    } else {
                                        foodSearch = it
                                    }
                                },
                                placeholder = { Text(if (recipes) "搜索菜谱名称或备注" else "搜索食品名称") },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = if (recipes) "搜索菜谱名称或备注" else "搜索食品名称"
                                },
                                singleLine = true,
                                enabled = enabled,
                            )
                            if (!recipes) {
                                ToolboxActionPair(first = { modifier ->
                                    DietButton({ importOpen = true }, modifier, enabled) { Text("导入食品") }
                                }, second = { modifier ->
                                    DietOutlinedButton({ tagsOpen = true }, modifier, enabled) { Text("管理 tag") }
                                })
                            }
                            if (recipes) {
                                DietButton(
                                    onClick = { openEditor(UUID.randomUUID().toString()) },
                                    enabled = enabled,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text("添加菜谱")
                                }
                            }
                            CatalogList(catalog, recipes, search, tag, { tag = it }, openEditor, Modifier.weight(1f),
                                state = if (recipes) recipeListState else foodListState)
                        }
                    }
                }
            }
        }
    }
    if (importOpen) FoodImportDialog(catalog, !model.saving, { importOpen = false }) { foods ->
        model.change({ it.merge(foods) }, { importOpen = false })
    }
    if (tagsOpen) FoodTagsDialog(catalog, !model.saving, { tagsOpen = false }, model::change)
    if (model.error != null && !model.loadFailed) {
        ToolboxDialog(onDismissRequest = model::dismissError, title = { Text("未能保存") },
            text = { Text(model.error!!) }, confirmButton = {
                DietDialogAction(model::dismissError) { Text("返回修改") }
            })
    }
}

@Composable
private fun CatalogList(catalog: FoodCatalog, recipes: Boolean, query: String, selectedTag: String?,
    onTag: (String?) -> Unit, onEdit: (String) -> Unit, modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState()) {
    val foods = catalog.foods.filter { it.name.contains(query.trim(), true) && (selectedTag == null || it.tag == selectedTag) }
    val recipeItems = catalog.recipes.filter { it.name.contains(query.trim(), true) || it.note.contains(query.trim(), true) }
    LazyColumn(modifier, state = state, contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!recipes) {
            item {
                FoodTagChoices(catalog.tags, selectedTag, true, onTag)
            }
            if (foods.isEmpty()) item { ToolboxStatusCard(if (catalog.foods.isEmpty()) "还没有食品，点击“导入食品”录入。" else "没有符合条件的食品。") }
            items(foods, key = { it.id }) { food ->
                FoodCatalogCard(food, catalog.tags.indexOf(food.tag)) { onEdit(food.id) }
            }
        } else {
            if (recipeItems.isEmpty()) item { ToolboxStatusCard(if (catalog.recipes.isEmpty()) "还没有菜谱，添加名称和备注即可。" else "没有符合条件的菜谱。") }
            items(recipeItems, key = { it.id }) { recipe ->
                Surface(onClick = { onEdit(recipe.id) }, shape = MaterialTheme.shapes.medium, border = toolboxCardBorder()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(recipe.name, style = MaterialTheme.typography.titleMedium)
                        Text(recipe.note.ifBlank { "点击添加备注" }, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodCatalogCard(food: CatalogFood, tagIndex: Int, onClick: () -> Unit) {
    val tagColors = if (tagIndex < 0) neutralFoodTag else foodTagPalette[tagIndex % foodTagPalette.size]
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        border = toolboxCardBorder(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = buildAnnotatedString {
                        append(food.name)
                        withStyle(MaterialTheme.typography.bodySmall.toSpanStyle().copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )) {
                            append("  ${foodDecimal(food.grams)} g｜${foodDecimal(food.energy)} kcal")
                            if (food.portion.isNotBlank()) append(" · ${food.portion}")
                        }
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Surface(
                    modifier = Modifier.widthIn(max = 100.dp),
                    color = tagColors.background,
                    contentColor = tagColors.content,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(food.tag.ifEmpty { "未分类" }, Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            FoodNutritionChart(food)
        }
    }
}

private data class FoodNutrient(
    val name: String,
    val grams: Double,
    val energy: Double,
    val barColor: Color,
    val textColor: Color,
)

@Composable
private fun FoodNutritionChart(food: CatalogFood) {
    val nutrients = listOf(
        FoodNutrient("蛋白质", food.protein, food.protein * 4, Color(0xFFF0B500), Color(0xFF886000)),
        FoodNutrient("脂肪", food.fat, food.fat * 9, Color(0xFFFA8A80), Color(0xFFA34B43)),
        FoodNutrient("碳水", food.carbs, food.carbs * 4, Color(0xFFCA96EF), Color(0xFF7950A0)),
    )
    val totalEnergy = nutrients.sumOf { it.energy }
    Text(
        text = buildAnnotatedString {
            nutrients.forEachIndexed { index, nutrient ->
                if (index > 0) append("｜")
                withStyle(SpanStyle(color = nutrient.textColor)) {
                    append("${nutrient.name} ${foodDecimal(nutrient.grams)} g")
                }
            }
            append("｜")
            withStyle(SpanStyle(color = fibreTextColor)) {
                append("膳食纤维 ${foodDecimal(food.fibre ?: 0.0)} g")
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (totalEnergy > 0) {
        Row(
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).semantics {
                contentDescription = "蛋白质、脂肪、碳水的供能比例"
            },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            nutrients.filter { it.energy > 0 }.forEach { nutrient ->
                Box(Modifier.weight((nutrient.energy / totalEnergy).toFloat()).height(8.dp)
                    .clip(RoundedCornerShape(4.dp)).background(nutrient.barColor))
            }
        }
    }
}

private val fibreTextColor = Color(0xFF456D65)

@Composable
internal fun FoodTagChoices(tags: List<String>, selected: String?, allowAll: Boolean,
    onSelected: (String?) -> Unit, enabled: Boolean = true, excludedTag: String? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val options = (if (allowAll) listOf<String?>(null) else emptyList()) + listOf("") + tags
        options.forEach { tag ->
            if (tag == null || tag != excludedTag) {
                val colorIndex = if (tag.isNullOrEmpty()) -1 else tags.indexOf(tag)
                FoodTagChip(colorIndex, tag?.ifEmpty { "未分类" } ?: "全部", tag == selected, enabled,
                    compact = allowAll) { onSelected(tag) }
            }
        }
    }
}

private data class FoodTagColors(val background: Color, val content: Color)

// 原样使用 Ellery Ledger 的类别底色和文字色，按食品 tag 的顺序分配。
private val foodTagPalette = listOf(
    FoodTagColors(Color(0xFFF0E1D7), Color(0xFF795642)),
    FoodTagColors(Color(0xFFE9E3EB), Color(0xFF69586F)),
    FoodTagColors(Color(0xFFE0E8EF), Color(0xFF4D637B)),
    FoodTagColors(Color(0xFFE3E9DC), Color(0xFF536747)),
    FoodTagColors(Color(0xFFECE7DC), Color(0xFF6D634E)),
    FoodTagColors(Color(0xFFF0E0E4), Color(0xFF805965)),
    FoodTagColors(Color(0xFFEADFE7), Color(0xFF76566E)),
    FoodTagColors(Color(0xFFDEEBE8), Color(0xFF456D65)),
    FoodTagColors(Color(0xFFEEDDD9), Color(0xFF82534C)),
)
private val neutralFoodTag = FoodTagColors(Color(0xFFE6E6E4), Color(0xFF60615C))

@Composable
internal fun FoodTagChip(colorIndex: Int, label: String, selected: Boolean, enabled: Boolean,
    compact: Boolean = false, onClick: () -> Unit) {
    val colors = if (colorIndex < 0) neutralFoodTag else foodTagPalette[colorIndex % foodTagPalette.size]
    FilterChip(selected = selected, enabled = enabled, onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        modifier = if (compact) Modifier else Modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(if (compact) 8.dp else 10.dp),
        colors = FilterChipDefaults.filterChipColors(containerColor = colors.background,
            selectedContainerColor = colors.background, labelColor = colors.content, selectedLabelColor = colors.content),
        border = if (selected) BorderStroke(2.dp, colors.content) else null)
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Preview(showBackground = true, widthDp = 320, heightDp = 640, fontScale = 1.6f)
@Composable
private fun FoodCatalogPreview() {
    DietTheme { Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(16.dp)) {
            ToolboxTopBar("食品库", {})
            CatalogList(FoodCatalog(foods = listOf(CatalogFood(name = "示例食品", grams = 150.0,
                protein = 30.0, fat = 10.0, carbs = 30.0, tag = "常用", portion = "一碗")), tags = listOf("常用")),
                false, "", null, {}, {})
        }
    } }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun RecipeCatalogPreview() {
    DietTheme { Surface { CatalogList(FoodCatalog(recipes = listOf(CatalogRecipe(name = "番茄炒蛋",
        note = "食材和做法写在这里。\n按自己的口味调整。"))), true, "", null, {}, {}) } }
}
