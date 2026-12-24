package com.ozyern.exhale.ui.component.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

/**
 * Where the light falling on glass comes from, in degrees (the highlight shader's convention: 45 is
 * the resting top-left light). As on the design system, tilting the phone moves the light, so the specular
 * corners glide round every glass rim and the bevel's shade follows. Read it only in draw or
 * highlight lambdas: it changes while the phone moves and must never recompose anything.
 */
val LocalGlassLight = staticCompositionLocalOf<() -> Float> { RestingLight }

private val RestingLight: () -> Float = { GlassLightRestAngle }

/** The light's resting angle: the material's own top-left light. */
const val GlassLightRestAngle = 45f

/**
 * The light, following the phone's tilt while the app is in front. Off, it stays at rest: with the
 * system's animations off, with battery saver, or when the device has no gravity sensor.
 */
@Composable
fun rememberGlassLight(enabled: Boolean): () -> Float {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val angle = remember { mutableFloatStateOf(GlassLightRestAngle) }
    val reducedMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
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
        if (sensors == null || gravity == null) return@DisposableEffect onDispose { }
        var smoothed = GlassLightRestAngle
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Side-to-side tilt swings the light most; forward tilt a little, as a hand holds a phone.
                val roll = (event.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                val pitch = ((event.values[1] / SensorManager.GRAVITY_EARTH) - RestingPitch).coerceIn(-1f, 1f)
                val target = GlassLightRestAngle + roll * RollSwing - pitch * PitchSwing
                smoothed += (target - smoothed) * Smoothing
                // Only a visible change redraws the rims; a phone lying still costs nothing.
                if (abs(smoothed - angle.floatValue) >= MinStep) angle.floatValue = smoothed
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

/** How far the light swings with a full side-to-side tilt, and with forward tilt, in degrees. */
private const val RollSwing = 40f
private const val PitchSwing = 15f

/** A phone held to read leans back about 35 degrees: that is the light's rest. */
private const val RestingPitch = 0.57f

/** Low-pass on the sensor, per sample at ~60 Hz: steady light, no jitter. */
private const val Smoothing = 0.12f

/** The smallest change of angle worth a redraw. */
private const val MinStep = 0.4f
