package pt.ipt.quizarena.ui.circuit

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pt.ipt.quizarena.R
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.CircuitResult

/** Positions and radii use fractions of the square arena, with the origin at its top left. */
data class CircuitPosition(val x: Float, val y: Float)

data class CircuitTarget(val center: CircuitPosition, val radius: Float)

data class EnergyPoint(val id: String, val target: CircuitTarget)

data class CircuitArenaConfig(val energyPoints: List<EnergyPoint>, val goal: CircuitTarget)

/** A null next index leaves all inactive nodes unhighlighted. */
private data class CircuitVisualState(
    val activatedNodeIds: Set<String> = emptySet(),
    val nextNodeIndex: Int? = null,
    val goalCompleted: Boolean = false,
)

internal const val BALL_RADIUS = 0.025f

/**
 * Hosts the current attempt. Pass active=false when the session stops accepting its updates.
 * The session forwards both callbacks in order and handles the server's round_end.
 */
@Composable
fun CircuitArena(
    attempt: CircuitAttempt,
    active: Boolean,
    onProgress: (CircuitProgress) -> Unit,
    onResult: (CircuitResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reportProgress by rememberUpdatedState(onProgress)
    val reportResult by rememberUpdatedState(onResult)
    var windowOpen by remember(attempt) { mutableStateOf(false) }

    fun reportCompletion(result: CircuitResult?) {
        if (result == null) return
        reportProgress(attempt.progress())
        reportResult(result)
    }

    LaunchedEffect(attempt, active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val now = SystemClock.elapsedRealtime()
            if (!attempt.isRunning(now)) return@repeatOnLifecycle
            windowOpen = true
            try {
                reportCompletion(attempt.advance(now))
                val holdTimer = launch {
                    snapshotFlow { attempt.holdDueAtMillis }.collectLatest { due ->
                        if (due != null && due < attempt.expiresAtMillis) {
                            delay((due - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                            reportCompletion(attempt.advance(SystemClock.elapsedRealtime()))
                        }
                    }
                }

                attempt.emitProgress(SystemClock::elapsedRealtime) { reportProgress(it) }
                holdTimer.cancel()
            } finally {
                windowOpen = false
                attempt.interruptHold()
            }
        }
    }

    val sensorAvailable = readCircuitTilt(active && windowOpen && !attempt.done) { movement ->
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            reportCompletion(attempt.move(movement, SystemClock.elapsedRealtime()))
        }
    }

    val config = attempt.config
    val activatedCount = attempt.activatedCount
    BoxWithConstraints(modifier) {
        val instructionsMaxHeight = maxHeight * 0.45f
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.heightIn(max = instructionsMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(attempt.prompt, style = MaterialTheme.typography.titleLarge)
                if (!attempt.description.isNullOrBlank()) {
                    Text(attempt.description, style = MaterialTheme.typography.bodyMedium)
                }
                if (!sensorAvailable) {
                    Text(
                        stringResource(R.string.circuit_accelerometer_unavailable),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircuitCanvas(
                    config = config,
                    visualState = CircuitVisualState(
                        activatedNodeIds = config.energyPoints.take(activatedCount).map { it.id }.toSet(),
                        nextNodeIndex = activatedCount.takeIf { it < config.energyPoints.size },
                        goalCompleted = attempt.done,
                    ),
                    position = { attempt.position },
                    modifier = Modifier.aspectRatio(1f),
                )
            }
        }
    }
}

@Composable
private fun CircuitCanvas(
    config: CircuitArenaConfig,
    visualState: CircuitVisualState,
    position: () -> CircuitPosition,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val goalLabel = stringResource(R.string.circuit_goal)

    Canvas(
        modifier.background(colors.surfaceVariant).border(1.dp, colors.outline),
    ) {
        val side = size.minDimension
        if (side <= 0f) return@Canvas

        fun CircuitPosition.toPixels() = Offset(x * side, y * side)

        fun drawTarget(
            target: CircuitTarget,
            label: String,
            fill: Color,
            foreground: Color,
            highlighted: Boolean = false,
        ) {
            val center = target.center.toPixels()
            val radius = target.radius * side
            drawCircle(fill, radius, center)
            if (highlighted) {
                drawCircle(foreground, radius, center, style = Stroke(width = 2.dp.toPx()))
            }
            val labelSize = (radius.toSp().value * 0.85f).coerceIn(1f, 14f).sp
            val text = textMeasurer.measure(
                text = label,
                style = TextStyle(color = foreground, fontSize = labelSize, fontWeight = FontWeight.Bold),
            )
            drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
        }

        config.energyPoints.forEachIndexed { index, point ->
            val activated = point.id in visualState.activatedNodeIds
            drawTarget(
                target = point.target,
                label = (index + 1).toString(),
                fill = if (activated) colors.primary else colors.primaryContainer,
                foreground = if (activated) colors.onPrimary else colors.onPrimaryContainer,
                highlighted = !activated && index == visualState.nextNodeIndex,
            )
        }

        drawTarget(
            target = config.goal,
            label = goalLabel,
            fill = if (visualState.goalCompleted) colors.tertiary else colors.tertiaryContainer,
            foreground = if (visualState.goalCompleted) colors.onTertiary else colors.onTertiaryContainer,
        )
        val ballCenter = position().toPixels()
        val ballRadius = BALL_RADIUS * side
        drawCircle(colors.inverseSurface, ballRadius, ballCenter)
        drawCircle(colors.inverseOnSurface, ballRadius * 0.65f, ballCenter)
    }
}
