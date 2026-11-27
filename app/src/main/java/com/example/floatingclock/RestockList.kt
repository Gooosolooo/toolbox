package com.example.floatingclock

import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class RestockProduct(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val bought: Boolean = false,
    val note: String = "",
)

internal data class RestockList(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val durationDays: Int,
    val products: List<RestockProduct> = emptyList(),
    val startedOn: LocalDate? = null,
    val deadline: LocalDate? = null,
    val finishedOn: LocalDate? = null,
    val note: String = "",
    val records: List<ShoppingRecord> = emptyList(),
) {
    val active: Boolean get() = startedOn != null && finishedOn == null
}

internal sealed interface RestockAction {
    data class Create(val name: String, val days: Int) : RestockAction
    data class Start(val listId: String) : RestockAction
    data class AddProduct(val listId: String, val name: String) : RestockAction
    data class SetBought(val listId: String, val productId: String, val bought: Boolean) : RestockAction
    data class RemoveProduct(val listId: String, val productId: String) : RestockAction
    data class Delete(val listId: String) : RestockAction
    data class RenameProduct(val listId: String, val productId: String, val name: String) : RestockAction
    data class SetProductNote(val listId: String, val productId: String, val note: String) : RestockAction
    data class Edit(val listId: String, val name: String, val days: Int) : RestockAction
}

internal fun ShoppingState.applyRestock(action: RestockAction, today: LocalDate): ShoppingState {
    if (action is RestockAction.Create) {
        val name = action.name.trim()
        if (name.isBlank() || action.days <= 0) return this
        return copy(restockLists = restockLists + RestockList(name = name, durationDays = action.days))
    }
    val lists = restockLists.mapNotNull { list ->
        when {
            action is RestockAction.Edit && action.listId == list.id && action.name.isNotBlank() && action.days > 0 ->
                list.copy(
                    name = action.name.trim(),
                    durationDays = action.days,
                    deadline = if (list.active) list.startedOn?.plusDays(action.days.toLong()) else list.deadline,
                )
            action is RestockAction.SetProductNote && action.listId == list.id ->
                list.copy(products = list.products.map {
                    if (it.id == action.productId) it.copy(note = action.note) else it
                })
            action is RestockAction.RenameProduct && action.listId == list.id && action.name.isNotBlank() ->
                list.copy(products = list.products.map {
                    if (it.id == action.productId) it.copy(name = action.name.trim()) else it
                })
            action is RestockAction.Delete && action.listId == list.id -> null
            action is RestockAction.Start && action.listId == list.id && !list.active && list.products.isNotEmpty() ->
                list.copy(
                    products = list.products.map { it.copy(bought = false) },
                    startedOn = today,
                    deadline = today.plusDays(list.durationDays.toLong()),
                    finishedOn = null,
                )
            action is RestockAction.AddProduct && action.listId == list.id && action.name.isNotBlank() ->
                list.copy(products = list.products + RestockProduct(name = action.name.trim()))
            action is RestockAction.SetBought && action.listId == list.id && list.active -> {
                val products = list.products.map {
                    if (it.id == action.productId) it.copy(bought = action.bought) else it
                }
                list.copy(products = products, finishedOn = today.takeIf { products.all(RestockProduct::bought) })
            }
            action is RestockAction.RemoveProduct && action.listId == list.id -> {
                val products = list.products.filterNot { it.id == action.productId }
                list.copy(
                    products = products,
                    finishedOn = if (list.active && products.all(RestockProduct::bought)) today else list.finishedOn,
                )
            }
            else -> list
        }
    }
    return copy(restockLists = lists)
}

internal fun RestockList.toRestockJson(): JSONObject {
    val entries = JSONArray()
    products.forEach {
        entries.put(JSONObject().put("id", it.id).put("name", it.name).put("bought", it.bought).put("note", it.note))
    }
    return JSONObject().put("id", id).put("name", name).put("durationDays", durationDays)
        .put("products", entries)
        .put("startedOn", startedOn?.toString() ?: JSONObject.NULL)
        .put("deadline", deadline?.toString() ?: JSONObject.NULL)
        .put("finishedOn", finishedOn?.toString() ?: JSONObject.NULL)
        .put("note", note)
        .put("records", JSONArray().apply {
            records.forEach { put(JSONObject().put("id", it.id).put("date", it.date).put("seconds", it.seconds)) }
        })
}

internal fun JSONObject.toRestockList(): RestockList {
    val entries = getJSONArray("products")
    return RestockList(
        id = getString("id"), name = getString("name"), durationDays = getInt("durationDays"),
        products = (0 until entries.length()).map { index ->
            val product = entries.getJSONObject(index)
            RestockProduct(product.getString("id"), product.getString("name"), product.getBoolean("bought"),
                product.optString("note"))
        },
        startedOn = dateOrNull("startedOn"), deadline = dateOrNull("deadline"), finishedOn = dateOrNull("finishedOn"),
        note = optString("note"),
        records = optJSONArray("records")?.let { records ->
            (0 until records.length()).map { index ->
                val record = records.getJSONObject(index)
                ShoppingRecord(record.getString("id"), record.getLong("date"), record.getLong("seconds"))
            }
        }.orEmpty(),
    )
}

private fun JSONObject.dateOrNull(key: String): LocalDate? =
    if (isNull(key)) null else LocalDate.parse(getString(key))
