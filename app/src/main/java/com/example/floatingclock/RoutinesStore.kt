package com.example.floatingclock

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class RoutineStep(
    val id: String = UUID.randomUUID().toString(),
    val description: String,
    val completed: Boolean = false,
)

internal data class Routine(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val steps: List<RoutineStep> = emptyList(),
) {
    val completedCount: Int get() = steps.count { it.completed }
    val completed: Boolean get() = steps.isNotEmpty() && completedCount == steps.size
}

/** Owns local persistence; failed reads must never be replaced with an empty inventory. */
internal class RoutinesStore private constructor(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "routines.json"))
    private val writes = Mutex()

    suspend fun load(): List<Routine> = withContext(Dispatchers.IO) {
        writes.withLock {
            val content = try {
                file.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (exception: java.io.FileNotFoundException) {
                if (file.baseFile.exists()) throw exception
                return@withLock emptyList()
            }
            try {
                decode(content)
            } catch (exception: JSONException) {
                throw IOException("Invalid Routines data", exception)
            } catch (exception: IllegalArgumentException) {
                throw IOException("Invalid Routines values", exception)
            }
        }
    }

    suspend fun save(routines: List<Routine>) = withContext(Dispatchers.IO) {
        writes.withLock {
            val content = encode(routines).toByteArray(Charsets.UTF_8)
            val output = file.startWrite()
            try {
                output.write(content)
                file.finishWrite(output)
            } catch (exception: IOException) {
                file.failWrite(output)
                throw exception
            }
        }
    }

    private fun encode(routines: List<Routine>): String {
        val items = JSONArray()
        routines.forEach { routine ->
            val steps = JSONArray()
            routine.steps.forEach { step ->
                steps.put(JSONObject().put("id", step.id).put("description", step.description)
                    .put("completed", step.completed))
            }
            items.put(JSONObject().put("id", routine.id).put("name", routine.name).put("steps", steps))
        }
        return JSONObject().put("version", 1).put("routines", items).toString()
    }

    private fun decode(content: String): List<Routine> {
        val root = JSONObject(content)
        require(root.getInt("version") == 1)
        val items = root.getJSONArray("routines")
        val routines = List(items.length()) { index ->
            val item = items.getJSONObject(index)
            val steps = item.getJSONArray("steps")
            Routine(item.getString("id"), item.getString("name"), List(steps.length()) { stepIndex ->
                val step = steps.getJSONObject(stepIndex)
                RoutineStep(step.getString("id"), step.getString("description"), step.getBoolean("completed"))
            }).also { routine ->
                require(routine.id.isNotBlank() && routine.name.isNotBlank())
                require(routine.steps.all { it.id.isNotBlank() && it.description.isNotBlank() })
                require(routine.steps.map { it.id }.distinct().size == routine.steps.size)
            }
        }
        require(routines.map { it.id }.distinct().size == routines.size)
        return routines
    }

    companion object {
        @Volatile
        private var instance: RoutinesStore? = null

        fun get(context: Context): RoutinesStore = instance ?: synchronized(this) {
            instance ?: RoutinesStore(context.applicationContext).also { instance = it }
        }
    }
}
