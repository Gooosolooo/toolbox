package com.example.floatingclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodCatalogTest {
    @Test fun convertsKilojoulesToKcal() {
        assertEquals(100.0, foodEnergy("kJ 418.40"), 0.0)
        assertEquals(23.9, foodEnergy("100kJ"), 0.0)
        assertEquals(100.25, foodEnergy("kcal 100.25"), 0.0)
        assertEquals(0.0, foodEnergy("kJ 0"), 0.0)
    }

    @Test fun importedKilojoulesAreStoredAsKcal() {
        val result = FoodCatalogImport.parse("示例|100|2|1|3||kJ 418.40")
        assertTrue(result.errors.isEmpty())
        assertEquals(100.0, result.foods.single().kcal!!, 0.0)
    }

    @Test fun importsOptionalFibreWithTwoDecimals() {
        val preview = FoodCatalogImport.parse("示例|100.25|1.50|2.25|3.75|||fibre 4.50g")
        assertTrue(preview.errors.isEmpty())
        assertEquals(4.5, preview.foods.single().fibre!!, 0.0)
    }

    @Test fun legacyImportPreservesExistingFibre() {
        val original = CatalogFood(name = "示例", grams = 100.0, protein = 1.0, fat = 2.0, carbs = 3.0, fibre = 4.5)
        val result = FoodCatalog(foods = listOf(original)).merge(FoodCatalogImport.parse("示例|100|2|3|4").foods)
        assertEquals(4.5, result.foods.single().fibre!!, 0.0)
    }

    @Test fun fiveColumnsDescribeOnePortionAndEstimateEnergy() {
        val preview = FoodCatalogImport.parse("示例食品|150g|P 30g|F 10g|C 30g")
        assertTrue(preview.errors.isEmpty())
        val food = preview.foods.single()
        assertEquals(150.0, food.grams, 0.0)
        assertEquals(30.0, food.protein, 0.0)
        assertEquals(330.0, food.energy, 0.0)
        assertNull(food.kcal)
        assertEquals("", food.tag)
    }

    @Test fun acceptsBlankLinesDecimalsWhitespaceAndExplicitEnergy() {
        val preview = FoodCatalogImport.parse("\n 示例 | 80.5 G | p 2.5g | f 0g | c 10g | 常用 | kcal 75.5\n\n")
        assertTrue(preview.errors.isEmpty())
        assertEquals(75.5, preview.foods.single().energy, 0.0)
        assertEquals("常用", preview.foods.single().tag)
    }

    @Test fun explicitEnergyCanHaveSuffixAndNoTag() {
        val food = FoodCatalogImport.parse("示例|100|2|1|3||40kcal").foods.single()
        assertEquals("", food.tag)
        assertEquals(40.0, food.energy, 0.0)
    }

    @Test fun reportsOriginalLineNumbersWithoutLosingValidInput() {
        val preview = FoodCatalogImport.parse("\n错误行\n正确|100g|P 0g|F 0g|C 0g\n坏分量|0g|P 1g|F 0g|C 0g")
        assertEquals(1, preview.foods.size)
        assertEquals(2, preview.errors.size)
        assertTrue(preview.errors[0].startsWith("第 2 行"))
        assertTrue(preview.errors[1].startsWith("第 4 行"))
    }

    @Test fun rejectsNegativeNonFiniteAndExcessiveNumbers() {
        listOf("-1", "NaN", "Infinity", "1e999", "1000001", "1.2.3").forEach { invalid ->
            assertTrue(invalid, FoodCatalogImport.parse("示例|100g|P ${invalid}g|F 0g|C 0g").errors.isNotEmpty())
        }
    }

    @Test fun rejectsDuplicatePortionsInSameBatch() {
        val preview = FoodCatalogImport.parse("示例|100g|P 1g|F 2g|C 3g\n示例|100.0g|P 3g|F 2g|C 1g")
        assertEquals(1, preview.errors.size)
        assertTrue(preview.errors.single().contains("同名同分量"))
    }

    @Test fun sameNameDifferentPortionsRemainSeparate() {
        val preview = FoodCatalogImport.parse("示例|100|1|2|3\n示例|200|2|4|6")
        assertTrue(preview.errors.isEmpty())
        assertEquals(2, preview.foods.size)
    }

    @Test fun mergeUpdatesMatchingPortionPreservesIdentityAndPortionDescription() {
        val original = CatalogFood(id = "stable", name = "示例", grams = 100.0, protein = 1.0,
            fat = 2.0, carbs = 3.0, tag = "旧 tag", portion = "一碗")
        val catalog = FoodCatalog(foods = listOf(original), tags = listOf("旧 tag"))
        val updated = catalog.merge(FoodCatalogImport.parse("示例|100|4|5|6|新 tag").foods)
        updated.validate()
        assertEquals("stable", updated.foods.single().id)
        assertEquals("一碗", updated.foods.single().portion)
        assertEquals("新 tag", updated.foods.single().tag)
        assertEquals(listOf("旧 tag", "新 tag"), updated.tags)
    }

    @Test fun renamingTagUpdatesAllLinkedFoods() {
        val catalog = taggedCatalog().renameTag("甲", "新")
        catalog.validate()
        assertEquals("新", catalog.foods.single().tag)
        assertEquals(listOf("新", "乙"), catalog.tags)
    }

    @Test fun removingTagPreservesFoodAndRecipes() {
        val before = taggedCatalog()
        val after = before.removeTag("甲", "")
        after.validate()
        assertEquals(before.foods.single().id, after.foods.single().id)
        assertEquals("", after.foods.single().tag)
        assertEquals(before.recipes, after.recipes)
    }

    @Test fun mergingTagsMovesFoodsAndRemovesOnlySource() {
        val catalog = taggedCatalog().removeTag("甲", "乙")
        catalog.validate()
        assertEquals(listOf("乙"), catalog.tags)
        assertEquals("乙", catalog.foods.single().tag)
    }

    @Test(expected = IllegalArgumentException::class) fun cannotRenameIntoExistingTag() {
        taggedCatalog().renameTag("甲", "乙")
    }

    @Test(expected = IllegalArgumentException::class) fun cannotMigrateToMissingTag() {
        taggedCatalog().removeTag("甲", "不存在")
    }

    @Test(expected = IllegalArgumentException::class) fun validationRejectsDanglingTag() {
        taggedCatalog().copy(tags = emptyList()).validate()
    }

    @Test fun emptyAndOversizedImportHaveActionableErrors() {
        assertTrue(FoodCatalogImport.parse("\n ").errors.isNotEmpty())
        assertTrue(FoodCatalogImport.parse("x".repeat(MAX_IMPORT_TEXT + 1)).errors.single().contains("分批"))
    }

    private fun taggedCatalog() = FoodCatalog(
        foods = listOf(CatalogFood(name = "示例", grams = 100.0, protein = 1.0, fat = 2.0, carbs = 3.0, tag = "甲")),
        recipes = listOf(CatalogRecipe(name = "菜谱", note = "保留备注")), tags = listOf("甲", "乙"))
}
