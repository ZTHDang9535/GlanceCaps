package com.robit.id.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.material.GlassShape

/**
 * Provides the active Miuix LayerBackdrop so floating HyperOS 4 glass bars
 * (GlassNavigationBar, floating engine bar, etc.) refract live scrolled content.
 */
val LocalMiuixBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * Official neutral HyperOS 4 accent and surface tokens (paired with miuix-glass).
 */
object MiuixGlassDefaults {
    val CardRadius: Dp = 20.dp
    val PillRadius: Dp = 32.dp
    val HyperBlue: Color = Color(0xFF3482FF)
}

@Composable
fun RealGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MiuixGlassDefaults.CardRadius,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        content = content
    )
}

@Composable
fun Modifier.miuixGlassSurface(
    shape: Shape = RoundedCornerShape(MiuixGlassDefaults.PillRadius),
    dark: Boolean = appDark(),
    elevated: Boolean = false,
    accentRim: Boolean = false,
    shadowElevation: Dp = 0.dp,
): Modifier {
    val backdrop = LocalMiuixBackdrop.current
    val radius = when (shape) {
        is RoundedCornerShape -> MiuixGlassDefaults.PillRadius
        else -> MiuixGlassDefaults.CardRadius
    }
    return if (backdrop != null) {
        val c = androidx.compose.foundation.shape.CornerSize(radius)
        this.glass(
            backdrop = backdrop,
            shape = GlassShape(c, c, c, c),
        )
    } else {
        this
    }
}
