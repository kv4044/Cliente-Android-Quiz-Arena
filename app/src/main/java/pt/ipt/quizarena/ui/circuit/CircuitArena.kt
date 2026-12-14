package pt.ipt.quizarena.ui.circuit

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
import pt.ipt.quizarena.R

/** Positions and radii use fractions of the square arena, with the origin at its top left. */
data class CircuitPosition(val x: Float, val y: Float)

data class CircuitTarget(val center: CircuitPosition, val radius: Float)

data class EnergyPoint(val id: String, val target: CircuitTarget)

data class CircuitArenaConfig(val energyPoints: List<EnergyPoint>, val goal: CircuitTarget)

/** A null next index leaves all inactive nodes unhighlighted. */
data class CircuitVisualState(
    val activatedNodeIds: Set<String> = emptySet(),
    val nextNodeIndex: Int? = null,
    val goalCompleted: Boolean = false,
)

private const val BALL_RADIUS = 0.025f
private val StartingPosition = CircuitPosition(0.5f, 0.5f)

/**
 * Hosts one round. Use the round ID as a Compose key to reset the ball for a new round.
 * Position updates are local UI samples, including the initial position.
 */
@Composable
fun CircuitArena(
    prompt: String,
    description: String?,
    config: CircuitArenaConfig,
    active: Boolean,
    onPositionChanged: (CircuitPosition) -> Unit,
    modifier: Modifier = Modifier,
    visualState: CircuitVisualState = CircuitVisualState(),
) {
    var position by remember { mutableStateOf(StartingPosition) }
    val reportPosition by rememberUpdatedState(onPositionChanged)
    LaunchedEffect(Unit) {
        snapshotFlow { position }.collect { reportPosition(it) }
    }

    val sensorAvailable = readCircuitTilt(active) { movement ->
        position = CircuitPosition(
            x = (position.x + movement.x).coerceIn(BALL_RADIUS, 1f - BALL_RADIUS),
            y = (position.y + movement.y).coerceIn(BALL_RADIUS, 1f - BALL_RADIUS),
        )
    }

    BoxWithConstraints(modifier) {
        val instructionsMaxHeight = maxHeight * 0.45f
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.heightIn(max = instructionsMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(prompt, style = MaterialTheme.typography.titleLarge)
                if (!description.isNullOrBlank()) {
                    Text(description, style = MaterialTheme.typography.bodyMedium)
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
                    visualState = visualState,
                    position = { position },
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
