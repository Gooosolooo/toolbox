package com.example.floatingclock

import java.util.Locale
import java.util.UUID

/** Nutrients describe the given portion, never an implicit 100 g serving. */
internal data class CatalogFood(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val grams: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val tag: String = "",
    val kcal: Double? = null,
    val portion: String = "",
    val fibre: Double? = null,
) {
    val energy: Double get() = kcal ?: (protein * 4 + carbs * 4 + fat * 9)
    val key: Pair<String, Double> get() = name.lowercase(Locale.ROOT) to grams
}

internal data class CatalogRecipe(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val note: String = "",
)

internal data class FoodCatalog(
    val foods: List<CatalogFood> = emptyList(),
    val recipes: List<CatalogRecipe> = emptyList(),
    val tags: List<String> = emptyList(),
) {
    fun validate() {
        require(tags.all { catalogTag(it) == it && it.isNotEmpty() })
        require(tags.distinct().size == tags.size)
        require(foods.map { it.id }.distinct().size == foods.size)
        require(foods.map { it.key }.distinct().size == foods.size)
        require(recipes.map { it.id }.distinct().size == recipes.size)
        foods.forEach {
            require(it.id.isNotBlank() && catalogName(it.name) == it.name)
            require(it.grams.isFinite() && it.grams > 0 && it.grams <= MAX_FOOD_VALUE)
            require(listOf(it.protein, it.fat, it.carbs).all(::validFoodNumber))
            require(it.kcal == null || validFoodNumber(it.kcal))
            require(it.fibre == null || validFoodNumber(it.fibre))
            require(it.tag.isEmpty() || it.tag in tags)
            require(it.portion.length <= MAX_CATALOG_NAME)
        }
        require(recipes.all { it.id.isNotBlank() && catalogName(it.name) == it.name && it.note.length <= MAX_RECIPE_NOTE })
    }

    fun merge(imported: List<CatalogFood>): FoodCatalog {
        val existing = foods.associateBy { it.key }
        val incoming = imported.associateBy { it.key }
        require(incoming.size == imported.size) { "导入内容包含同名同分量的食品" }
        val updated = foods.map { original ->
            incoming[original.key]?.let { importedFood ->
                importedFood.copy(id = original.id, portion = original.portion, fibre = importedFood.fibre ?: original.fibre)
            } ?: original
        } + imported.filterNot { it.key in existing }
        return copy(foods = updated, tags = (tags + imported.map { it.tag }.filter { it.isNotEmpty() }).distinct())
    }

    fun renameTag(source: String, name: String): FoodCatalog {
        require(source in tags) { "tag 已不存在，请重新选择" }
        val target = catalogTag(name)
        require(target.isNotEmpty()) { "tag 名称不能为空" }
        require(target == source || target !in tags) { "已存在同名 tag，请使用迁移功能合并" }
        return copy(tags = tags.map { if (it == source) target else it },
            foods = foods.map { if (it.tag == source) it.copy(tag = target) else it })
    }

    fun removeTag(source: String, destination: String): FoodCatalog {
        require(source in tags) { "tag 已不存在，请重新选择" }
        require(destination != source && (destination.isEmpty() || destination in tags)) { "请选择其他 tag" }
        return copy(tags = tags - source,
            foods = foods.map { if (it.tag == source) it.copy(tag = destination) else it })
    }
}

internal const val MAX_CATALOG_NAME = 100
internal const val MAX_RECIPE_NOTE = 20000
internal const val MAX_IMPORT_TEXT = 200000
internal const val MAX_IMPORT_ROWS = 500
internal const val MAX_FOOD_VALUE = 1000000.0
internal fun validFoodNumber(value: Double) = value.isFinite() && value >= 0 && value <= MAX_FOOD_VALUE

internal fun catalogName(value: String): String = value.trim().also {
    require(it.isNotEmpty() && it.length <= MAX_CATALOG_NAME && it.none(Char::isISOControl) && '|' !in it) {
        "名称需为 1–100 个字符，不能包含换行、控制字符或 |"
    }
}

internal fun catalogTag(value: String): String {
    val name = value.trim()
    if (name.isEmpty() || name == "未分类") return ""
    require(name != "全部" && name != "全部 tag") { "请使用其他 tag 名称" }
    return catalogName(name)
}

internal fun foodNumber(value: String, prefix: String = "", unit: String = "g"): Double {
    var text = value.trim()
    if (prefix.isNotEmpty()) text = text.replaceFirst(Regex("^${Regex.escape(prefix)}\\s*", RegexOption.IGNORE_CASE), "")
    text = text.replace(Regex("\\s*${Regex.escape(unit)}$", RegexOption.IGNORE_CASE), "").trim()
    require(text.matches(Regex("[0-9]+(?:\\.[0-9]*)?"))) { "营养数值格式错误，请填写非负数字" }
    return text.toDouble().also { require(validFoodNumber(it)) { "数值超出范围" } }
}

internal data class FoodImportPreview(val foods: List<CatalogFood>, val errors: List<String>)

/** 统一存为 kcal，两位小数满足粗略记录的精度。 */
internal fun foodEnergy(value: String): Double {
    val kilojoules = Regex("^kj\\s*|\\s*kj$", RegexOption.IGNORE_CASE).containsMatchIn(value.trim())
    if (!kilojoules) return foodNumber(value, "kcal", "kcal")
    return java.math.BigDecimal.valueOf(foodNumber(value, "kj", "kj"))
        .divide(java.math.BigDecimal("4.184"), 2, java.math.RoundingMode.HALF_UP).toDouble()
}

internal object FoodCatalogImport {
    fun parse(text: String): FoodImportPreview {
        if (text.length > MAX_IMPORT_TEXT) return FoodImportPreview(emptyList(), listOf("导入文本过长，请分批导入"))
        if (text.lineSequence().count { it.isNotBlank() } > MAX_IMPORT_ROWS) {
            return FoodImportPreview(emptyList(), listOf("每次最多导入 $MAX_IMPORT_ROWS 行，请分批导入"))
        }
        val foods = mutableListOf<CatalogFood>()
        val errors = mutableListOf<String>()
        val keys = mutableSetOf<Pair<String, Double>>()
        text.lineSequence().forEachIndexed { index, line ->
            if (line.isNotBlank()) {
                try {
                    val columns = line.split('|').map(String::trim)
                    require(columns.size in 5..8) { "需有 5–8 列，用 | 分隔" }
                    val food = CatalogFood(name = catalogName(columns[0]), grams = foodNumber(columns[1]),
                        protein = foodNumber(columns[2], "P"), fat = foodNumber(columns[3], "F"),
                        carbs = foodNumber(columns[4], "C"), tag = catalogTag(columns.getOrElse(5) { "" }),
                        kcal = columns.getOrNull(6)?.takeIf { it.isNotBlank() }?.let(::foodEnergy),
                        fibre = columns.getOrNull(7)?.takeIf { it.isNotBlank() }?.let { foodNumber(it, "fibre") })
                    require(food.grams > 0) { "分量必须大于 0" }
                    require(keys.add(food.key)) { "本次导入中出现同名同分量的食品" }
                    foods += food
                } catch (exception: IllegalArgumentException) {
                    errors += "第 ${index + 1} 行：${exception.message}"
                }
            }
        }
        if (foods.isEmpty() && errors.isEmpty()) errors += "请先粘贴食品数据"
        return FoodImportPreview(foods, errors)
    }
}

internal fun foodDecimal(value: Double): String = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
