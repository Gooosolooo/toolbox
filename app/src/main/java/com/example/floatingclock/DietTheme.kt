package com.example.floatingclock

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 饮食模块使用白色背景和低饱和薄荷色操作按钮。 */
@Composable
internal fun DietTheme(content: @Composable () -> Unit) {
    ToolboxTheme {
        val white = Color.White
        val sage = Color(0xFF506D63)
        val ink = Color(0xFF303B36)
        val muted = Color(0xFF68736D)
        val paleMint = Color(0xFFE5EEEA)
        val selectedMint = Color(0xFFC9DBD2)
        val scheme = MaterialTheme.colorScheme.copy(
            primary = sage,
            onPrimary = white,
            primaryContainer = paleMint,
            onPrimaryContainer = ink,
            secondary = sage,
            onSecondary = white,
            secondaryContainer = selectedMint,
            onSecondaryContainer = ink,
            background = white,
            onBackground = ink,
            surface = white,
            onSurface = ink,
            surfaceVariant = Color(0xFFF5F5F4),
            onSurfaceVariant = muted,
            outline = Color(0xFF929F98),
            outlineVariant = Color(0xFFDEE5E1),
            surfaceTint = Color.Transparent,
            surfaceBright = white,
            surfaceDim = Color(0xFFF0EFED),
            surfaceContainerLowest = white,
            surfaceContainerLow = white,
            surfaceContainer = white,
            surfaceContainerHigh = white,
            surfaceContainerHighest = Color(0xFFF5F5F4),
            inverseSurface = ink,
            inverseOnSurface = white,
            inversePrimary = Color(0xFFBED6CA),
        )
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
internal fun DietButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
        content = content,
    )
}

@Composable
internal fun DietOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DietPageSelector(labels: List<String>, selectedIndex: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                modifier = Modifier.heightIn(min = 48.dp),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.secondaryContainer,
                    activeContentColor = colors.onSecondaryContainer,
                    inactiveContainerColor = colors.surface,
                    inactiveContentColor = colors.onSurfaceVariant,
                    activeBorderColor = colors.outline,
                    inactiveBorderColor = colors.outlineVariant,
                ),
            ) {
                Text(label)
            }
        }
    }
}

@Composable
internal fun DietDialogAction(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    destructive: Boolean = false, content: @Composable () -> Unit) {
    if (destructive) {
        ToolboxDialogAction(onClick, modifier, enabled, destructive = true, content)
    } else {
        DietButton(onClick, modifier, enabled) { content() }
    }
}

@Composable
internal fun DietDialogDismiss(onClick: () -> Unit, content: @Composable () -> Unit) {
    DietOutlinedButton(onClick) { content() }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Preview(showBackground = true, widthDp = 320, heightDp = 640, fontScale = 1.6f)
@Composable
private fun DietThemePreview() {
    DietTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolboxTopBar("饮食", {})
                DietPageSelector(listOf("食品库", "菜谱"), 0, true) {}
                ToolboxActionPair(first = { modifier ->
                    DietButton({}, modifier) { Text("导入食品") }
                }, second = { modifier ->
                    DietOutlinedButton({}, modifier) { Text("管理 tag") }
                })
                ToolboxStatusCard("还没有食品，点击“导入食品”录入。")
                DietButton({}) { Text("预览") }
            }
        }
    }
}
