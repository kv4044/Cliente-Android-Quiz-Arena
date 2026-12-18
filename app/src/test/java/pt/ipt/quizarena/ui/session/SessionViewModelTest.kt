package pt.ipt.quizarena.ui.session

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.ipt.quizarena.data.QuizArenaClient
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.CircuitResult
import pt.ipt.quizarena.ui.game.AnswerOutcome

class SessionViewModelTest {
    @Test
    fun roundsUseOneSocketAndOnlyServerEventsRevealResults() {
        var now = 0L
        withLobbyModel(clock = { now }) { model, server ->
            val connected = CompletableDeferred<WebSocket>()
            val sent = Channel<String>(Channel.UNLIMITED)
            server.enqueue(room("ABC12", "lobby"))
            server.enqueue(socket(onJoin = { connected.complete(it) }, onAction = { sent.trySend(it) }))
            selectLevel(model)
            model.createRoom()
            val ws = connected.await()
            model.state.first { it.screen == SessionScreen.Lobby }

            val quiz = """{"type":"multiple_choice","prompt":"Capital?","options":[{"id":"lis","text":"Lisboa"},{"id":"opo","text":"Porto"}]}"""
            ws.send("""{"t":"round_start","d":{"round_idx":0,"total_rounds":5,"time_s":5,"challenge":$quiz}}""")
            model.state.first { it.round?.roundIndex == 0 }
            model.answer(0, "missing")
            model.answer(0, "lis")
            model.answer(0, "lis")
            assertEquals("""{"t":"answer","d":{"answer":"lis"}}""", sent.receive())
            ws.send("""{"t":"answer_ack","d":{"round_idx":0}}""")
            ws.send("""{"t":"answer_count","d":{"round_idx":0,"answered":1,"total":2}}""")
            val waiting = model.state.first { it.game.round?.answerCount?.answered == 1 }.game.round!!
            assertTrue(waiting.acknowledged)
            assertEquals("lis", waiting.submittedOptionId)
            assertNull(waiting.end)
            assertNull(waiting.answerOutcome)

            ws.send("""{"t":"round_end","d":{"round_idx":0,"correct_option":{"id":"lis","text":"Lisboa"},"scores":[{"name":"Ana","score":19}]}}""")
            val corrected = model.state.first { it.game.round?.end != null }.game.round!!
            assertEquals(AnswerOutcome.Correct, corrected.answerOutcome)
            assertEquals("Lisboa", corrected.end!!.correctOption?.text)
            assertEquals(19, corrected.end.scores.single().score)

            val circuit = """{"type":"energy_circuit","params":{"energy_points":[],"goal":{"x":0.5,"y":0.5,"radius":0.1}}}"""
            ws.send("""{"t":"round_start","d":{"round_idx":1,"time_s":5,"challenge":$circuit}}""")
            assertTrue(model.state.first { it.round?.roundIndex == 1 }.game.round?.circuit != null)
            model.sendCircuitProgress(CircuitProgress(0, 0.5, 0.5, emptyList(), false))
            model.sendCircuitProgress(CircuitProgress(1, 0.5, 0.5, emptyList(), true))
            model.sendCircuitResult(CircuitResult(1, 0, true, 1_000))
            assertEquals("""{"t":"progress","d":{"round_idx":1,"x":0.5,"y":0.5,"active":[],"done":true}}""", sent.receive())
            assertEquals("""{"t":"circuit_result","d":{"round_idx":1,"activated":0,"completed":true,"elapsed_ms":1000}}""", sent.receive())
            ws.send("""{"t":"circuit_score","d":{"round_idx":1,"points":7}}""")
            ws.send("""{"t":"round_end","d":{"round_idx":1,"correct_option":{"id":null,"text":null,"ids":[],"texts":[]},"scores":[{"name":"Ana","score":26}]}}""")
            val summary = model.state.first { it.game.round?.end?.roundIndex == 1 }.game.round!!
            assertEquals(7, summary.circuitPoints)
            assertEquals(26, summary.end!!.scores.single().score)

            ws.send("""{"t":"round_start","d":{"round_idx":2,"time_s":5,"challenge":$quiz}}""")
            model.state.first { it.round?.roundIndex == 2 }
            now = 5_000
            model.answer(2, "lis")
            assertFalse(model.state.value.game.round!!.submitted)
            ws.send("""{"t":"round_start","d":{"round_idx":1,"time_s":5,"challenge":$circuit}}""")
            ws.send("""{"t":"round_end","d":{"round_idx":1,"scores":[]}}""")
            ws.send("""{"t":"answer_count","d":{"round_idx":1,"answered":99}}""")
            ws.send("""{"t":"answer_count","d":{"round_idx":2,"answered":0}}""")
            val expired = model.state.first { it.game.round?.answerCount?.answered == 0 }.game.round!!
            assertEquals(2, expired.start.roundIndex)
            assertNull(expired.end)
            assertFalse(expired.isActive(now))
            ws.send("""{"t":"round_end","d":{"round_idx":2,"correct_option":{"id":"lis"},"scores":[]}}""")
            assertEquals(AnswerOutcome.Unanswered, model.state.first { it.game.round?.end?.roundIndex == 2 }.game.round?.answerOutcome)

            ws.send("""{"t":"round_start","d":{"round_idx":3,"time_s":5,"challenge":$quiz}}""")
            assertNull(model.state.first { it.round?.roundIndex == 3 }.game.round?.submittedOptionId)
            model.answer(3, "opo")
            assertEquals("""{"t":"answer","d":{"answer":"opo"}}""", sent.receive())
            ws.send("""{"t":"error","d":{"msg":"round expired","round_idx":2}}""")
            ws.send("""{"t":"answer_ack","d":{"round_idx":3}}""")
            ws.send("""{"t":"round_end","d":{"round_idx":3,"correct_option":{"id":"lis"},"scores":[]}}""")
            assertEquals(AnswerOutcome.Incorrect, model.state.first { it.game.round?.end?.roundIndex == 3 }.game.round?.answerOutcome)
            ws.send("""{"t":"round_start","d":{"round_idx":4,"time_s":5,"challenge":{"type":"future_type"}}}""")
            assertEquals("future_type", model.state.first { it.round?.roundIndex == 4 }.round?.challenge?.type)
            ws.send("""{"t":"game_over","d":{"scores":[{"name":"Ana","score":26}]}}""")
            assertEquals(26, model.state.first { it.game.podium != null }.game.podium!!.single().score)
            model.leave()
            assertEquals(SessionScreen.Entry, model.state.value.screen)
        }
    }

