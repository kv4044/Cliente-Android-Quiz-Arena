package pt.ipt.quizarena.ui.game

import pt.ipt.quizarena.data.PlayerScore
import pt.ipt.quizarena.data.SessionEvent
import pt.ipt.quizarena.ui.circuit.CircuitAttempt
import kotlin.math.roundToLong

internal enum class AnswerOutcome { Correct, Incorrect, Unanswered, Rejected, Unconfirmed }

internal data class GameRound(
    val start: SessionEvent.RoundStart,
    val deadlineMillis: Long,
    val circuit: CircuitAttempt?,
    val submitted: Boolean = false,
    val submittedOptionId: String? = null,
    val acknowledged: Boolean = false,
    val answerRejected: Boolean = false,
    val answerCount: SessionEvent.AnswerCount? = null,
    val circuitPoints: Int? = null,
    val end: SessionEvent.RoundEnd? = null,
) {
    val answerOutcome: AnswerOutcome?
        get() {
            if (start.challenge.type != "multiple_choice") return null
            val result = end ?: return null
            val selected = submittedOptionId ?: return AnswerOutcome.Unanswered
            if (answerRejected) return AnswerOutcome.Rejected
            if (!acknowledged) return AnswerOutcome.Unconfirmed
            val correct = result.correctOption ?: return null
            val correctIds = correct.ids.ifEmpty { listOfNotNull(correct.id) }
            if (correctIds.isEmpty()) return null
            return if (selected in correctIds) AnswerOutcome.Correct else AnswerOutcome.Incorrect
        }

    fun isActive(now: Long): Boolean = !submitted && end == null && now < deadlineMillis

    companion object {
        fun begin(start: SessionEvent.RoundStart, now: Long): GameRound {
            val duration = (start.timeSeconds ?: start.challenge.timeSeconds ?: 0.0) * 1_000
            val durationMillis = if (duration.isFinite() && duration > 0 &&
                duration < (Long.MAX_VALUE - now).toDouble()
            ) duration.roundToLong() else 0
            return GameRound(start, now + durationMillis, CircuitAttempt.fromRound(start, now))
        }
    }
}

internal data class GameState(
    val round: GameRound? = null,
    val podium: List<PlayerScore>? = null,
    val recoveringResults: Boolean = false,
    val disconnected: Boolean = false,
) {
    fun receive(event: SessionEvent, now: () -> Long): GameState {
        if (podium != null) return this
        if (event is SessionEvent.GameOver) {
            return copy(podium = event.scores, recoveringResults = false)
        }
        val current = round
        if (event is SessionEvent.RoundStart) {
            if (current != null && event.roundIndex <= current.start.roundIndex) return this
            return copy(round = GameRound.begin(event, now()))
        }

        if (current == null || current.end != null) return this
        val index = current.start.roundIndex
        val updated = when (event) {
            is SessionEvent.AnswerAck -> if (
                current.submittedOptionId != null && !current.answerRejected &&
                (event.roundIndex == null || event.roundIndex == index) &&
                (event.round == null || event.round == index)
            ) {
                if (event.accepted == false) current.copy(acknowledged = false, answerRejected = true)
                else current.copy(acknowledged = true)
            } else current
            is SessionEvent.Error -> if (
                current.submittedOptionId != null && event.answerRejected &&
                (event.roundIndex == null || event.roundIndex == index)
            ) current.copy(acknowledged = false, answerRejected = true) else current
            is SessionEvent.AnswerCount -> if (event.roundIndex == null || event.roundIndex == index) {
                current.copy(answerCount = event)
            } else current
            is SessionEvent.CircuitScore -> if (event.roundIndex == index &&
                current.start.challenge.type == "energy_circuit"
            ) current.copy(circuitPoints = event.points) else current
            is SessionEvent.RoundEnd -> if (event.roundIndex == index) current.copy(end = event) else current
            else -> current
        }
        return copy(round = updated)
    }
}
