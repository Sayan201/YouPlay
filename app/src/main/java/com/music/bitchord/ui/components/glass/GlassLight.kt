/*
 * Copyright (C) 2026 ozyern and contributors <https://github.com/ozyern/exhale>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.music.bitchord.ui.components.glass

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

/**
 * Where the light falling on glass comes from, in degrees (matching the
 * highlight shader's convention: `45f` is the resting top-left light).
 * Tilting the device moves the specular corners around every glass rim.
 * Read only inside draw / highlight lambdas so moving the phone never
 * triggers recomposition.
 */
val LocalGlassLight = staticCompositionLocalOf<() -> Float> { RestingLight }

private val RestingLight: () -> Float = { GlassLightRestAngle }

/** The light's resting angle: top-left specular highlight. */
const val GlassLightRestAngle = 45f

/**
 * Live tilt-reactive light angle following gravity (or accelerometer fallback)
 * while the app is resumed. Stays at [GlassLightRestAngle] when disabled,
 * when system animations are off, when battery saver is active, or on devices
 * without a gravity/accelerometer sensor.
 */
@Composable
fun rememberGlassLight(enabled: Boolean): () -> Float {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val angle = remember { mutableFloatStateOf(GlassLightRestAngle) }
    val reducedMotion = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
    val batterySaver = rememberBatterySaver()
    val live = enabled && !reducedMotion && !batterySaver

    DisposableEffect(context, lifecycle, live) {
        if (!live) {
            angle.floatValue = GlassLightRestAngle
            return@DisposableEffect onDispose { }
        }
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensors == null || gravity == null) {
            return@DisposableEffect onDispose { }
        }
        var smoothed = GlassLightRestAngle
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val roll = (event.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                val pitch = ((event.values[1] / SensorManager.GRAVITY_EARTH) - RestingPitch).coerceIn(-1f, 1f)
                val target = GlassLightRestAngle + roll * RollSwing - pitch * PitchSwing
                smoothed += (target - smoothed) * Smoothing
                // Redraw rims only on visible movement so a resting phone costs nothing.
                if (abs(smoothed - angle.floatValue) >= MinStep) {
                    angle.floatValue = smoothed
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun start() = sensors.registerListener(listener, gravity, SensorManager.SENSOR_DELAY_UI)
        fun stop() = sensors.unregisterListener(listener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    return remember(angle) { { angle.floatValue } }
}

@Composable
private fun rememberBatterySaver(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    var saving by remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        if (power == null) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                saving = power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return saving
}

/** How far the light swings with full side-to-side tilt, and forward tilt, in degrees. */
private const val RollSwing = 40f
private const val PitchSwing = 15f

/** Phone held to read leans back ~35 degrees: resting neutral pitch. */
private const val RestingPitch = 0.57f

/** Low-pass smoothing per sample at ~60 Hz: steady light, no jitter. */
private const val Smoothing = 0.12f

/** Minimum angle delta (degrees) required to publish a redraw. */
private const val MinStep = 0.4f