    @Test
    fun trueFalseUsesServerOptionIdsAndWaitsForServerCorrection() = withLobbyModel { model, server ->
        val connected = CompletableDeferred<WebSocket>()
        val sent = Channel<String>(Channel.UNLIMITED)
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(socket(onJoin = { connected.complete(it) }, onAction = { sent.trySend(it) }))
        selectLevel(model)
        model.createRoom()
        val ws = connected.await()
        model.state.first { it.screen == SessionScreen.Lobby }

        listOf("true_false", "boolean").forEachIndexed { index, type ->
            ws.send("""{"t":"round_start","d":{"round_idx":$index,"time_s":5,"challenge":{"type":"$type","prompt":"A água ferve a 100 °C ao nível do mar.","options":[{"id":"A","text":"Verdadeiro"},{"id":"B","text":"Falso"}]}}}""")
            val round = model.state.first { it.round?.roundIndex == index }.game.round!!
            assertTrue(round.start.challenge.isChoiceQuestion)
            assertEquals(listOf("Verdadeiro", "Falso"), round.start.challenge.options.map { it.text })
            val option = if (index == 0) "A" else "B"
            model.answer(index, "missing")
            assertFalse(model.state.value.game.round!!.submitted)
            model.answer(index, option)
            model.answer(index, option)
            assertEquals("""{"t":"answer","d":{"answer":"$option"}}""", sent.receive())
            ws.send("""{"t":"answer_ack","d":{"round_idx":$index}}""")
            assertNull(model.state.first { it.game.round?.acknowledged == true }.game.round?.answerOutcome)
            ws.send("""{"t":"round_end","d":{"round_idx":$index,"correct_option":{"id":"A"},"scores":[]}}""")
            val outcome = if (index == 0) AnswerOutcome.Correct else AnswerOutcome.Incorrect
            assertEquals(outcome, model.state.first { it.game.round?.end?.roundIndex == index }.game.round?.answerOutcome)
        }
        assertTrue(sent.tryReceive().isFailure)
    }

