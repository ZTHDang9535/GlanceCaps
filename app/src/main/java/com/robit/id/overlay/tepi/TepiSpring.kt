/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import kotlin.math.abs

/**
 * Damped spring physics matching Tepi's tactile capsule transitions.
 */
class TepiSpring(
    var value: Float,
    private val eps: Float,
    var stiffness: Float = 380f,
    var damping: Float = 32f,
) {
    var target: Float = value
    var velocity: Float = 0f
        private set

    fun step(dt: Float): Boolean {
        var remaining = dt.coerceIn(0f, 0.05f)
        while (remaining > 0f) {
            val h = minOf(remaining, 1f / 240f)
            velocity += (stiffness * (target - value) - damping * velocity) * h
            value += velocity * h
            remaining -= h
        }
        if (abs(target - value) < eps && abs(velocity) < eps * 10f) {
            value = target
            velocity = 0f
            return false
        }
        return true
    }

    fun snap(x: Float) {
        value = x
        target = x
        velocity = 0f
    }

    fun push(speed: Float) {
        velocity += speed
    }

    fun to(x: Float, tune: TepiTune) {
        target = x
        stiffness = tune.stiffness
        damping = tune.damping
    }
}

data class TepiTune(val stiffness: Float, val damping: Float) {
    companion object {
        val OPEN = TepiTune(stiffness = 380f, damping = 28f)
        val CLOSE = TepiTune(stiffness = 460f, damping = 36f)
        val COMPACT = TepiTune(stiffness = 420f, damping = 31f)
        val SNAPPY = TepiTune(stiffness = 520f, damping = 34f)
    }
}
