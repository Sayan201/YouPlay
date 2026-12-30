/*
 * Adapted from Yahel0506/Auden (GPL-3.0), originally after UiUi (https://github.com/ktiays/UiUi, MIT).
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** A scalar spring that keeps its velocity across retargets. */
class FlexSpring(var value: Float) {
    var velocity: Float = 0f
        private set

    fun snap(to: Float) {
        value = to
        velocity = 0f
    }

    /** Advances [seconds] toward [target] using the closed-form damped harmonic solution. */
    fun advance(seconds: Float, target: Float, response: Float, damping: Float) {
        if (seconds <= 0f || response <= 0f) return
        val omega = 2f * PI.toFloat() / response
        val from = value - target
        if (damping >= 1f) {
            val b = velocity + omega * from
            val decay = exp(-omega * seconds)
            value = target + (from + b * seconds) * decay
            velocity = (b - omega * (from + b * seconds)) * decay
        } else {
            val clampedDamping = damping.coerceAtLeast(0.01f)
            val pull = clampedDamping * omega
            val ring = omega * sqrt(1f - clampedDamping * clampedDamping)
            val b = (velocity + pull * from) / ring
            val decay = exp(-pull * seconds)
            val c = cos(ring * seconds)
            val s = sin(ring * seconds)
            value = target + (from * c + b * s) * decay
            velocity = ((b * ring - pull * from) * c - (from * ring + pull * b) * s) * decay
        }
    }

    fun push(by: Float) {
        velocity += by
    }

    fun restsAt(target: Float, within: Float): Boolean =
        abs(value - target) < within && abs(velocity) < within * 10f
}
