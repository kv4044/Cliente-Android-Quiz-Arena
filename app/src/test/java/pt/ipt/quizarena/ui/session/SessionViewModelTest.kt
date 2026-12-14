package pt.ipt.quizarena.ui.session

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import pt.ipt.quizarena.data.QuizArenaClient

class SessionViewModelTest {
    @Test
    fun rejectedRoomCodeIsDiscarded() = checkCreationRetry(
        MockResponse().setResponseCode(403),
        createAgain = true,
    )

    @Test
    fun finishedRoomCodeIsDiscarded() = checkCreationRetry(
        socket("""{"t":"state","d":{"code":"ABC12","status":"finished"}}"""),
        createAgain = true,
    )

    @Test
    fun transientFailureKeepsCreatedRoomCode() = checkCreationRetry(
        MockResponse().setResponseCode(503),
        createAgain = false,
    )

    @Test
    fun missingRoundChecksRoomAndReconnectsWithoutStartingAgain() = withLobbyModel { model, server ->
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(socket())
        server.enqueue(MockResponse().setBody("""{"status":"running"}"""))
        server.enqueue(room("ABC12", "running"))
        server.enqueue(socket("""{"t":"round_start","d":{"round_idx":0,"challenge":{"type":"multiple_choice"}}}"""))

        selectLevel(model)
        model.createRoom()
        model.state.first { it.screen == SessionScreen.Lobby }
        model.startGame()
        model.state.first { it.canRecoverRound }
        model.recoverRound()
        assertEquals(0, model.state.first { it.screen == SessionScreen.Game }.round?.roundIndex)
        assertRequests(
            server,
            "GET /api/levels",
            "POST /api/sessions",
            "GET /ws/player?code=ABC12",
            "POST /api/sessions/ABC12/start",
            "GET /api/sessions/ABC12",
            "GET /ws/player?code=ABC12",
        )
    }

    private fun checkCreationRetry(rejection: MockResponse, createAgain: Boolean) = withLobbyModel { model, server ->
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(rejection)
        if (createAgain) server.enqueue(room("XYZ98", "lobby"))
        server.enqueue(socket())
        selectLevel(model)

        model.createRoom()
        model.state.first { it.actionError != null }
        model.createRoom()
        val lobby = model.state.first { it.screen == SessionScreen.Lobby }
        assertEquals(if (createAgain) "XYZ98" else "ABC12", lobby.joinedCode)

        assertRequests(server, "GET /api/levels", "POST /api/sessions", "GET /ws/player?code=ABC12")
        if (createAgain) assertRequests(server, "POST /api/sessions")
        assertRequests(server, "GET /ws/player?code=${lobby.joinedCode}")
    }

    private fun withLobbyModel(block: suspend (SessionViewModel, MockWebServer) -> Unit) {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""[{"id":"demo","title":"Demonstração"}]"""))
            runBlocking {
                val modelScope = CoroutineScope(coroutineContext + SupervisorJob())
                val client = QuizArenaClient(
                    OkHttpClient(), server.url("/api/"), server.url("/ws/player").toString(),
                )
                val model = SessionViewModel(client, modelScope, roundTimeoutMillis = 200)
                try {
                    withTimeout(5_000) { block(model, server) }
                } finally {
                    model.leave()
                    modelScope.cancel()
                }
            }
        }
    }

    private suspend fun selectLevel(model: SessionViewModel) {
        model.setName("Ana")
        model.openCreation()
        val levels = model.state.first { it.levels is LevelList.Loaded }.levels as LevelList.Loaded
        model.selectLevel(levels.levels.single())
    }

    private fun room(code: String, status: String) =
        MockResponse().setBody("""{"code":"$code","status":"$status"}""")

    private fun socket(
        event: String = """{"t":"lobby","d":{"players":[{"name":"Ana","score":0}]}}""",
    ) = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text.contains("\"join\"")) webSocket.send(event)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }
    })

    private fun assertRequests(server: MockWebServer, vararg expected: String) {
        val actual = expected.map {
            val request = checkNotNull(server.takeRequest(1, TimeUnit.SECONDS))
            "${request.method} ${request.path}"
        }
        assertEquals(expected.toList(), actual)
    }
}
