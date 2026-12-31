package ru.nickstokes215.toastnotificationsblocker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode { SYSTEM, LIGHT, DARK, DYNAMIC }

val Ink = Color(0xFF12130F)
val Panel = Color(0xFF1C1E18)
val Panel2 = Color(0xFF26281F)
val Paper = Color(0xFFF3F1EA)
val Mist = Color(0xFFA3A194)
val Amber = Color(0xFFE0A23A)
val AmberInk = Color(0xFF1A1408)
val Line = Color(0xFF34362C)
val BlockedRed = Color(0xFFD4534E)
val AllowedGreen = Color(0xFF2E9B57)

private val Dark = darkColorScheme(
    primary = Amber,
    onPrimary = AmberInk,
    secondary = Color(0xFFC8C2B4),
    onSecondary = AmberInk,
    background = Ink,
    onBackground = Paper,
    surface = Panel,
    onSurface = Paper,
    surfaceVariant = Panel2,
    onSurfaceVariant = Mist,
    outline = Color(0xFF8C887C),
    error = BlockedRed,
    onError = Color.White,
)

private val Light = lightColorScheme(
    primary = Color(0xFF8A5A00),
    onPrimary = Color.White,
    secondary = Color(0xFF5C574E),
    onSecondary = Color.White,
    background = Color(0xFFF6F3EC),
    onBackground = Color(0xFF1A1814),
    surface = Color.White,
    onSurface = Color(0xFF1A1814),
    surfaceVariant = Color(0xFFE8E2D6),
    onSurfaceVariant = Color(0xFF5C574E),
    outline = Color(0xFF6F6A60),
    error = BlockedRed,
    onError = Color.White,
)

@Composable
fun ToastBlockerTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM, ThemeMode.DYNAMIC -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = when (mode) {
        ThemeMode.DYNAMIC -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> if (dark) Dark else Light
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