    @Test
    fun correctOptionIsNotCountedWhenServerRejectsOrDoesNotConfirmAnswer() = withLobbyModel { model, server ->
        val connected = CompletableDeferred<WebSocket>()
        val sent = Channel<String>(Channel.UNLIMITED)
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(socket(onJoin = { connected.complete(it) }, onAction = { sent.trySend(it) }))
        selectLevel(model)
        model.createRoom()
        val ws = connected.await()
        model.state.first { it.screen == SessionScreen.Lobby }

        val replies = listOf(
            """{"t":"error","d":{"msg":"round expired"}}""" to AnswerOutcome.Rejected,
            """{"t":"answer_ack","d":{"accepted":false,"round_idx":1}}""" to AnswerOutcome.Rejected,
            null to AnswerOutcome.Unconfirmed,
        )
        replies.forEachIndexed { index, (reply, outcome) ->
            ws.send("""{"t":"round_start","d":{"round_idx":$index,"time_s":5,"challenge":{"type":"multiple_choice","options":[{"id":"lis","text":"Lisboa"}]}}}""")
            model.state.first { it.round?.roundIndex == index }
            model.answer(index, "lis")
            assertEquals("""{"t":"answer","d":{"answer":"lis"}}""", sent.receive())
            if (reply != null) ws.send(reply)
            ws.send("""{"t":"round_end","d":{"round_idx":$index,"correct_option":{"id":"lis"},"scores":[{"name":"Ana","score":0}]}}""")
            val round = model.state.first { it.game.round?.end?.roundIndex == index }.game.round!!
            assertEquals("lis", round.submittedOptionId)
            assertEquals(outcome, round.answerOutcome)
            assertEquals(0, round.end!!.scores.single().score)
        }
    }

    @Test
    fun connectionLossRecoversPodiumFromResultsEndpoint() = withLobbyModel { model, server ->
        val connected = CompletableDeferred<WebSocket>()
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(socket(onJoin = { connected.complete(it) }))
        server.enqueue(MockResponse().setBody("""{"code":"ABC12","status":"finished","scores":[{"name":"Ana","score":41}]}"""))
        selectLevel(model)
        model.createRoom()
        val ws = connected.await()
        model.state.first { it.screen == SessionScreen.Lobby }
        ws.send("""{"t":"round_start","d":{"round_idx":0,"time_s":5,"challenge":{"type":"future_type"}}}""")
        model.state.first { it.screen == SessionScreen.Game }
        ws.close(1000, null)
        assertEquals(41, model.state.first { it.game.podium != null }.game.podium!!.single().score)
        assertRequests(server, "GET /api/levels", "POST /api/sessions", "GET /ws/player?code=ABC12", "GET /api/sessions/ABC12/results")
    }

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

    @Test
    fun activeRoomWithoutRoundReplayWaitsForNextRoundOnSameConnection() = withLobbyModel { model, server ->
        val rejoined = CompletableDeferred<WebSocket>()
        server.enqueue(room("ABC12", "lobby"))
        server.enqueue(socket())
        server.enqueue(MockResponse().setBody("""{"status":"active"}"""))
        server.enqueue(MockResponse().setBody("""{"code":"ABC12","status":"active","current_round":0}"""))
        server.enqueue(socket(onJoin = { webSocket ->
            webSocket.send("""{"t":"state","d":{"code":"ABC12","status":"active","current_round":0}}""")
            rejoined.complete(webSocket)
        }))

        selectLevel(model)
        model.createRoom()
        model.state.first { it.screen == SessionScreen.Lobby }
        model.startGame()
        model.state.first { it.canRecoverRound }
        model.recoverRound()
        val webSocket = rejoined.await()
        val waiting = model.state.first { it.roundUnavailable }
        assertEquals(SessionScreen.Lobby, waiting.screen)
        assertFalse(waiting.canRecoverRound)
        assertNull(waiting.round)
        assertTrue(waiting.actionError.orEmpty().contains("Não foi possível recuperar a ronda em curso"))

        model.recoverRound()
        model.startGame()
        assertTrue(webSocket.send("""{"t":"round_start","d":{"round_idx":1,"challenge":{"type":"multiple_choice"}}}"""))
        val next = model.state.first { it.screen == SessionScreen.Game }
        assertEquals(1, next.round?.roundIndex)
        assertFalse(next.roundUnavailable)
        assertNull(next.actionError)
        assertRequests(
            server,
            "GET /api/levels",
            "POST /api/sessions",
            "GET /ws/player?code=ABC12",
            "POST /api/sessions/ABC12/start",
            "GET /api/sessions/ABC12",
            "GET /ws/player?code=ABC12",
        )
        assertEquals(6, server.requestCount)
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

    private fun withLobbyModel(
        clock: () -> Long = { 0L },
        block: suspend (SessionViewModel, MockWebServer) -> Unit,
    ) {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""[{"id":"demo","title":"Demonstração"}]"""))
            runBlocking {
                val modelScope = CoroutineScope(coroutineContext + SupervisorJob())
                val client = QuizArenaClient(
                    OkHttpClient(), server.url("/api/"), server.url("/ws/player").toString(),
                )
                val model = SessionViewModel(client, modelScope, roundTimeoutMillis = 200, clock = clock)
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
        onJoin: (WebSocket) -> Unit = {},
        onAction: (String) -> Unit = {},
    ) = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text.contains("\"join\"")) {
                webSocket.send(event)
                onJoin(webSocket)
            } else {
                onAction(text)
            }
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
