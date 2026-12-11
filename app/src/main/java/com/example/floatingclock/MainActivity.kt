package com.example.floatingclock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Typography
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val backupFeedback = SnackbarHostState()
    private var exporting by mutableStateOf(false)
    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportBackup(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                Box(Modifier.fillMaxSize()) {
                    ToolboxScreen(
                        onClockClick = { startActivity(Intent(this@MainActivity, ClockActivity::class.java)) },
                        onSearchClick = { startActivity(Intent(this@MainActivity, SearchActivity::class.java)) },
                        onShoppingClick = { startActivity(Intent(this@MainActivity, ShoppingActivity::class.java)) },
                        onHourglassClick = { startActivity(Intent(this@MainActivity, HourglassActivity::class.java)) },
                        onRoutinesClick = { startActivity(Intent(this@MainActivity, RoutinesActivity::class.java)) },
                        onExchangeClick = { startActivity(Intent(this@MainActivity, ExchangeActivity::class.java)) },
                        onDietClick = { startActivity(Intent(this@MainActivity, DietActivity::class.java)) },
                        exporting = exporting,
                        onBackupClick = ::chooseBackupLocation,
                    )
                    SnackbarHost(
                        hostState = backupFeedback,
                        modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding(),
                    )
                }
            }
        }
    }

    private fun chooseBackupLocation() {
        try {
            createBackup.launch(getString(R.string.toolbox_backup_filename, LocalDate.now().toString()))
        } catch (exception: ActivityNotFoundException) {
            showBackupError(exception)
        }
    }

    private fun exportBackup(destination: Uri) {
        if (exporting) return
        exporting = true
        lifecycleScope.launch {
            try {
                ToolboxBackup.export(applicationContext, destination)
                showBackupFeedback(R.string.toolbox_backup_saved)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                showBackupError(exception)
            } finally {
                exporting = false
            }
        }
    }

    private fun showBackupFeedback(message: Int) {
        backupFeedback.currentSnackbarData?.dismiss()
        lifecycleScope.launch { backupFeedback.showSnackbar(getString(message)) }
    }

    private fun showBackupError(exception: Exception) {
        Log.w("MainActivity", "Toolbox backup export failed", exception)
        showBackupFeedback(R.string.toolbox_backup_error)
    }
}

internal fun ComponentActivity.enableToolboxEdgeToEdge() {
    val lightBars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
}

@Composable
internal fun ToolboxTheme(content: @Composable () -> Unit) {
    val typography = Typography()
    MaterialTheme(
        typography = typography.copy(
            headlineSmall = typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            titleLarge = typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
        ),
        colorScheme = lightColorScheme(
            primary = colorResource(R.color.tool_primary),
            onPrimary = colorResource(R.color.white),
            background = colorResource(R.color.paper),
            onBackground = colorResource(R.color.ink),
            surface = colorResource(R.color.tool_surface),
            onSurface = colorResource(R.color.ink),
            surfaceVariant = colorResource(R.color.paper_deep),
            onSurfaceVariant = colorResource(R.color.muted),
            outline = colorResource(R.color.muted),
            outlineVariant = colorResource(R.color.tool_outline),
            secondary = colorResource(R.color.tool_primary),
            secondaryContainer = colorResource(R.color.paper_deep),
            onSecondaryContainer = colorResource(R.color.ink),
            primaryContainer = colorResource(R.color.paper_deep),
            onPrimaryContainer = colorResource(R.color.ink),
            surfaceContainer = colorResource(R.color.tool_surface),
        ),
        content = content,
    )
}

@Composable
private fun ToolboxScreen(
    onClockClick: () -> Unit,
    onSearchClick: () -> Unit,
    onShoppingClick: () -> Unit,
    onHourglassClick: () -> Unit,
    onRoutinesClick: () -> Unit,
    onExchangeClick: () -> Unit,
    onDietClick: () -> Unit,
    exporting: Boolean,
    onBackupClick: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val minimumTileWidth = 94.dp * fontScale
            val gap = 12.dp
            val columns = ((minOf(maxWidth, 560.dp) + gap) / (minimumTileWidth + gap))
                .toInt().coerceIn(1, 3)
            val tiles = listOf(
                Triple(R.string.clock_tool, R.drawable.ic_tool_clock, onClockClick),
                Triple(R.string.search_tool, R.drawable.ic_tool_search, onSearchClick),
                Triple(R.string.shopping_tool, R.drawable.ic_tool_shopping, onShoppingClick),
                Triple(R.string.hourglass_title, R.drawable.ic_tool_hourglass, onHourglassClick),
                Triple(R.string.routines_title, R.drawable.ic_tool_routines, onRoutinesClick),
                Triple(R.string.exchange_title, R.drawable.ic_tool_exchange, onExchangeClick),
                Triple(R.string.diet_title, R.drawable.ic_tool_diet, onDietClick),
            )
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_tool_box), null, Modifier.size(24.dp))
                    Text(
                        stringResource(R.string.toolbox_title),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    OutlinedButton(
                        onClick = onBackupClick,
                        enabled = !exporting,
                        modifier = Modifier.widthIn(max = 152.dp).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(if (exporting) R.string.toolbox_backup_exporting else R.string.toolbox_backup_export))
                    }
                }
                tiles.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        group.forEach { (label, icon, onClick) ->
                            ToolTile(label, icon, onClick, Modifier.weight(1f))
                        }
                        repeat(columns - group.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolTile(label: Int, icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 96.dp),
        shape = MaterialTheme.shapes.medium,
        border = toolboxCardBorder(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(icon), null, Modifier.size(28.dp))
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 320, fontScale = 1.6f)
@Composable
private fun ToolboxPreview() {
    ToolboxTheme {
        ToolboxScreen(
            onClockClick = {}, onSearchClick = {}, onShoppingClick = {}, onHourglassClick = {},
            onRoutinesClick = {}, onExchangeClick = {}, onDietClick = {}, exporting = false, onBackupClick = {},
        )
    }
}
