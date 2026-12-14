package pt.ipt.quizarena.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.ExperimentalSerializationApi

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PublicLevel(
    val id: String,
    @JsonNames("name") val title: String,
    @JsonNames("rounds_count") val rounds: Int? = null,
    val description: String? = null,
    val kind: String? = null,
    val status: String? = null,
    val tags: List<String> = emptyList(),
)

@Serializable
internal data class CreateSessionRequest(
    @SerialName("level_id") val levelId: String,
    @SerialName("code") val creationCode: String? = null,
)

@Serializable
data class RoomState(
    val code: String,
    val status: String,
    @SerialName("level_id") val levelId: String? = null,
    @SerialName("player_count") val playerCount: Int? = null,
    @SerialName("max_players") val maxPlayers: Int? = null,
    @SerialName("current_round") val currentRound: Int? = null,
    val mode: String? = null,
    val host: String? = null,
    val players: List<PlayerScore> = emptyList(),
)

@Serializable
data class PlayerScore(val name: String, val score: Int, val correct: Int? = null)

@Serializable
data class StartResponse(val ok: Boolean? = null, val status: String)

@Serializable
data class SessionResults(val code: String, val status: String, val scores: List<PlayerScore>)
