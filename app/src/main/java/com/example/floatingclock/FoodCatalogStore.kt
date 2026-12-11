package com.example.floatingclock

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Stores the whole catalog atomically so a tag migration cannot leave dangling references. */
internal class FoodCatalogStore private constructor(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "food_catalog.json"))
    private val lock = Mutex()

    suspend fun load(): FoodCatalog = withContext(Dispatchers.IO) { lock.withLock { read() } }

    suspend fun update(change: (FoodCatalog) -> FoodCatalog): FoodCatalog = withContext(Dispatchers.IO) {
        lock.withLock {
            val updated = change(read())
            updated.validate()
            val bytes = encode(updated).toString().toByteArray(Charsets.UTF_8)
            val output = file.startWrite()
            try {
                output.write(bytes)
                file.finishWrite(output)
            } catch (exception: IOException) {
                file.failWrite(output)
                throw exception
            }
            updated
        }
    }

    private fun read(): FoodCatalog {
        val text = try {
            file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (exception: FileNotFoundException) {
            if (file.baseFile.exists()) throw exception
            return FoodCatalog()
        }
        return try {
            decode(JSONObject(text)).also { it.validate() }
        } catch (exception: JSONException) {
            throw IOException("Invalid food catalog", exception)
        } catch (exception: IllegalArgumentException) {
            throw IOException("Invalid food catalog values", exception)
        }
    }

    companion object {
        @Volatile private var instance: FoodCatalogStore? = null

        fun get(context: Context): FoodCatalogStore = instance ?: synchronized(this) {
            instance ?: FoodCatalogStore(context.applicationContext).also { instance = it }
        }

        internal fun encode(catalog: FoodCatalog): JSONObject = JSONObject()
            .put("version", 1)
            .put("tags", JSONArray(catalog.tags))
            .put("foods", JSONArray().apply {
                catalog.foods.forEach { food ->
                    put(JSONObject().put("id", food.id).put("name", food.name).put("grams", food.grams)
                        .put("protein", food.protein).put("fat", food.fat).put("carbs", food.carbs)
                        .put("tag", food.tag).put("kcal", food.kcal ?: JSONObject.NULL).put("portion", food.portion)
                        .put("fibre", food.fibre ?: JSONObject.NULL))
                }
            })
            .put("recipes", JSONArray().apply {
                catalog.recipes.forEach { recipe ->
                    put(JSONObject().put("id", recipe.id).put("name", recipe.name).put("note", recipe.note))
                }
            })

        internal fun decode(root: JSONObject): FoodCatalog {
            require(root.getInt("version") == 1)
            val foods = root.getJSONArray("foods")
            val recipes = root.getJSONArray("recipes")
            val tags = root.getJSONArray("tags")
            return FoodCatalog(
                foods = List(foods.length()) { index ->
                    val item = foods.getJSONObject(index)
                    CatalogFood(id = item.getString("id"), name = item.getString("name"), grams = item.getDouble("grams"),
                        protein = item.getDouble("protein"), fat = item.getDouble("fat"), carbs = item.getDouble("carbs"),
                        tag = item.getString("tag"), kcal = if (item.isNull("kcal")) null else item.getDouble("kcal"),
                        portion = item.getString("portion"),
                        fibre = if (!item.has("fibre") || item.isNull("fibre")) null else item.getDouble("fibre"))
                },
                recipes = List(recipes.length()) { index ->
                    val item = recipes.getJSONObject(index)
                    CatalogRecipe(item.getString("id"), item.getString("name"), item.getString("note"))
                },
                tags = List(tags.length()) { tags.getString(it) },
            )
        }
    }
}
