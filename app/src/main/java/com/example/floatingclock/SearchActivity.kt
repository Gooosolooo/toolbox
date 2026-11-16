package com.example.floatingclock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.content.Context
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SEARCH_GRID_COLUMNS = 5
private const val SEARCH_ICON_SIZE_DP = 48

internal data class SearchTarget(
    val packageName: String,
    private val labelResource: Int = 0,
    val customLabel: String = "",
) {
    val isCustom: Boolean get() = labelResource == 0

    fun displayName(context: Context): String =
        if (isCustom) customLabel else context.getString(labelResource)

    companion object {
        val TAOBAO = SearchTarget("com.taobao.taobao", R.string.search_taobao)
        val JD = SearchTarget("com.jingdong.app.mall", R.string.search_jd)
        val PINDUODUO = SearchTarget("com.xunmeng.pinduoduo", R.string.search_pinduoduo)
        val DOUYIN_MALL = SearchTarget("com.ss.android.ugc.livelite", R.string.search_douyin_mall)
        val XIAOHONGSHU = SearchTarget("com.xingin.xhs", R.string.search_xiaohongshu)
        val DOUYIN = SearchTarget("com.ss.android.ugc.aweme", R.string.search_douyin)
        val BILIBILI = SearchTarget("tv.danmaku.bilibili", R.string.search_bilibili)
        val CHROME = SearchTarget("com.chrome.beta", R.string.search_chrome)
        const val BILIBILI_ALTERNATE_PACKAGE = "com.bilibili.app.in"
    }
}

internal enum class SearchCategory(val label: Int, val targets: List<SearchTarget>) {
    SHOPPING(R.string.search_shopping, listOf(
        SearchTarget.TAOBAO, SearchTarget.JD, SearchTarget.PINDUODUO, SearchTarget.DOUYIN_MALL,
    )),
    SOCIAL(R.string.search_social, listOf(
        SearchTarget.XIAOHONGSHU, SearchTarget.DOUYIN, SearchTarget.BILIBILI, SearchTarget.CHROME,
    )),
}

internal val builtInSearchApps = SearchCategory.entries.flatMap { category ->
    category.targets.map { CustomSearchApp(it, category) }
}

internal fun findBuiltInSearchTarget(packageName: String): SearchTarget? {
    return if (packageName == SearchTarget.BILIBILI_ALTERNATE_PACKAGE) {
        SearchTarget.BILIBILI
    } else {
        builtInSearchApps.firstOrNull { it.target.packageName == packageName }?.target
    }
}

