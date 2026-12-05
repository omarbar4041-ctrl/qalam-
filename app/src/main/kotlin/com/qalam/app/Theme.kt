package com.qalam.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// ink teal with a warm saffron accent, on paper-like surfaces
private val Light = lightColorScheme(
    primary = Color(0xFF0F5C63), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBEC), onPrimaryContainer = Color(0xFF00363B),
    secondary = Color(0xFFA8641A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE3BD), onSecondaryContainer = Color(0xFF4A2A00),
    background = Color(0xFFF8F5EF), onBackground = Color(0xFF1D2426),
    surface = Color(0xFFF8F5EF), onSurface = Color(0xFF1D2426),
    surfaceVariant = Color(0xFFECE7DD), onSurfaceVariant = Color(0xFF4A5355),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    outline = Color(0xFF8A9496), outlineVariant = Color(0xFFD9D3C7),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD0D6), onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0B474D), onPrimaryContainer = Color(0xFFCDEBEC),
    secondary = Color(0xFFF2BC72), onSecondary = Color(0xFF4A2A00),
    secondaryContainer = Color(0xFF5E3A0A), onSecondaryContainer = Color(0xFFFFE3BD),
    background = Color(0xFF121819), onBackground = Color(0xFFE4EAEB),
    surface = Color(0xFF121819), onSurface = Color(0xFFE4EAEB),
    surfaceVariant = Color(0xFF263032), onSurfaceVariant = Color(0xFFBCC7C9),
    surfaceContainer = Color(0xFF1C2425), surfaceContainerHigh = Color(0xFF232C2E),
    outline = Color(0xFF879294), outlineVariant = Color(0xFF354042),
)

@Composable
fun QalamTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Dark else Light,
    shapes = Shapes(
        small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp),
    ),
    content = content,
)
