package pt.ipt.quizarena.ui.circuit

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs

private const val DEAD_ZONE = 0.35f
private const val ARENA_SPEED = 1.1f
private const val NANOS_PER_SECOND = 1_000_000_000f

@Composable
internal fun readCircuitTilt(
    active: Boolean,
    onMovement: (CircuitPosition) -> Unit,
): Boolean {
    val context = LocalContext.current
    val view = LocalView.current
    val manager = remember(context) { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember(manager) { manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val move by rememberUpdatedState(onMovement)
    var available by remember(sensor) { mutableStateOf(sensor != null) }

    if (active && manager != null && sensor != null) {
        LifecycleResumeEffect(manager, sensor, view) {
            var previousTimestamp = 0L
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val previous = previousTimestamp
                    previousTimestamp = event.timestamp
                    if (previous == 0L) return

                    val elapsed = ((event.timestamp - previous) / NANOS_PER_SECOND).coerceIn(0f, 0.05f)
                    val x = event.values[0]
                    val y = event.values[1]
                    // Report downhill motion in screen coordinates, with positive Y pointing down.
                    val tilt = when (view.display?.rotation) {
                        Surface.ROTATION_90 -> CircuitPosition(y, x)
                        Surface.ROTATION_180 -> CircuitPosition(x, -y)
                        Surface.ROTATION_270 -> CircuitPosition(-y, -x)
                        else -> CircuitPosition(-x, y)
                    }

                    move(CircuitPosition(axisSpeed(tilt.x) * elapsed, axisSpeed(tilt.y) * elapsed))
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            available = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            onPauseOrDispose { manager.unregisterListener(listener) }
        }
    }

    return available
}

private fun axisSpeed(tilt: Float): Float {
    if (!tilt.isFinite() || abs(tilt) < DEAD_ZONE) return 0f
    return (tilt / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f) * ARENA_SPEED
}
