package com.robit.id.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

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
        isMiuix() && dark -> darkColorScheme(
            primary = Color(0xFF3482FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF1A2F52),
            onPrimaryContainer = Color(0xFF9EC5FF),
            secondary = Color(0xFF5E9BFF),
            tertiary = Color(0xFF3482FF),
            background = Color(0xFF000000),
            onBackground = Color(0xFFF5F5F7),
            surface = Color(0xFF000000),
            onSurface = Color(0xFFF5F5F7),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF141416),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF262629),
            surfaceContainerHighest = Color(0xFF323236),
            onSurfaceVariant = Color(0xFF8E8E93),
            outlineVariant = Color(0xFF2C2C2E),
        )
        isMiuix() -> lightColorScheme(
            primary = Color(0xFF3482FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE3EEFF),
            onPrimaryContainer = Color(0xFF0D47A1),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFF3482FF),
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

    if (isGlass()) {
        val miuixColors = if (dark) miuixDarkColorScheme() else miuixLightColorScheme()
        MiuixTheme(colors = miuixColors) {
            MaterialTheme(colorScheme = scheme, content = content)
        }
    } else {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
