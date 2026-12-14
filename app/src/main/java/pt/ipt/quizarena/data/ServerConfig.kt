package pt.ipt.quizarena.data

import kotlinx.serialization.json.Json

object ServerConfig {
    const val API_BASE_URL = "http://quiz-arena.pmonteiro.ovh/api/"
    const val PLAYER_SOCKET_URL = "ws://quiz-arena.pmonteiro.ovh/ws/player"
    val json = Json { ignoreUnknownKeys = true }
}
