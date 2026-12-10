package com.example.floatingclock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate

private val moduleColors = listOf(
    Color(0xFF516F93), Color(0xFF55867E), Color(0xFFAB7856), Color(0xFF806B99),
    Color(0xFF9D6676), Color(0xFF757E53), Color(0xFF527F94), Color(0xFF8C7259),
)

@Composable
internal fun HourglassDayCharts(day: HourglassDay, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shape = MaterialTheme.shapes.medium
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.hourglass_day_total), style = MaterialTheme.typography.labelLarge)
                Text(hourglassDuration(context, day.duration), style = MaterialTheme.typography.headlineSmall)
            }
        }
        Surface(shape = shape, border = toolboxCardBorder()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.hourglass_module_times), style = MaterialTheme.typography.titleMedium)
                ModuleBars(day.modules)
            }
        }
        Surface(shape = shape, border = toolboxCardBorder()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.hourglass_shares), style = MaterialTheme.typography.titleMedium)
                ModuleShares(day)
            }
        }
    }
}

@Composable
private fun ModuleBars(modules: List<HourglassModuleTime>) {
    if (modules.isEmpty()) return
    val maxDuration = modules.maxOf { it.duration }.coerceAtLeast(1L)
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = modules.size.coerceAtMost(3)
        val barWidth = ((maxWidth - 8.dp * (columns - 1)) / columns).coerceAtLeast(76.dp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            itemsIndexed(modules, key = { _, item -> item.module }) { index, item ->
                Column(
                    Modifier.width(barWidth),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(hourglassDuration(context, item.duration), style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center)
                    Box(
                        Modifier.width(30.dp)
                            .height((88.dp * (item.duration.toDouble() / maxDuration).toFloat()).coerceAtLeast(1.dp))
                            .background(moduleColors[index % moduleColors.size], RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)),
                    )
                    Text(item.module, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ModuleShares(day: HourglassDay) {
    if (day.duration <= 0L) return
    val percent = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }
    // The text legend supplies the same information for screen readers.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(80.dp)) {
            var start = -90f
            day.modules.forEachIndexed { index, item ->
                val sweep = (360.0 * item.duration / day.duration).toFloat()
                drawArc(moduleColors[index % moduleColors.size], start, sweep, useCenter = true)
                start += sweep
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            day.modules.forEachIndexed { index, item ->
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).background(moduleColors[index % moduleColors.size], CircleShape))
                    Text(item.module, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Text(percent.format(item.duration.toDouble() / day.duration), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun HourglassDayChartsPreview() = ToolboxTheme {
    HourglassDayCharts(
        HourglassDay(
            LocalDate.of(2026, 12, 1),
            listOf(
                HourglassModuleTime("社媒", 4_800_000L),
                HourglassModuleTime("游戏", 3_300_000L),
                HourglassModuleTime("阅读", 1_500_000L),
            ),
        ),
        Modifier.padding(16.dp),
    )
}
