package pt.ipt.quizarena.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pt.ipt.quizarena.data.ApiResult
import pt.ipt.quizarena.data.ConnectionState
import pt.ipt.quizarena.data.PlayerScore
import pt.ipt.quizarena.data.PublicLevel
import pt.ipt.quizarena.data.QuizArenaClient
import pt.ipt.quizarena.data.SessionEvent

internal enum class SessionScreen { Entry, Creation, Lobby, Game }

internal sealed interface LevelList {
    data object Loading : LevelList
    data class Loaded(val levels: List<PublicLevel>) : LevelList
    data class Failed(val message: String) : LevelList
}

internal data class SessionUiState(
    val screen: SessionScreen = SessionScreen.Entry,
    val name: String = "",
    val roomCode: String = "",
    val creationCode: String = "",
    val nameError: String? = null,
    val actionError: String? = null,
    val levels: LevelList = LevelList.Loading,
    val selectedLevel: PublicLevel? = null,
    val busy: Boolean = false,
    val awaitingRound: Boolean = false,
    val joinedCode: String = "",
    val players: List<PlayerScore> = emptyList(),
    val creator: Boolean = false,
    val round: SessionEvent.RoundStart? = null,
)

internal class SessionViewModel(
    private val client: QuizArenaClient = QuizArenaClient(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(SessionUiState())
    val state = mutableState.asStateFlow()
    private var current: SessionUiState
        get() = mutableState.value
        set(value) { mutableState.value = value }

    private data class JoinAttempt(val code: String, val creator: Boolean)
    private var joining: JoinAttempt? = null
    private var createdCode: String? = null
    private var request: Job? = null
    private var confirmation: Job? = null

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            client.session.events.collect(::handleEvent)
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            client.session.state.collect { connection ->
                val message = when (connection) {
                    is ConnectionState.Failed -> connection.message
                    ConnectionState.Disconnected -> "A ligação à sala foi encerrada."
                    else -> null
                }
                if (message != null && (joining != null || current.joinedCode.isNotEmpty())) {
                    handleConnectionLoss(message)
                }
            }
        }
    }

    fun setName(value: String) {
        if (!current.busy) current = current.copy(name = value, nameError = null)
    }

    fun setRoomCode(value: String) {
        if (!current.busy) current = current.copy(roomCode = value, actionError = null)
    }

    fun setCreationCode(value: String) {
        if (!current.busy) {
            createdCode = null
            current = current.copy(creationCode = value, actionError = null)
        }
    }

    fun selectLevel(level: PublicLevel) {
        if (!current.busy && level != current.selectedLevel) {
            createdCode = null
            current = current.copy(selectedLevel = level, actionError = null)
        }
    }

    fun joinRoom() {
        if (current.screen != SessionScreen.Entry || current.busy || !validateName()) return
        val code = current.roomCode.trim()
        if (!ROOM_CODE.matches(code)) {
            current = current.copy(actionError = "Introduz um código de sala com cinco letras ou algarismos.")
            return
        }
        current = current.copy(roomCode = code.uppercase(), busy = true, actionError = null)
        connect(current.roomCode, creator = false)
    }

    fun openCreation() {
        if (current.screen != SessionScreen.Entry || current.busy || !validateName()) return
        current = current.copy(screen = SessionScreen.Creation, actionError = null)
        loadLevels()
    }

    fun retryLevels() {
        if (current.screen == SessionScreen.Creation && current.levels is LevelList.Failed) loadLevels()
    }

    private fun loadLevels() {
        current = current.copy(levels = LevelList.Loading)
        request = viewModelScope.launch {
            current = current.copy(levels = when (val result = client.getLevels()) {
                is ApiResult.Success -> LevelList.Loaded(result.value)
                is ApiResult.Failure -> LevelList.Failed(result.message)
            })
        }
    }

    fun createRoom() {
        if (current.screen != SessionScreen.Creation || current.busy) return
        val level = current.selectedLevel ?: return
        current = current.copy(busy = true, actionError = null)
        val existingCode = createdCode
        if (existingCode != null) {
            connect(existingCode, creator = true)
            return
        }
        request = viewModelScope.launch {
            when (val result = client.createSession(level.id, current.creationCode)) {
                is ApiResult.Success -> {
                    createdCode = result.value.code
                    connect(result.value.code, creator = true)
                }
                is ApiResult.Failure -> current = current.copy(busy = false, actionError = result.message)
            }
        }
    }

    fun startGame() {
        val lobby = current
        if (lobby.screen != SessionScreen.Lobby || !lobby.creator || lobby.busy || lobby.awaitingRound) return
        current = lobby.copy(busy = true, actionError = null)
        request = viewModelScope.launch {
            val result = client.startSession(lobby.joinedCode)
            if (current.screen != SessionScreen.Lobby) return@launch
            when (result) {
                is ApiResult.Success -> {
                    current = current.copy(busy = false, awaitingRound = true)
                    confirmation = viewModelScope.launch {
                        delay(CONFIRMATION_TIMEOUT)
                        current = current.copy(actionError = "A sala ainda não recebeu a primeira ronda.")
                    }
                }
                is ApiResult.Failure -> current = current.copy(busy = false, actionError = result.message)
            }
        }
    }

    fun leave() {
        resetConnection()
        createdCode = null
        current = SessionUiState(name = current.name, roomCode = current.roomCode)
    }

    override fun onCleared() {
        client.session.leave()
    }

    private fun validateName(): Boolean {
        val name = current.name.trim()
        current = current.copy(name = name, nameError = if (name.isEmpty()) "Introduz o teu nome." else null)
        return name.isNotEmpty()
    }

    private fun connect(code: String, creator: Boolean) {
        joining = JoinAttempt(code, creator)
        client.session.connect(code, current.name)
        confirmation = viewModelScope.launch {
            delay(CONFIRMATION_TIMEOUT)
            handleConnectionLoss("O servidor demorou demasiado a confirmar a entrada.")
        }
    }

    private fun updatePlayers(players: List<PlayerScore>) {
        val attempt = joining
        if (attempt != null && players.any { it.name == current.name }) {
            confirmation?.cancel()
            joining = null
            current = current.copy(
                screen = SessionScreen.Lobby,
                joinedCode = attempt.code,
                creator = attempt.creator,
                players = players,
                busy = false,
                actionError = null,
                creationCode = "",
            )
        } else if (current.screen == SessionScreen.Lobby) {
            current = current.copy(players = players)
        }
    }

    private fun handleEvent(event: SessionEvent) {
        if (joining == null && current.joinedCode.isEmpty()) return
        when (event) {
            is SessionEvent.State -> {
                if (event.room.status.equals("finished", ignoreCase = true) && current.screen != SessionScreen.Game) {
                    handleConnectionLoss("A sala já terminou.")
                } else {
                    updatePlayers(event.room.players)
                }
            }
            is SessionEvent.Lobby -> updatePlayers(event.players)
            is SessionEvent.PlayerLeft -> if (current.screen == SessionScreen.Lobby) {
                updatePlayers(event.players ?: current.players.filterNot { it.name == event.name })
            }
            is SessionEvent.RoundStart -> if (current.screen == SessionScreen.Lobby || current.screen == SessionScreen.Game) {
                confirmation?.cancel()
                if (current.screen == SessionScreen.Lobby) request?.cancel()
                current = current.copy(
                    screen = SessionScreen.Game,
                    round = event,
                    busy = false,
                    awaitingRound = false,
                    actionError = null,
                )
            }
            is SessionEvent.Error -> {
                if (joining != null) {
                    handleConnectionLoss(event.message)
                } else {
                    current = current.copy(actionError = event.message)
                }
            }
            else -> Unit
        }
    }

    private fun handleConnectionLoss(message: String) {
        resetConnection()
        current = if (current.joinedCode.isEmpty()) {
            current.copy(busy = false, actionError = message)
        } else {
            createdCode = null
            SessionUiState(name = current.name, roomCode = current.joinedCode, actionError = message)
        }
    }

    private fun resetConnection() {
        joining = null
        confirmation?.cancel()
        request?.cancel()
        client.session.leave()
    }

    private companion object {
        val ROOM_CODE = Regex("[A-Za-z0-9]{5}")
        const val CONFIRMATION_TIMEOUT = 15_000L
    }
}
