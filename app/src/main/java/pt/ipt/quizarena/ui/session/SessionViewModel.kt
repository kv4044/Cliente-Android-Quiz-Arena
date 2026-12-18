package pt.ipt.quizarena.ui.session

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pt.ipt.quizarena.data.ApiResult
import pt.ipt.quizarena.data.Challenge
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.CircuitResult
import pt.ipt.quizarena.data.ConnectionState
import pt.ipt.quizarena.data.PlayerScore
import pt.ipt.quizarena.data.PublicLevel
import pt.ipt.quizarena.data.QuizArenaClient
import pt.ipt.quizarena.data.SessionEvent
import pt.ipt.quizarena.ui.game.GameRound
import pt.ipt.quizarena.ui.game.GameState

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
    val canRecoverRound: Boolean = false,
    val roundUnavailable: Boolean = false,
    val joinedCode: String = "",
    val players: List<PlayerScore> = emptyList(),
    val creator: Boolean = false,
    val game: GameState = GameState(),
) {
    val round: SessionEvent.RoundStart? get() = game.round?.start
}

internal class SessionViewModel(
    private val client: QuizArenaClient = QuizArenaClient(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val roundTimeoutMillis: Long = CONFIRMATION_TIMEOUT,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel(scope) {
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
                if (joining == null && current.joinedCode.isEmpty()) return@collect
                when (connection) {
                    is ConnectionState.Failed -> handleConnectionLoss(connection.message, connection.roomUnavailable)
                    ConnectionState.Disconnected -> handleConnectionLoss("A ligação à sala foi encerrada.")
                    else -> Unit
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
                is ApiResult.Success -> waitForRound()
                is ApiResult.Failure -> current = current.copy(busy = false, actionError = result.message)
            }
        }
    }

    fun recoverRound() {
        val lobby = current
        if (lobby.screen != SessionScreen.Lobby || !lobby.canRecoverRound || lobby.busy) return
        val code = lobby.joinedCode
        current = lobby.copy(busy = true, canRecoverRound = false, actionError = null)
        request = viewModelScope.launch {
            when (val result = client.getSession(code)) {
                is ApiResult.Success -> when (result.value.status.lowercase()) {
                    "lobby", "waiting" -> {
                        if (client.session.state.value == ConnectionState.Connected) {
                            current = current.copy(busy = false, awaitingRound = false)
                        } else {
                            connect(code, creator = true)
                        }
                    }
                    "active", "running" -> {
                        client.session.leave()
                        client.session.connect(code, current.name)
                        waitForRound(reconnectingToActiveGame = true)
                    }
                    "finished" -> handleConnectionLoss("A sala já terminou.", roomUnavailable = true)
                    else -> offerRoundRecovery("Não foi possível confirmar o estado da sala.")
                }
                is ApiResult.Failure -> {
                    if (result.statusCode == 404 || result.statusCode == 410) {
                        handleConnectionLoss(result.message, roomUnavailable = true)
                    } else {
                        offerRoundRecovery(result.message)
                    }
                }
            }
        }
    }

    private fun waitForRound(reconnectingToActiveGame: Boolean = false) {
        current = current.copy(busy = false, awaitingRound = true)
        confirmation = viewModelScope.launch {
            delay(roundTimeoutMillis)
            if (reconnectingToActiveGame && client.session.state.value == ConnectionState.Connected) {
                current = current.copy(
                    roundUnavailable = true,
                    actionError = "Não foi possível recuperar a ronda em curso. Aguarda a próxima ronda ou sai da sala.",
                )
            } else {
                offerRoundRecovery("A sala ainda não recebeu a primeira ronda.")
            }
        }
    }

    private fun offerRoundRecovery(message: String) {
        current = current.copy(busy = false, canRecoverRound = true, actionError = message)
    }

    fun leave() {
        resetConnection()
        createdCode = null
        current = SessionUiState(name = current.name, roomCode = current.roomCode)
    }

    fun answer(roundIndex: Int, optionId: String) {
        val round = activeRound(roundIndex) { it.isChoiceQuestion } ?: return
        if (round.start.challenge.options.none { it.id == optionId }) return
        val sent = client.session.sendAnswer(optionId)
        submit(round.copy(submittedOptionId = optionId.takeIf { sent }))
        if (!sent) reportSendFailure()
    }

    fun sendCircuitProgress(progress: CircuitProgress) {
        val round = activeRound(progress.roundIndex) { it.type == "energy_circuit" } ?: return
        if (round.circuit != null && !client.session.sendProgress(progress)) reportSendFailure()
    }

    fun sendCircuitResult(result: CircuitResult) {
        val round = activeRound(result.roundIndex) { it.type == "energy_circuit" } ?: return
        if (round.circuit == null) return
        submit(round)
        if (!client.session.sendCircuitResult(result)) reportSendFailure()
    }

    private fun activeRound(index: Int, accepts: (Challenge) -> Boolean): GameRound? {
        val game = current.game
        if (current.screen != SessionScreen.Game || game.podium != null || game.disconnected ||
            client.session.state.value != ConnectionState.Connected
        ) return null
        return game.round?.takeIf {
            it.start.roundIndex == index && accepts(it.start.challenge) && it.isActive(clock())
        }
    }

    private fun submit(round: GameRound) {
        current = current.copy(game = current.game.copy(round = round.copy(submitted = true)), actionError = null)
    }

    private fun reportSendFailure() {
        current = current.copy(actionError = "Não foi possível enviar os dados da ronda.")
    }

    fun recoverResults() {
        val state = current
        if (state.screen != SessionScreen.Game || !state.game.disconnected ||
            state.game.recoveringResults || state.game.podium != null
        ) return
        current = state.copy(game = state.game.copy(recoveringResults = true), actionError = null)
        request = viewModelScope.launch {
            val result = client.getResults(state.joinedCode)
            if (current.game.podium != null) return@launch
            val scores = (result as? ApiResult.Success)?.value
                ?.takeIf { it.status.equals("finished", ignoreCase = true) }?.scores
            current = current.copy(
                game = current.game.copy(recoveringResults = false, podium = scores),
                actionError = when {
                    result is ApiResult.Failure -> result.message
                    scores == null -> "A partida ainda está em curso."
                    else -> null
                },
            )
        }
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
                awaitingRound = false,
                canRecoverRound = false,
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
                    handleConnectionLoss("A sala já terminou.", roomUnavailable = true)
                } else {
                    updatePlayers(event.room.players)
                }
            }
            is SessionEvent.Lobby -> updatePlayers(event.players)
            is SessionEvent.PlayerLeft -> if (current.screen == SessionScreen.Lobby) {
                updatePlayers(event.players ?: current.players.filterNot { it.name == event.name })
            }
            is SessionEvent.RoundStart -> if (current.screen == SessionScreen.Lobby || current.screen == SessionScreen.Game) {
                val game = current.game.receive(event, clock)
                if (game == current.game) return
                confirmation?.cancel()
                joining = null
                if (current.screen == SessionScreen.Lobby) request?.cancel()
                current = current.copy(
                    screen = SessionScreen.Game,
                    game = game,
                    busy = false,
                    awaitingRound = false,
                    canRecoverRound = false,
                    roundUnavailable = false,
                    actionError = null,
                )
            }
            is SessionEvent.GameOver -> if (current.screen == SessionScreen.Game || current.screen == SessionScreen.Lobby) {
                confirmation?.cancel()
                request?.cancel()
                current = current.copy(
                    screen = SessionScreen.Game,
                    game = current.game.receive(event, clock),
                    actionError = null,
                    busy = false,
                )
            } else if (current.awaitingRound) {
                handleConnectionLoss("A sala já terminou.", roomUnavailable = true)
            }
            is SessionEvent.Error -> {
                if (joining != null || event.roomUnavailable) {
                    handleConnectionLoss(event.message, event.roomUnavailable)
                } else if (current.round?.challenge?.isChoiceQuestion == true && event.answerRejected) {
                    val game = current.game.receive(event, clock)
                    if (game != current.game) current = current.copy(game = game, actionError = event.message)
                } else if (!current.roundUnavailable) {
                    current = current.copy(actionError = event.message)
                }
            }
            else -> if (current.screen == SessionScreen.Game) {
                current = current.copy(game = current.game.receive(event, clock))
            }
        }
    }

    private fun handleConnectionLoss(message: String, roomUnavailable: Boolean = false) {
        if (current.screen == SessionScreen.Game) {
            if (current.game.podium != null || current.game.disconnected) return
            current = current.copy(game = current.game.copy(disconnected = true))
            client.session.leave()
            recoverResults()
            return
        }
        resetConnection()
        if (roomUnavailable) createdCode = null
        if (!roomUnavailable && current.awaitingRound && !current.roundUnavailable) {
            offerRoundRecovery(message)
            return
        }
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
