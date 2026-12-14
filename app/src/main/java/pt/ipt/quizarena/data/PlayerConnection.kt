package pt.ipt.quizarena.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data object Closing : ConnectionState
    data class Failed(val message: String, val roomUnavailable: Boolean = false) : ConnectionState
}

class PlayerConnection internal constructor(
    private val http: OkHttpClient,
    private val socketUrl: HttpUrl,
) {
    private val lock = Any()
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val mutableEvents = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 64)

    val state = mutableState.asStateFlow()

    /** Começar a recolher antes de chamar [connect] para receber os primeiros eventos. */
    val events = mutableEvents.asSharedFlow()

    private data class Join(val roomCode: String, val name: String)

    private var socket: WebSocket? = null
    private var currentJoin: Join? = null
    private var nextJoin: Join? = null
    private var closing = false

    fun connect(roomCode: String, name: String) {
        val join = Join(roomCode.trim().uppercase(), name.trim())
        synchronized(lock) {
            if (join == currentJoin && !closing) return
            val active = socket
            if (active == null) {
                open(join)
            } else {
                nextJoin = join
                close(active)
            }
        }
    }

    fun leave() {
        synchronized(lock) {
            nextJoin = null
            val active = socket
            if (active == null) {
                mutableState.value = ConnectionState.Disconnected
            } else {
                close(active)
            }
        }
    }

    fun sendAnswer(optionId: String): Boolean = send("answer", AnswerRequest(optionId))

    fun sendProgress(progress: CircuitProgress): Boolean = send("progress", progress)

    fun sendCircuitResult(result: CircuitResult): Boolean = send("circuit_result", result)

    private inline fun <reified T> send(type: String, data: T): Boolean = synchronized(lock) {
        if (mutableState.value != ConnectionState.Connected) return false
        socket?.send(message(type, data)) == true
    }

    private inline fun <reified T> message(type: String, data: T): String {
        val json = ServerConfig.json
        return json.encodeToString(SocketEnvelope(type, json.encodeToJsonElement(data)))
    }

    private fun open(join: Join) {
        val url = socketUrl.newBuilder().setQueryParameter("code", join.roomCode).build()
        currentJoin = join
        mutableState.value = ConnectionState.Connecting
        socket = http.newWebSocket(Request.Builder().url(url).build(), listener(join))
    }

    private fun close(active: WebSocket) {
        if (closing) return
        closing = true
        mutableState.value = ConnectionState.Closing
        active.close(1000, null)
    }

    private fun listener(join: Join) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(lock) {
                if (webSocket !== socket || closing) return
                if (webSocket.send(message("join", JoinRequest(join.name)))) {
                    mutableState.value = ConnectionState.Connected
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            synchronized(lock) {
                if (webSocket !== socket || closing || mutableState.value != ConnectionState.Connected) return
                val event = try {
                    decodeSessionEvent(text)
                } catch (_: IllegalArgumentException) {
                    SessionEvent.Error("O servidor enviou uma mensagem inesperada.")
                }
                if (event != null && !mutableEvents.tryEmit(event)) {
                    mutableState.value = ConnectionState.Failed("Não foi possível acompanhar os eventos da sala.")
                    webSocket.cancel()
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(lock) {
                if (webSocket !== socket) return
                // A resposta ao fecho impede que o socket fique à espera do cliente.
                webSocket.close(if (code == 1005) 1000 else code, null)
                if (!closing) {
                    mutableState.value = if (code == 4004) {
                        roomNotFound
                    } else {
                        ConnectionState.Closing
                    }
                }
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            val failure = when (code) {
                1000, 1005 -> null
                4004 -> roomNotFound
                else -> ConnectionState.Failed("A ligação à sala foi interrompida.")
            }
            finish(webSocket, failure)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            // O servidor também rejeita a negociação antes do upgrade para salas inexistentes.
            val failure = when (response?.code) {
                403, 404 -> roomNotFound
                else -> ConnectionState.Failed("Não foi possível manter a ligação à sala.")
            }
            finish(webSocket, failure)
        }
    }

    private fun finish(webSocket: WebSocket, reportedFailure: ConnectionState.Failed?) {
        synchronized(lock) {
            if (webSocket !== socket) return
            socket = null
            currentJoin = null
            val pending = nextJoin
            nextJoin = null
            val left = closing
            closing = false
            if (pending != null) {
                open(pending)
            } else {
                val failure = (mutableState.value as? ConnectionState.Failed)
                    ?: reportedFailure
                mutableState.value = if (left) ConnectionState.Disconnected
                    else failure ?: ConnectionState.Disconnected
            }
        }
    }
}

private val roomNotFound = ConnectionState.Failed("Sala inexistente", roomUnavailable = true)
