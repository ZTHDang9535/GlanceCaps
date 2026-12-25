package com.robit.id.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun appDark(): Boolean = when (UiState.themeMode) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun RobitTheme(content: @Composable () -> Unit) {
    val dark = appDark()
    val ctx = LocalContext.current
    val scheme = when {
        isGlass() && dark -> darkColorScheme(
            primary = MiuixGlassDefaults.HyperBlue,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF172C52),
            onPrimaryContainer = Color(0xFFB3D1FF),
            secondary = MiuixGlassDefaults.HyperBlueSoft,
            tertiary = Color(0xFF38BDF8),
            background = Color(0xFF060912),
            onBackground = Color(0xFFF5F7FC),
            surface = Color(0xFF060912),
            onSurface = Color(0xFFF5F7FC),
            surfaceContainerLowest = Color(0xFF05070E),
            surfaceContainerLow = Color(0xFF0F131F),
            surfaceContainer = Color(0xFF181D2B),
            surfaceContainerHigh = Color(0xFF22283A),
            surfaceContainerHighest = Color(0xFF2D354B),
            onSurfaceVariant = Color(0xFFA0A9BE),
            outlineVariant = Color(0xFF2B3246),
        )
        isGlass() -> lightColorScheme(
            primary = MiuixGlassDefaults.HyperBlue,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDCE8FF),
            onPrimaryContainer = Color(0xFF0A3A8A),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFF0284C7),
            background = Color(0xFFEFF3FA),
            onBackground = Color(0xFF141824),
            surface = Color(0xFFEFF3FA),
            onSurface = Color(0xFF141824),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F9FD),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFE6ECF7),
            surfaceContainerHighest = Color(0xFFDCE3F0),
            onSurfaceVariant = Color(0xFF5C667A),
            outlineVariant = Color(0xFFD4DCEB),
        )
        isMiuix() && dark -> darkColorScheme(
            primary = Color(0xFF3482FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF1A2F52),
            onPrimaryContainer = Color(0xFF9EC5FF),
            secondary = Color(0xFF5E9BFF),
            tertiary = Color(0xFF38BDF8),
            background = Color(0xFF000000),
            onBackground = Color(0xFFF5F5F7),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFF5F5F7),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF141416),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF262629),
            surfaceContainerHighest = Color(0xFF323236),
            onSurfaceVariant = Color(0xFF98989D),
            outlineVariant = Color(0xFF2C2C2E),
        )
        isMiuix() -> lightColorScheme(
            primary = Color(0xFF3482FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE3EEFF),
            onPrimaryContainer = Color(0xFF0D47A1),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFF0284C7),
            background = Color(0xFFF7F7F7),
            onBackground = Color(0xFF1A1A1A),
            surface = Color(0xFFF7F7F7),
            onSurface = Color(0xFF1A1A1A),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFF0F0F2),
            surfaceContainerHighest = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0xFF6E6E73),
            outlineVariant = Color(0xFFE5E5EA),
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(
            primary = Color(0xFF6FE3A5),
            onPrimary = Color(0xFF00391F),
            primaryContainer = Color(0xFF00522F),
            onPrimaryContainer = Color(0xFF8CFFC0),
            tertiary = Color(0xFF7FD4F5),
            background = Color(0xFF111413),
            surface = Color(0xFF111413),
        )
        else -> lightColorScheme(
            primary = Color(0xFF00693A),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF8CFFC0),
            onPrimaryContainer = Color(0xFF00210F),
            tertiary = Color(0xFF006688),
            background = Color(0xFFF6FBF5),
            surface = Color(0xFFF6FBF5),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
