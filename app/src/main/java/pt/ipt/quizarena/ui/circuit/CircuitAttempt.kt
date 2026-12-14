package pt.ipt.quizarena.ui.circuit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.decodeFromJsonElement
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.CircuitResult
import pt.ipt.quizarena.data.ServerConfig
import pt.ipt.quizarena.data.SessionEvent
import kotlin.math.roundToLong

private const val PROGRESS_INTERVAL_MILLIS = 80L

/** Create once per round in the session flow and retain it while that round is shown. */
class CircuitAttempt internal constructor(
    val roundIndex: Int,
    internal val prompt: String,
    internal val description: String?,
    internal val config: CircuitArenaConfig,
    private val holdMillis: Long,
    private val startedAtMillis: Long,
    internal val expiresAtMillis: Long,
) {
    internal var position by mutableStateOf(CircuitPosition(0.5f, 0.5f))
        private set
    internal var activatedCount by mutableStateOf(0)
        private set
    internal var done by mutableStateOf(false)
        private set
    internal var holdDueAtMillis by mutableStateOf<Long?>(null)
        private set
    private var publishLateActivation: (() -> Unit)? = null

    internal fun isRunning(now: Long): Boolean = !done && now < expiresAtMillis

    internal fun interruptHold() {
        holdDueAtMillis = null
    }

    internal fun move(movement: CircuitPosition, now: Long): CircuitResult? {
        // Account for time at the previous position before applying this sensor sample.
        val result = advance(now)
        if (!isRunning(now)) return result
        position = CircuitPosition(
            x = (position.x + movement.x).coerceIn(BALL_RADIUS, 1f - BALL_RADIUS),
            y = (position.y + movement.y).coerceIn(BALL_RADIUS, 1f - BALL_RADIUS),
        )
        return advance(now)
    }

    internal fun advance(now: Long): CircuitResult? {
        if (!isRunning(now)) return null
        val nextPoint = config.energyPoints.getOrNull(activatedCount)
        val target = nextPoint?.target ?: config.goal
        if (!target.contains(position)) {
            interruptHold()
            return null
        }

        val due = holdDueAtMillis
        if (due == null) {
            holdDueAtMillis = now + holdMillis
            return null
        }
        if (now < due) return null

        interruptHold()
        if (nextPoint != null) {
            activatedCount++
            val nextTarget = config.energyPoints.getOrNull(activatedCount)?.target ?: config.goal
            if (nextTarget.contains(position)) holdDueAtMillis = now + holdMillis
            publishLateActivation?.invoke()
            return null
        }

        done = true
        return CircuitResult(
            roundIndex = roundIndex,
            activated = activatedCount,
            completed = true,
            elapsedMillis = now - startedAtMillis,
        )
    }

    internal fun progress(): CircuitProgress = CircuitProgress(
        roundIndex = roundIndex,
        x = position.x.toDouble(),
        y = position.y.toDouble(),
        active = config.energyPoints.take(activatedCount).map { it.id },
        done = done,
    )

    internal suspend fun emitProgress(clock: () -> Long, send: (CircuitProgress) -> Unit) {
        val context = currentCoroutineContext()
        publishLateActivation = {
            // In the final interval the next scheduled send may run too late to credit this node.
            if (context.isActive && expiresAtMillis - clock() in 1L..PROGRESS_INTERVAL_MILLIS) {
                send(progress())
            }
        }
        try {
            // This timer runs even when the sensor and Canvas have no new data.
            while (isRunning(clock())) {
                send(progress())
                val remaining = expiresAtMillis - clock()
                delay(minOf(PROGRESS_INTERVAL_MILLIS, remaining).coerceAtLeast(0))
            }
        } finally {
            publishLateActivation = null
        }
    }

    companion object {
        /** Use SystemClock.elapsedRealtime() at receipt for [startedAtMillis]. */
        fun fromRound(round: SessionEvent.RoundStart, startedAtMillis: Long): CircuitAttempt? {
            val challenge = round.challenge
            if (challenge.type != "energy_circuit") return null
            val duration = round.timeSeconds ?: challenge.timeSeconds ?: return null
            val durationMillis = duration * 1_000
            if (!durationMillis.isFinite() || durationMillis < 1 ||
                durationMillis >= (Long.MAX_VALUE - startedAtMillis).toDouble()
            ) return null

            val payload = challenge.params ?: return null
            val params = try {
                ServerConfig.json.decodeFromJsonElement<CircuitParams>(payload)
            } catch (_: SerializationException) {
                return null
            }
            if (params.holdMillis !in 200L..5_000L ||
                params.energyPoints.size > 64 ||
                params.energyPoints.any { it.id.isNullOrBlank() || !it.isNormalized() } ||
                params.energyPoints.distinctBy { it.id }.size != params.energyPoints.size ||
                !params.goal.isNormalized()
            ) return null

            return CircuitAttempt(
                roundIndex = round.roundIndex,
                prompt = challenge.prompt.orEmpty(),
                description = challenge.description,
                config = CircuitArenaConfig(
                    params.energyPoints.map { EnergyPoint(checkNotNull(it.id), it.toTarget()) },
                    params.goal.toTarget(),
                ),
                holdMillis = params.holdMillis,
                startedAtMillis = startedAtMillis,
                expiresAtMillis = startedAtMillis + durationMillis.roundToLong(),
            )
        }
    }
}

@Serializable
private data class CircuitParams(
    @SerialName("energy_points") val energyPoints: List<TargetParams>,
    val goal: TargetParams,
    @SerialName("hold_ms") val holdMillis: Long = 1_000,
)

@Serializable
private data class TargetParams(val x: Float, val y: Float, val radius: Float, val id: String? = null) {
    fun isNormalized(): Boolean = x in 0f..1f && y in 0f..1f && radius in 0f..1f
    fun toTarget(): CircuitTarget = CircuitTarget(CircuitPosition(x, y), radius)
}

private fun CircuitTarget.contains(position: CircuitPosition): Boolean {
    val dx = position.x - center.x
    val dy = position.y - center.y
    return dx * dx + dy * dy <= radius * radius
}
