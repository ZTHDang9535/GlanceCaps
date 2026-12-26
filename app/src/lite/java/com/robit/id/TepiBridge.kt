package com.robit.id

import android.content.Context
import androidx.compose.runtime.Composable

/**
 * No-op bridge for the `lite` (HyperOS-only) flavor where `:tepi` is not bundled.
 */
object TepiBridge {
    const val AVAILABLE: Boolean = false

    fun openMain(ctx: Context) {}
    fun openCheck(ctx: Context) {}
    fun openTour(ctx: Context) {}

    @Composable
    fun EmbeddedPanel() {}
}
