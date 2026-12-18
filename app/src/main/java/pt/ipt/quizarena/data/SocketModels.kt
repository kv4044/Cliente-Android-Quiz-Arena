package pt.ipt.quizarena.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
internal data class SocketEnvelope(
    @SerialName("t") val type: String,
    @SerialName("d") val data: JsonElement? = null,
)

sealed interface SessionEvent {
    data class State(val room: RoomState) : SessionEvent

    @Serializable
    data class Lobby(val players: List<PlayerScore>, val host: String? = null) : SessionEvent

    @Serializable
    data class PlayerLeft(
        val name: String,
        @SerialName("player_count") val playerCount: Int? = null,
        val players: List<PlayerScore>? = null,
        val host: String? = null,
    ) : SessionEvent

    @Serializable
    data class RoundStart(
        @SerialName("round_idx") val roundIndex: Int,
        @SerialName("total_rounds") val totalRounds: Int? = null,
        @SerialName("time_s") val timeSeconds: Double? = null,
        val challenge: Challenge,
    ) : SessionEvent

    @Serializable
    data class AnswerAck(
        val accepted: Boolean? = null,
        val round: Int? = null,
        @SerialName("round_idx") val roundIndex: Int? = null,
    ) : SessionEvent

    @Serializable
    data class AnswerCount(
        val answered: Int,
        val total: Int? = null,
        val expected: Int? = null,
        @SerialName("round_idx") val roundIndex: Int? = null,
    ) : SessionEvent

    @Serializable
    data class CircuitScore(
        @SerialName("round_idx") val roundIndex: Int,
        val points: Int,
    ) : SessionEvent

    @Serializable
    data class RoundEnd(
        @SerialName("round_idx") val roundIndex: Int,
        @SerialName("correct_option") val correctOption: CorrectOption? = null,
        val scores: List<PlayerScore>,
    ) : SessionEvent

    @Serializable
    data class GameOver(val scores: List<PlayerScore>) : SessionEvent

    data class Error(
        val message: String,
        val roomUnavailable: Boolean = false,
        val answerRejected: Boolean = false,
        val roundIndex: Int? = null,
    ) : SessionEvent
}

@Serializable
data class Challenge(
    val type: String,
    val id: String? = null,
    val prompt: String? = null,
    val question: String? = null,
    val description: String? = null,
    val options: List<ChallengeOption> = emptyList(),
    @SerialName("time_s") val timeSeconds: Double? = null,
    val params: JsonObject? = null,
    val media: JsonObject? = null,
    @SerialName("media_url") val mediaUrl: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
) {
    val isChoiceQuestion: Boolean
        get() = when (type) {
            "multiple_choice", "true_false" -> true
            "energy_circuit" -> false
            else -> options.size == 2 && options.map { it.text.trim().lowercase() }.toSet() in
                setOf(setOf("verdadeiro", "falso"), setOf("true", "false"))
        }
}

@Serializable
data class ChallengeOption(val id: String, val text: String)

@Serializable
data class CorrectOption(
    val id: String? = null,
    val text: String? = null,
    val ids: List<String> = emptyList(),
    val texts: List<String> = emptyList(),
)

@Serializable
internal data class JoinRequest(val name: String)

@Serializable
internal data class AnswerRequest(val answer: String)

@Serializable
data class CircuitProgress(
    @SerialName("round_idx") val roundIndex: Int,
    val x: Double,
    val y: Double,
    val active: List<String>,
    val done: Boolean,
    @SerialName("ts") val timestamp: Long? = null,
)

@Serializable
data class CircuitResult(
    @SerialName("round_idx") val roundIndex: Int,
    val activated: Int,
    val completed: Boolean,
    @SerialName("elapsed_ms") val elapsedMillis: Long,
    val x: Double? = null,
    val y: Double? = null,
    @SerialName("ts") val timestamp: Long? = null,
)

@Serializable
private data class ErrorPayload(
    val msg: String? = null,
    val message: String? = null,
    @SerialName("round_idx") val roundIndex: Int? = null,
    val round: Int? = null,
) {
    fun rejectAnswer(message: String) =
        SessionEvent.Error(message, answerRejected = true, roundIndex = roundIndex ?: round)
}

internal fun decodeSessionEvent(text: String): SessionEvent? {
    val json = ServerConfig.json
    val envelope = json.decodeFromString<SocketEnvelope>(text)
    val data = envelope.data ?: JsonObject(emptyMap())
    return when (envelope.type) {
        "state" -> SessionEvent.State(json.decodeFromJsonElement(data))
        "lobby" -> json.decodeFromJsonElement<SessionEvent.Lobby>(data)
        "player_left" -> json.decodeFromJsonElement<SessionEvent.PlayerLeft>(data)
        "round_start" -> json.decodeFromJsonElement<SessionEvent.RoundStart>(data)
        "answer_ack" -> json.decodeFromJsonElement<SessionEvent.AnswerAck>(data)
        "answer_count" -> json.decodeFromJsonElement<SessionEvent.AnswerCount>(data)
        "circuit_score" -> json.decodeFromJsonElement<SessionEvent.CircuitScore>(data)
        "round_end" -> json.decodeFromJsonElement<SessionEvent.RoundEnd>(data)
        "game_over" -> json.decodeFromJsonElement<SessionEvent.GameOver>(data)
        "error" -> {
            val error = json.decodeFromJsonElement<ErrorPayload>(data)
            when ((error.msg ?: error.message)?.trim()?.lowercase()) {
                "already answered" -> error.rejectAnswer("Já respondeste a esta ronda.")
                "invalid option" -> error.rejectAnswer("Opção inválida.")
                "round expired" -> error.rejectAnswer("O tempo da ronda terminou.")
                "answer required" -> error.rejectAnswer("Escolhe uma resposta.")
                "room full", "session full" -> SessionEvent.Error("A sala está cheia.")
                "room finished", "session finished", "game finished", "game already finished" ->
                    SessionEvent.Error("A sala já terminou.", roomUnavailable = true)
                "room not found", "session not found" -> SessionEvent.Error("Sala inexistente", roomUnavailable = true)
                else -> SessionEvent.Error("O servidor recusou a ação.")
            }
        }
        else -> null
    }
}
