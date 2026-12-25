package com.robit.id.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * HyperOS 4 glass material helpers inspired by compose-miuix-ui/miuix (miuix-glass).
 * Provides layered translucent surfaces, directional specular rim highlights, and
 * smooth squircle-like rounded geometry without requiring Kotlin 2.5 binary artifacts.
 */
object MiuixGlassDefaults {
    val CardRadius: Dp = 24.dp
    val PillRadius: Dp = 32.dp
    val ChipRadius: Dp = 18.dp
    val HyperBlue: Color = Color(0xFF2979FF)
    val HyperBlueSoft: Color = Color(0xFF5E9BFF)

    fun surfaceBrush(dark: Boolean, elevated: Boolean = false): Brush = if (dark) {
        Brush.verticalGradient(
            listOf(
                Color(if (elevated) 0xFF2C2D35 else 0xFF1F2026).copy(alpha = if (elevated) 0.78f else 0.70f),
                Color(if (elevated) 0xFF1B1C22 else 0xFF141519).copy(alpha = if (elevated) 0.86f else 0.78f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (elevated) 0.88f else 0.78f),
                Color(0xFFF2F5FC).copy(alpha = if (elevated) 0.76f else 0.68f)
            )
        )
    }

    fun rimBrush(dark: Boolean, accent: Boolean = false): Brush = when {
        accent && dark -> Brush.verticalGradient(
            listOf(
                HyperBlueSoft.copy(alpha = 0.65f),
                Color.White.copy(alpha = 0.14f)
            )
        )
        accent -> Brush.verticalGradient(
            listOf(
                HyperBlue.copy(alpha = 0.55f),
                Color.White.copy(alpha = 0.40f)
            )
        )
        dark -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.10f)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.95f),
                Color(0xFFCBD5E1).copy(alpha = 0.45f),
                Color.White.copy(alpha = 0.70f)
            )
        )
    }
}

@Composable
fun Modifier.miuixGlassSurface(
    shape: Shape = RoundedCornerShape(MiuixGlassDefaults.CardRadius),
    dark: Boolean = appDark(),
    elevated: Boolean = false,
    accentRim: Boolean = false,
    shadowElevation: Dp = if (elevated) 16.dp else 8.dp,
): Modifier = this
    .shadow(
        elevation = shadowElevation,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.08f),
        spotColor = (if (accentRim) MiuixGlassDefaults.HyperBlue else Color.Black)
            .copy(alpha = if (dark) 0.40f else 0.12f)
    )
    .clip(shape)
    .background(MiuixGlassDefaults.surfaceBrush(dark, elevated))
    .border(
        width = if (accentRim) 1.dp else 0.85.dp,
        brush = MiuixGlassDefaults.rimBrush(dark, accentRim),
        shape = shape
    )
