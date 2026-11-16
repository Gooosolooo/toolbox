package com.example.floatingclock

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class CustomSearchApp(val target: SearchTarget, val category: SearchCategory)

internal data class InstalledSearchApp(
    val target: SearchTarget,
    val icon: ImageBitmap?,
    val installedPackageName: String = target.packageName,
)

internal class CustomSearchAppStore(context: Context) {
    private val preferences = context.getSharedPreferences("custom_search_apps", Context.MODE_PRIVATE)

    fun load(): List<CustomSearchApp> {
        val raw = preferences.getString(ENTRIES, null) ?: return emptyList()
        val entries = try {
            JSONArray(raw)
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until entries.length()).mapNotNull { index ->
            val entry = entries.optJSONObject(index) ?: return@mapNotNull null
            val packageName = entry.optString(PACKAGE)
            val category = SearchCategory.entries.firstOrNull { it.name == entry.optString(CATEGORY) }
            if (packageName.isBlank() || category == null) return@mapNotNull null
            val label = entry.optString(LABEL).ifBlank { packageName }
            val target = findBuiltInSearchTarget(packageName) ?: SearchTarget(packageName, customLabel = label)
            CustomSearchApp(target, category)
        }.distinctBy { it.target.packageName }
    }

    fun loadHiddenBuiltIns(): Set<String> = preferences.getStringSet(HIDDEN_BUILT_INS, null).orEmpty().toSet()

    fun save(apps: List<CustomSearchApp>, hiddenBuiltIns: Set<String>) {
        val entries = JSONArray()
        for (app in apps) {
            entries.put(JSONObject().put(PACKAGE, app.target.packageName)
                .put(LABEL, app.target.customLabel).put(CATEGORY, app.category.name))
        }
        preferences.edit()
            .putString(ENTRIES, entries.toString())
            .putStringSet(HIDDEN_BUILT_INS, hiddenBuiltIns)
            .apply()
    }

    private companion object {
        const val ENTRIES = "entries"
        const val HIDDEN_BUILT_INS = "hidden_built_ins"
        const val PACKAGE = "package"
        const val LABEL = "label"
        const val CATEGORY = "category"
    }
}

@Composable
internal fun ManageSearchApps(
    addedApps: List<CustomSearchApp>,
    onBack: () -> Unit,
    loadInstalledApps: suspend () -> List<InstalledSearchApp>,
    onAdd: (SearchTarget, SearchCategory) -> Unit,
    onRemove: (SearchTarget) -> Unit,
) {
    var installedApps by remember { mutableStateOf<List<InstalledSearchApp>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        loadFailed = false
        try {
            installedApps = loadInstalledApps()
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: RuntimeException) {
            loadFailed = true
        }
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(SearchCategory.SHOPPING) }
    var addedExpanded by rememberSaveable { mutableStateOf(false) }
    ManageSearchAppsScreen(
        addedApps = addedApps,
        installedApps = installedApps,
        loadFailed = loadFailed,
        filter = filter,
        category = category,
        addedExpanded = addedExpanded,
        onToggleAdded = { addedExpanded = !addedExpanded },
        onFilterChange = { filter = it },
        onCategoryChange = { category = it },
        onBack = onBack,
        onRetry = { attempt++ },
        onAdd = { onAdd(it, category) },
        onRemove = onRemove,
    )
}

@Composable
private fun ManageSearchAppsScreen(
    addedApps: List<CustomSearchApp>,
    installedApps: List<InstalledSearchApp>?,
    loadFailed: Boolean,
    filter: String,
    category: SearchCategory,
    addedExpanded: Boolean,
    onToggleAdded: () -> Unit,
    onFilterChange: (String) -> Unit,
    onCategoryChange: (SearchCategory) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAdd: (SearchTarget) -> Unit,
    onRemove: (SearchTarget) -> Unit,
) {
    val context = LocalContext.current
    val addedPackages = addedApps.map { it.target.packageName }.toSet()
    val icons = installedApps.orEmpty().associateBy { it.target.packageName }
    val query = filter.trim()
    val candidates = installedApps.orEmpty().filter {
        it.target.packageName !in addedPackages &&
            (it.target.displayName(context).contains(query, ignoreCase = true) ||
                it.installedPackageName.contains(query, ignoreCase = true) ||
                it.target.packageName.contains(query, ignoreCase = true))
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding()) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.search_back))
                }
                Text(stringResource(R.string.search_manage_apps),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = filter,
                onValueChange = onFilterChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text(stringResource(R.string.search_filter_apps)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_tool_search), null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item("added") {
                    AddedAppsHeader(addedApps.size, addedExpanded, onToggleAdded)
                }
                if (addedExpanded) {
                    if (addedApps.isEmpty()) item("added_empty") {
                        Text(stringResource(R.string.search_added_apps_empty),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    items(addedApps, key = { "added:${it.target.packageName}" }) { app ->
                        ManageAppRow(app.target, icons[app.target.packageName]?.icon,
                            stringResource(app.category.label), R.string.search_remove_app) {
                            onRemove(app.target)
                        }
                    }
                }
                item("category") {
                    Column {
                        Text(stringResource(R.string.search_add_to), style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (option in SearchCategory.entries) {
                                FilterChip(
                                    selected = option == category,
                                    onClick = { onCategoryChange(option) },
                                    label = { Text(stringResource(option.label)) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }
                }
                item("installed") {
                    Text(stringResource(R.string.search_installed_apps),
                        style = MaterialTheme.typography.titleSmall)
                }
                when {
                    loadFailed -> item("error") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.search_apps_load_failed), Modifier.weight(1f))
                            TextButton(onClick = onRetry) { Text(stringResource(R.string.search_connection_retry)) }
                        }
                    }
                    installedApps == null -> item("loading") { CircularProgressIndicator(Modifier.size(24.dp)) }
                    candidates.isEmpty() -> item("empty") {
                        Text(stringResource(R.string.search_apps_empty), style = MaterialTheme.typography.bodyMedium)
                    }
                    else -> items(candidates, key = { "available:${it.target.packageName}" }) { app ->
                        ManageAppRow(app.target, app.icon, app.installedPackageName, R.string.search_add_app) {
                            onAdd(app.target)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddedAppsHeader(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (expanded) R.string.search_group_expanded else R.string.search_group_collapsed)
    Surface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = state },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.search_added_apps, count), Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            Icon(painterResource(R.drawable.ic_tool_expand), null,
                Modifier.size(20.dp).rotate(if (expanded) 180f else 0f))
        }
    }
}

@Composable
private fun ManageAppRow(
    target: SearchTarget,
    icon: ImageBitmap?,
    subtitle: String,
    actionLabel: Int,
    onAction: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(icon, null, Modifier.size(40.dp))
            } else {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_tool_search), null, Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(target.displayName(LocalContext.current), style = MaterialTheme.typography.bodyMedium)
                Text(subtitle, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onAction) { Text(stringResource(actionLabel)) }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun ManageSearchAppsPreview() {
    ToolboxTheme {
        ManageSearchAppsScreen(
            addedApps = builtInSearchApps,
            installedApps = listOf(InstalledSearchApp(SearchTarget("com.example.books", customLabel = "阅读"), null)),
            loadFailed = false,
            filter = "",
            category = SearchCategory.SHOPPING,
            addedExpanded = false,
            onToggleAdded = {},
            onFilterChange = {},
            onCategoryChange = {},
            onBack = {},
            onRetry = {},
            onAdd = {},
            onRemove = {},
        )
    }
}
