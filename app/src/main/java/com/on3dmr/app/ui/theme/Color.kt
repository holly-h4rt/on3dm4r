package com.on3dmr.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Brand palette: purple chrome, flat gray list rows, warm yellow tab marker.
val On3DmrPurple = Color(0xFF5D35B0)
val On3DmrPurpleDark = Color(0xFF45208C)
val On3DmrGreen = Color(0xFF2E9E5B)
val On3DmrAmber = Color(0xFFF2A33C)
val On3DmrRed = Color(0xFFD64545)
val On3DmrYellow = Color(0xFFFFC107)

val LightColors = lightColorScheme(
    primary = On3DmrPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE4FA),
    onPrimaryContainer = Color(0xFF2A1450),
    secondary = On3DmrGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF3E6),
    onSecondaryContainer = Color(0xFF0B3D22),
    tertiary = On3DmrAmber,
    onTertiary = Color(0xFF3D2600),
    tertiaryContainer = Color(0xFFFFF0D9),
    onTertiaryContainer = Color(0xFF3D2600),
    background = Color(0xFFF6F5F8),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE2E2E2),
    onSurfaceVariant = Color(0xFF5B5963),
    outline = Color(0xFF8A8794),
    outlineVariant = Color(0xFFE3DFE8),
    error = On3DmrRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val DarkColors = darkColorScheme(
    primary = Color(0xFFCDB8FF),
    onPrimary = Color(0xFF341A6B),
    primaryContainer = Color(0xFF4C278F),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFF7BD9A1),
    onSecondary = Color(0xFF00391C),
    secondaryContainer = Color(0xFF14522F),
    onSecondaryContainer = Color(0xFFB8F5D0),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Color(0xFF402A00),
    tertiaryContainer = Color(0xFF5C3E00),
    onTertiaryContainer = Color(0xFFFFE0AE),
    background = Color(0xFF121016),
    onBackground = Color(0xFFE7E0EA),
    surface = Color(0xFF1A1720),
    onSurface = Color(0xFFE7E0EA),
    surfaceVariant = Color(0xFF2B2733),
    onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF958F9F),
    outlineVariant = Color(0xFF3A3542),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)
