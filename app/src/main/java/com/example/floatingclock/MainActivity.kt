package com.example.floatingclock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    private var exporting by mutableStateOf(false)
    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportBackup(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        setContent {
            ToolboxTheme {
                ToolboxScreen(
                    onClockClick = { startActivity(Intent(this, ClockActivity::class.java)) },
                    onSearchClick = { startActivity(Intent(this, SearchActivity::class.java)) },
                    onShoppingClick = { startActivity(Intent(this, ShoppingActivity::class.java)) },
                    onHourglassClick = { startActivity(Intent(this, HourglassActivity::class.java)) },
                    onRoutinesClick = { startActivity(Intent(this, RoutinesActivity::class.java)) },
                    exporting = exporting,
                    onBackupClick = ::chooseBackupLocation,
                )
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
                Toast.makeText(this@MainActivity, R.string.toolbox_backup_saved, Toast.LENGTH_SHORT).show()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                showBackupError(exception)
            } finally {
                exporting = false
            }
        }
    }

    private fun showBackupError(exception: Exception) {
        Log.w("MainActivity", "Toolbox backup export failed", exception)
        Toast.makeText(this, R.string.toolbox_backup_error, Toast.LENGTH_LONG).show()
    }
}

internal fun ComponentActivity.enableToolboxEdgeToEdge() {
    val lightBars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
}

@Composable
internal fun ToolboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = colorResource(R.color.tool_primary),
            onPrimary = colorResource(R.color.white),
            background = colorResource(R.color.paper),
            onBackground = colorResource(R.color.ink),
            surface = colorResource(R.color.tool_surface),
            onSurface = colorResource(R.color.ink),
            surfaceVariant = colorResource(R.color.paper_deep),
            onSurfaceVariant = colorResource(R.color.muted),
            outline = colorResource(R.color.tool_outline),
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
    exporting: Boolean,
    onBackupClick: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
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
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = onBackupClick, enabled = !exporting) {
                    Text(stringResource(if (exporting) R.string.toolbox_backup_exporting else R.string.toolbox_backup_export))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolTile(R.string.clock_tool, R.drawable.ic_tool_clock, onClockClick, Modifier.weight(1f))
                ToolTile(R.string.search_tool, R.drawable.ic_tool_search, onSearchClick, Modifier.weight(1f))
                ToolTile(R.string.shopping_tool, R.drawable.ic_tool_shopping, onShoppingClick, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolTile(R.string.hourglass_title, R.drawable.ic_tool_hourglass, onHourglassClick, Modifier.weight(1f))
                ToolTile(R.string.routines_title, R.drawable.ic_tool_routines, onRoutinesClick, Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ToolTile(label: Int, icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(1f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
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
@Composable
private fun ToolboxPreview() {
    ToolboxTheme {
        ToolboxScreen(
            onClockClick = {}, onSearchClick = {}, onShoppingClick = {}, onHourglassClick = {},
            onRoutinesClick = {}, exporting = false, onBackupClick = {},
        )
    }
}
