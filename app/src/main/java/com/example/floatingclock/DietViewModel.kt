package com.example.floatingclock

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class DietViewModel(application: Application) : AndroidViewModel(application) {
    private val store = FoodCatalogStore.get(application)
    var catalog by mutableStateOf(FoodCatalog())
        private set
    var loading by mutableStateOf(true)
        private set
    var saving by mutableStateOf(false)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init { load() }

    fun dismissError() { error = null }

    fun load() {
        if (saving) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                catalog = store.load()
                loadFailed = false
            } catch (exception: IOException) {
                Log.w("DietViewModel", "Could not load catalog", exception)
                loadFailed = true
                error = "读取失败，原有数据未被覆盖。请重试。"
            } finally {
                loading = false
            }
        }
    }

    fun change(change: (FoodCatalog) -> FoodCatalog, onSaved: () -> Unit = {}) {
        if (loading || saving || loadFailed) return
        saving = true
        error = null
        viewModelScope.launch {
            try {
                catalog = store.update(change)
                onSaved()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: IllegalArgumentException) {
                error = exception.message ?: "数据格式不正确，请检查后重试。"
            } catch (exception: IOException) {
                Log.w("DietViewModel", "Could not save catalog", exception)
                error = "保存失败，输入仍保留，请重试。"
            } finally {
                saving = false
            }
        }
    }
}
