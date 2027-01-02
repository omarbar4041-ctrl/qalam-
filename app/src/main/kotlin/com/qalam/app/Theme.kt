package com.qalam.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Night mode darkens the whole interface and dims the page. */
object Ui {
    var night by mutableStateOf(false)

    /** A white bar with plain black pictures, and the same in the strips beside it. */
    var mono by mutableStateOf(false)
    /** The screen does not dim or lock while the app is open. */
    var awake by mutableStateOf(false)

    /** The first design: a full-width indigo bar. The newer one floats. */
    var classic by mutableStateOf(true)
}

/** The floating toolbar: white glass by day, deep slate by night. */
val BarColor: Color get() = when {
    Ui.mono -> Color.White
    Ui.classic -> if (Ui.night) Color(0xFF1C1F27) else Color(0xFFFFFFFF)
    Ui.night -> Color(0xFF1F2230)
    else -> Color.White
}
val BarContent: Color get() = when {
    Ui.mono -> Color(0xFF111111)
    Ui.classic -> if (Ui.night) Color(0xFFE8EAF0) else Color(0xFF111111)
    Ui.night -> Color(0xFFE9EAF3)
    else -> Color(0xFF23263A)
}
val Accent: Color get() = when {
    !Ui.classic -> Color(0xFF2E7D74)
    Ui.night -> Color(0xFF6FC2B8)
    else -> Color(0xFF2E7D74)
}

private val Light = lightColorScheme(
    primary = Color(0xFF4F5BD5), onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E4FF), onPrimaryContainer = Color(0xFF111A5E),
    secondaryContainer = Color(0xFFFFE0D8), onSecondaryContainer = Color(0xFF5A1B0A),
    background = Color(0xFFF1F3F9), onBackground = Color(0xFF1B1D29),
    surface = Color(0xFFF1F3F9), onSurface = Color(0xFF1B1D29),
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

/** White pages of the app, black words, one calm green for what is chosen. */
private val LightClassic = lightColorScheme(
    primary = Color(0xFF2E7D74), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEFEC), onPrimaryContainer = Color(0xFF0E322E),
    secondaryContainer = Color(0xFFDCEFEC), onSecondaryContainer = Color(0xFF0E322E),
    tertiary = Color(0xFF2E7D74),
    background = Color.White, onBackground = Color(0xFF111111),
    surface = Color.White, onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFF3F4F4), onSurfaceVariant = Color(0xFF333333),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF8F9F9), surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFF3F4F4),
    outline = Color(0xFF8A8F8E), outlineVariant = Color(0xFFE2E4E4),
)

@Composable
fun QalamTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (Ui.night) Dark else if (Ui.classic) LightClassic else Light,
    shapes = if (Ui.classic) Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(18.dp))
    else Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp)),
    content = content,
)
