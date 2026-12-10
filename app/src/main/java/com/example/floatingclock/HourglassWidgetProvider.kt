package com.example.floatingclock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class HourglassWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { render(context, manager, it) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        HourglassStore.get(context).removeWidgetModules(appWidgetIds)
    }

    internal companion object {
        private val cells = intArrayOf(
            R.id.hourglass_widget_module_one, R.id.hourglass_widget_module_two,
            R.id.hourglass_widget_module_three, R.id.hourglass_widget_module_four,
        )

        fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val selected = HourglassStore.get(context).widgetModules(widgetId)
            val views = RemoteViews(context.packageName, R.layout.hourglass_widget)
            cells.forEachIndexed { index, id ->
                val module = selected.getOrNull(index)
                views.setTextViewText(id, module.orEmpty())
                if (module != null) {
                    val start = Intent(context, HourglassActivity::class.java)
                        .setData(widgetUri(widgetId, "module", index))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(HourglassActivity.EXTRA_WIDGET_MODULE, module)
                    views.setOnClickPendingIntent(id, pending(context, start))
                } else {
                    views.setOnClickPendingIntent(id, null)
                }
            }
            val configure = Intent(context, HourglassWidgetConfigurationActivity::class.java)
                .setData(widgetUri(widgetId, "configure"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            views.setOnClickPendingIntent(R.id.hourglass_widget_configure, pending(context, configure))
            manager.updateAppWidget(widgetId, views)
        }

        private fun widgetUri(widgetId: Int, action: String, slot: Int? = null): Uri =
            Uri.Builder().scheme("toolbox").authority("hourglass-widget")
                .appendPath(widgetId.toString()).appendPath(action)
                .apply { if (slot != null) appendPath(slot.toString()) }
                .build()

        private fun pending(context: Context, intent: Intent): PendingIntent =
            PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class HourglassWidgetConfigurationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, HourglassWidgetProvider::class.java)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || manager.getAppWidgetInfo(widgetId)?.provider != provider) {
            finish()
            return
        }
        val store = HourglassStore.get(this)
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                val modules by store.modules.collectAsStateWithLifecycle()
                var selection by rememberSaveable { mutableStateOf(ArrayList(store.widgetModules(widgetId))) }
                HourglassWidgetConfiguration(
                    modules = modules,
                    selected = selection,
                    onBack = ::finish,
                    onToggle = { module ->
                        selection = ArrayList(
                            if (module in selection) selection - module
                            else if (selection.size < MAX_WIDGET_MODULES) selection + module
                            else selection
                        )
                    },
                    onSave = {
                        store.saveWidgetModules(widgetId, selection)
                        HourglassWidgetProvider.render(this, manager, widgetId)
                        setResult(RESULT_OK, result)
                        finish()
                    },
                )
            }
        }
    }
}

private const val MAX_WIDGET_MODULES = 4

@Composable
private fun HourglassWidgetConfiguration(
    modules: List<String>,
    selected: List<String>,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.search_back))
                }
                Text(stringResource(R.string.hourglass_widget_select), style = MaterialTheme.typography.titleLarge)
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.hourglass_widget_limit), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.hourglass_widget_selection, selected.size))
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(modules, key = { it }) { module ->
                    val checked = module in selected
                    Surface(shape = RoundedCornerShape(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(
                                    value = checked,
                                    enabled = checked || selected.size < MAX_WIDGET_MODULES,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(module) },
                                )
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Checkbox(checked, onCheckedChange = null)
                            Text(module, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            Button(
                onClick = onSave,
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.hourglass_widget_save))
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun HourglassWidgetConfigurationPreview() = ToolboxTheme {
    HourglassWidgetConfiguration(listOf("社媒", "游戏", "阅读", "视频"), listOf("社媒", "阅读"), {}, {}, {})
}
