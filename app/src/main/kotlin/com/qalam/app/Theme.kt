package com.qalam.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The editor's top bar stays this deep indigo in both themes. */
val BarColor = Color(0xFF232946)
val BarContent = Color(0xFFF2F3F8)
val Accent = Color(0xFFFF7A59)

private val Light = lightColorScheme(
    primary = Color(0xFF3D4DB7), onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E4FF), onPrimaryContainer = Color(0xFF111A5E),
    secondaryContainer = Color(0xFFFFE0D8), onSecondaryContainer = Color(0xFF5A1B0A),
    background = Color.White, onBackground = Color(0xFF1B1D29),
    surface = Color.White, onSurface = Color(0xFF1B1D29),
    surfaceVariant = Color(0xFFF1F2F7), onSurfaceVariant = Color(0xFF555A70),
    surfaceContainer = Color(0xFFF6F7FB), surfaceContainerHigh = Color.White,
    outline = Color(0xFF8B90A5), outlineVariant = Color(0xFFDDDFE9),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFBAC3FF), onPrimary = Color(0xFF111A5E),
    primaryContainer = Color(0xFF333F94), onPrimaryContainer = Color(0xFFE0E4FF),
    secondaryContainer = Color(0xFF6E2D1A), onSecondaryContainer = Color(0xFFFFE0D8),
    background = Color(0xFF12131A), onBackground = Color(0xFFE5E6EE),
    surface = Color(0xFF12131A), onSurface = Color(0xFFE5E6EE),
    surfaceVariant = Color(0xFF262836), onSurfaceVariant = Color(0xFFBFC2D4),
    surfaceContainer = Color(0xFF1B1D27), surfaceContainerHigh = Color(0xFF232532),
    outline = Color(0xFF8B90A5), outlineVariant = Color(0xFF363949),
)

@Composable
fun QalamTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Dark else Light,
    shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(18.dp)),
    content = content,
)
