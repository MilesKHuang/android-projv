package com.projv.demo.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * proJV 的配色准则（application/projv_files/theme/projv.json 的同一张表）。
 * 名字与主题文件一一对应，方便对照；Material3 的槽位从这里派生。
 */
object ProjvPalette {
    val windowBg = Color(0xFF12131A)
    val menuBarBg = Color(0xFF171926)
    val frameBg = Color(0xFF1B1D28)
    val childBg = Color(0xFF14151D)
    val hovered = Color(0xFF24283B)
    val border = Color(0xFF2C3050)
    val text = Color(0xFFC0CAF5)
    val textDisabled = Color(0xFF7A86A8)
    val accent = Color(0xFF7AA2F7)       // phaseStreaming
    val tools = Color(0xFF2AC3DE)        // phaseExecutingTools
    val warn = Color(0xFFE0AF68)         // phaseAwaitApproval
    val error = Color(0xFFF7768E)        // phaseError
    val done = Color(0xFF9ECE6A)         // todoDone
    val purple = Color(0xFFBB9AF7)       // mdQuoteBar
    val cyan = Color(0xFF7DCFFF)         // mdCode / toolTitleColor
    val mdH1 = Color(0xFFE5ECFF)
    val mdH2 = Color(0xFFC0CAF5)
    val mdH3 = Color(0xFFA9B1D6)
    val bubbleUser = Color(0xFF232B4A)
    val bubbleAssistant = Color(0xFF1D202E)
    val bubbleSystem = Color(0xFF15171F)
    val toolBg = Color(0xFF171926)
    val reasoningBg = Color(0xFF22253C)
    val reasoningText = Color(0xFFC9B6F5)
}

private val ProjvScheme = darkColorScheme(
    primary = ProjvPalette.accent,
    onPrimary = ProjvPalette.windowBg,
    primaryContainer = ProjvPalette.bubbleUser,
    onPrimaryContainer = ProjvPalette.text,
    secondary = ProjvPalette.tools,
    onSecondary = ProjvPalette.windowBg,
    secondaryContainer = ProjvPalette.frameBg,
    onSecondaryContainer = ProjvPalette.text,
    tertiary = ProjvPalette.purple,
    onTertiary = ProjvPalette.windowBg,
    background = ProjvPalette.windowBg,
    onBackground = ProjvPalette.text,
    surface = ProjvPalette.frameBg,
    onSurface = ProjvPalette.text,
    surfaceVariant = ProjvPalette.childBg,
    onSurfaceVariant = ProjvPalette.textDisabled,
    surfaceContainerLowest = ProjvPalette.windowBg,
    surfaceContainerLow = ProjvPalette.childBg,
    surfaceContainer = ProjvPalette.frameBg,
    surfaceContainerHigh = ProjvPalette.hovered,
    surfaceContainerHighest = ProjvPalette.hovered,
    scrim = Color(0xCC12131A),
    outline = ProjvPalette.border,
    outlineVariant = ProjvPalette.border,
    error = ProjvPalette.error,
    onError = ProjvPalette.windowBg,
)

@Composable
fun ProjvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ProjvScheme, content = content)
}