class SearchActivity : ComponentActivity() {
    private var keyword by mutableStateOf("")
    private var inputError by mutableStateOf(false)
    private var pendingTarget by mutableStateOf<SearchTarget?>(null)
    private var permissionVisible by mutableStateOf(false)
    private var assistReady by mutableStateOf(false)
    private var assistEnabled by mutableStateOf(false)
    private var assistTimedOut by mutableStateOf(false)
    private var connectionAttempt by mutableStateOf(0)
    private var resumed by mutableStateOf(false)
    private var requestedSettings by mutableStateOf(false)
    private var collapsedCategories by mutableStateOf(emptySet<SearchCategory>())
    private var appIcons by mutableStateOf(emptyMap<SearchTarget, ImageBitmap>())
    private var customApps by mutableStateOf(emptyList<CustomSearchApp>())
    private var hiddenBuiltIns by mutableStateOf(emptySet<String>())
    private var managingApps by mutableStateOf(false)
    private var autoFocusSearch by mutableStateOf(false)
    private var iconLoadingJob: Job? = null
    private val customAppStore by lazy { CustomSearchAppStore(this) }
    private val layoutPreferences by lazy { getSharedPreferences(LAYOUT_PREFERENCES, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keyword = (savedInstanceState?.getString(KEYWORD) ?: intent.getStringExtra(EXTRA_QUERY)).orEmpty()
        customApps = customAppStore.load()
        hiddenBuiltIns = customAppStore.loadHiddenBuiltIns()
        managingApps = savedInstanceState?.getBoolean(MANAGING_APPS) == true
        autoFocusSearch = savedInstanceState == null
        val savedTarget = savedInstanceState?.getString(TARGET)
        pendingTarget = searchTargets().firstOrNull { it.packageName == savedTarget }
        permissionVisible = savedInstanceState?.getBoolean(PERMISSION_VISIBLE) == true
        requestedSettings = savedInstanceState?.getBoolean(REQUESTED_SETTINGS) == true
        val savedCategories = layoutPreferences.getStringSet(COLLAPSED_CATEGORIES, emptySet()).orEmpty()
        collapsedCategories = SearchCategory.entries.filter { it.name in savedCategories }.toSet()
        loadTargetIcons()
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                val addedApps = addedSearchApps()
                LaunchedEffect(resumed, permissionVisible, connectionAttempt) {
                    if (!resumed || !permissionVisible) return@LaunchedEffect
                    repeat(CONNECTION_CHECK_COUNT) {
                        refreshAssistState("connection_check")
                        if (assistReady || !assistEnabled) return@LaunchedEffect
                        delay(CONNECTION_CHECK_INTERVAL_MS)
                    }
                    assistTimedOut = true
                }
                BackHandler(enabled = managingApps) { managingApps = false }
                if (managingApps) {
                    ManageSearchApps(
                        addedApps = addedApps,
                        onBack = { managingApps = false },
                        loadInstalledApps = ::loadInstalledApps,
                        onAdd = ::addSearchApp,
                        onRemove = ::removeSearchApp,
                    )
                } else SearchScreen(
                    keyword = keyword,
                    inputError = inputError,
                    autoFocus = autoFocusSearch,
                    collapsedCategories = collapsedCategories,
                    appIcons = appIcons,
                    addedApps = addedApps,
                    onKeywordChange = {
                        keyword = it
                        inputError = false
                    },
                    onTarget = ::chooseTarget,
                    onToggleCategory = ::toggleCategory,
                    onBack = ::finish,
                    onAssistSettings = { showPermission(null) },
                    onManageApps = {
                        autoFocusSearch = false
                        managingApps = true
                    },
                )
                if (permissionVisible) {
                    SearchPermissionDialog(
                        target = pendingTarget,
                        ready = assistReady,
                        enabled = assistEnabled,
                        timedOut = assistTimedOut,
                        requestedSettings = requestedSettings,
                        onDismiss = ::dismissPermission,
                        onSettings = ::openSettings,
                        onRetry = ::retryConnection,
                        onContinue = {
                            val target = pendingTarget
                            if (target == null) dismissPermission() else launch(target, assisted = true)
                        },
                        onManual = { pendingTarget?.let { launch(it, assisted = false) } },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAssistState("search_resumed")
        assistTimedOut = false
        resumed = true
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEYWORD, keyword)
        outState.putString(TARGET, pendingTarget?.packageName)
        outState.putBoolean(MANAGING_APPS, managingApps)
        outState.putBoolean(PERMISSION_VISIBLE, permissionVisible)
        outState.putBoolean(REQUESTED_SETTINGS, requestedSettings)
    }

    private fun chooseTarget(target: SearchTarget) {
        if (keyword.isBlank()) {
            inputError = true
            return
        }
        launch(target, assisted = target != SearchTarget.CHROME)
    }

    private fun launch(target: SearchTarget, assisted: Boolean) {
        val query = keyword.trim()
        val launchIntent = resolveTarget(target)
        if (launchIntent == null) {
            dismissPermission()
            showUnavailable(target)
            return
        }
        val intent = if (target == SearchTarget.CHROME) {
            val uri = Uri.Builder().scheme("https").authority("www.google.com").appendPath("search")
                .appendQueryParameter("q", query).build()
            Intent(Intent.ACTION_VIEW, uri).setPackage(target.packageName)
        } else {
            launchIntent
        }

        SearchAccessibilityService.cancelSearch()
        val installedPackage = launchIntent.component?.packageName ?: target.packageName
        if (assisted && !SearchAccessibilityService.requestSearch(installedPackage, query, target.isCustom)) {
            showPermission(target)
            return
        }
        try {
            startActivity(intent)
            dismissPermission()
        } catch (_: ActivityNotFoundException) {
            handleLaunchFailure(target)
        } catch (_: SecurityException) {
            handleLaunchFailure(target)
        }
    }

    private fun resolveTarget(target: SearchTarget): Intent? {
        return packageManager.getLaunchIntentForPackage(target.packageName)
            ?: if (target == SearchTarget.BILIBILI) {
                packageManager.getLaunchIntentForPackage(SearchTarget.BILIBILI_ALTERNATE_PACKAGE)
            } else null
    }

    private fun loadTargetIcons() {
        val iconSize = (SEARCH_ICON_SIZE_DP * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val targets = searchTargets()
        iconLoadingJob?.cancel()
        iconLoadingJob = lifecycleScope.launch {
            appIcons = withContext(Dispatchers.IO) {
                buildMap {
                    for (target in targets) {
                        val component = resolveTarget(target)?.component ?: continue
                        try {
                            val icon = packageManager.getActivityIcon(component)
                            put(target, icon.toBitmap(iconSize, iconSize).asImageBitmap())
                        } catch (_: PackageManager.NameNotFoundException) {
                            // 应用可能在查询期间卸载，界面继续使用默认图标。
                        }
                    }
                }
            }
        }
    }

    private fun searchTargets(): List<SearchTarget> =
        addedSearchApps().map { it.target }

    private fun addedSearchApps(): List<CustomSearchApp> {
        val storedPackages = customApps.map { it.target.packageName }.toSet()
        return builtInSearchApps.filterNot {
            it.target.packageName in hiddenBuiltIns || it.target.packageName in storedPackages
        } + customApps
    }

    private fun addSearchApp(target: SearchTarget, category: SearchCategory) {
        if (searchTargets().any { it.packageName == target.packageName }) return
        val entry = CustomSearchApp(target, category)
        val apps = if (entry in builtInSearchApps) customApps else customApps + entry
        updateSearchApps(apps, hiddenBuiltIns - target.packageName)
    }

    private fun removeSearchApp(target: SearchTarget) {
        val hidden = if (target.isCustom) hiddenBuiltIns else hiddenBuiltIns + target.packageName
        updateSearchApps(customApps.filterNot { it.target.packageName == target.packageName }, hidden)
    }

    private fun updateSearchApps(apps: List<CustomSearchApp>, hidden: Set<String>) {
        customAppStore.save(apps, hidden)
        customApps = apps
        hiddenBuiltIns = hidden
        loadTargetIcons()
    }

    private suspend fun loadInstalledApps(): List<InstalledSearchApp> = withContext(Dispatchers.IO) {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val iconSize = (40 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        packageManager.queryIntentActivities(launcher, 0)
            .distinctBy { it.activityInfo.packageName }
            .filterNot { it.activityInfo.packageName == packageName }
            .sortedBy { it.activityInfo.packageName == SearchTarget.BILIBILI_ALTERNATE_PACKAGE }
            .map { activity ->
                val app = activity.activityInfo.applicationInfo
                val label = packageManager.getApplicationLabel(app).toString().ifBlank { app.packageName }
                val icon = activity.loadIcon(packageManager).toBitmap(iconSize, iconSize).asImageBitmap()
                val target = findBuiltInSearchTarget(app.packageName)
                    ?: SearchTarget(app.packageName, customLabel = label)
                InstalledSearchApp(target, icon, app.packageName)
            }
            .distinctBy { it.target.packageName }
            .sortedWith(compareBy(java.text.Collator.getInstance()) { it.target.displayName(this@SearchActivity) })
    }

    private fun toggleCategory(category: SearchCategory) {
        collapsedCategories = if (category in collapsedCategories) {
            collapsedCategories - category
        } else {
            collapsedCategories + category
        }
        layoutPreferences.edit()
            .putStringSet(COLLAPSED_CATEGORIES, collapsedCategories.map { it.name }.toSet())
            .apply()
    }

    private fun handleLaunchFailure(target: SearchTarget) {
        SearchAccessibilityService.cancelSearch()
        dismissPermission()
        showUnavailable(target)
    }

    private fun showPermission(target: SearchTarget?) {
        pendingTarget = target
        resetConnectionCheck("permission_prompt")
        permissionVisible = true
    }

    private fun retryConnection() {
        resetConnectionCheck("connection_retry")
    }

    private fun resetConnectionCheck(event: String) {
        refreshAssistState(event)
        assistTimedOut = false
        connectionAttempt++
    }

    private fun refreshAssistState(event: String) {
        assistReady = SearchAccessibilityService.isReady()
        assistEnabled = SearchAccessibilityService.isEnabled(this)
        SearchAccessibilityService.logPermissionState(this, event, assistEnabled, assistReady)
    }

    private fun dismissPermission() {
        permissionVisible = false
        pendingTarget = null
        requestedSettings = false
    }

    private fun openSettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            requestedSettings = true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.search_settings_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun showUnavailable(target: SearchTarget) {
        Toast.makeText(this, getString(R.string.search_unavailable, target.displayName(this)),
            Toast.LENGTH_LONG).show()
    }

    companion object {
        internal const val EXTRA_QUERY = "com.example.floatingclock.SEARCH_QUERY"
        private const val KEYWORD = "keyword"
        private const val TARGET = "target"
        private const val MANAGING_APPS = "managingApps"
        private const val PERMISSION_VISIBLE = "permissionVisible"
        private const val REQUESTED_SETTINGS = "requestedSettings"
        private const val LAYOUT_PREFERENCES = "search_layout"
        private const val COLLAPSED_CATEGORIES = "collapsed_categories"
        private const val CONNECTION_CHECK_COUNT = 16
        private const val CONNECTION_CHECK_INTERVAL_MS = 250L
    }
}

@Composable
private fun SearchScreen(
    keyword: String,
    inputError: Boolean,
    autoFocus: Boolean,
    collapsedCategories: Set<SearchCategory>,
    appIcons: Map<SearchTarget, ImageBitmap>,
    addedApps: List<CustomSearchApp>,
    onKeywordChange: (String) -> Unit,
    onTarget: (SearchTarget) -> Unit,
    onToggleCategory: (SearchCategory) -> Unit,
    onBack: () -> Unit,
    onAssistSettings: () -> Unit,
    onManageApps: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val dismissKeyboard = {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var initiallyFocused by remember { mutableStateOf(false) }
    LaunchedEffect(autoFocus, windowFocused) {
        if (autoFocus && windowFocused && !initiallyFocused) {
            focusRequester.requestFocus()
            withFrameNanos { }
            keyboard?.show()
            initiallyFocused = true
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding()) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.search_back))
                }
                Text(stringResource(R.string.search_tool), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    dismissKeyboard()
                    onManageApps()
                }) {
                    Text(stringResource(R.string.search_manage_apps))
                }
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focusRequester),
                label = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_tool_search), null) },
                isError = inputError,
                supportingText = if (inputError) {
                    { Text(stringResource(R.string.search_empty)) }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
            )
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight).padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    for (category in SearchCategory.entries) {
                        SearchGroup(
                            category = category,
                            targets = addedApps.filter { it.category == category }.map { it.target },
                            expanded = category !in collapsedCategories,
                            appIcons = appIcons,
                            onToggle = { onToggleCategory(category) },
                            onTarget = onTarget,
                        )
                    }
                    TextButton(onClick = onAssistSettings) {
                        Text(stringResource(R.string.search_assist_settings))
                    }
                    Box(
                        Modifier.weight(1f).fillMaxWidth().pointerInput(keyboard, focusManager) {
                            val threshold = 40.dp.toPx()
                            var displacement = 0f
                            detectVerticalDragGestures(
                                onDragStart = { displacement = 0f },
                                onDragEnd = { if (displacement >= threshold) dismissKeyboard() },
                                onVerticalDrag = { _, delta -> displacement += delta },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchGroup(
    category: SearchCategory,
    targets: List<SearchTarget>,
    expanded: Boolean,
    appIcons: Map<SearchTarget, ImageBitmap>,
    onToggle: () -> Unit,
    onTarget: (SearchTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val groupState = stringResource(
        if (expanded) R.string.search_group_expanded else R.string.search_group_collapsed,
    )
    Column(modifier.fillMaxWidth()) {
        Surface(
            onClick = onToggle,
            modifier = Modifier.fillMaxWidth().semantics {
                heading()
                stateDescription = groupState
            },
            color = androidx.compose.ui.graphics.Color.Transparent,
            shape = RoundedCornerShape(8.dp),
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(category.label),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    painterResource(R.drawable.ic_tool_expand),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
                )
            }
        }
        if (expanded) {
            for (row in targets.chunked(SEARCH_GRID_COLUMNS)) {
                Row(Modifier.fillMaxWidth()) {
                    for (target in row) {
                        SearchTile(target, appIcons[target], onTarget, Modifier.weight(1f))
                    }
                    repeat(SEARCH_GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SearchTile(
    target: SearchTarget,
    icon: ImageBitmap?,
    onTarget: (SearchTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = { onTarget(target) },
        modifier = modifier.heightIn(min = 64.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(SEARCH_ICON_SIZE_DP.dp))
            } else {
                Surface(
                    modifier = Modifier.size(SEARCH_ICON_SIZE_DP.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_tool_search), null, Modifier.size(18.dp))
                    }
                }
            }
            Text(
                target.displayName(androidx.compose.ui.platform.LocalContext.current),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchPermissionDialog(
    target: SearchTarget?,
    ready: Boolean,
    enabled: Boolean,
    timedOut: Boolean,
    requestedSettings: Boolean,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    onManual: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(stringResource(when {
                ready -> R.string.search_permission_ready
                enabled && timedOut -> R.string.search_connection_unavailable
                enabled -> R.string.search_connecting_title
                else -> R.string.search_permission_title
            }))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                target?.let { Text(it.displayName(androidx.compose.ui.platform.LocalContext.current), fontWeight = FontWeight.Bold) }
                Text(stringResource(when {
                    enabled && !ready && timedOut -> R.string.search_connection_unavailable_body
                    enabled && !ready -> R.string.search_connecting_body
                    else -> R.string.search_assist_description
                }))
                if (requestedSettings && !enabled) Text(stringResource(R.string.search_permission_waiting))
            }
        },
        confirmButton = {
            if (ready || !enabled || timedOut) TextButton(onClick = when {
                ready -> onContinue
                enabled -> onRetry
                else -> onSettings
            }) {
                Text(stringResource(when {
                    !ready && enabled -> R.string.search_connection_retry
                    !ready -> R.string.search_open_settings
                    target != null -> R.string.search_continue
                    else -> android.R.string.ok
                }))
            }
        },
        dismissButton = {
            TextButton(onClick = if (target != null) onManual else onDismiss) {
                Text(stringResource(if (target != null) R.string.search_manual else R.string.search_cancel))
            }
        },
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun SearchPreview() {
    ToolboxTheme {
        SearchScreen(
            keyword = "无线耳机",
            inputError = false,
            autoFocus = false,
            collapsedCategories = emptySet(),
            appIcons = emptyMap(),
            addedApps = builtInSearchApps,
            onKeywordChange = {},
            onTarget = {},
            onToggleCategory = {},
            onBack = {},
            onAssistSettings = {},
            onManageApps = {},
        )
    }
}
