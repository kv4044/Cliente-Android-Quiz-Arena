package pt.ipt.quizarena.data

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizArenaClientTest {
    @Test
    fun httpPathsAndErrors() = MockWebServer().use { server ->
        val client = client(server)
        server.enqueue(MockResponse().setBody("""[{"id":"basics","title":"Fundamentos","extra":true}]"""))
        server.enqueue(MockResponse().setBody("""{"code":"ABC12","status":"lobby"}"""))
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("""{"code":"ABC12","status":"running"}"""))
        server.enqueue(MockResponse().setBody("""{"code":"ABC12","status":"finished","scores":[]}"""))
        server.enqueue(MockResponse().setBody("""{"unexpected":true}"""))

        runBlocking {
            assertEquals("Fundamentos", (client.getLevels() as ApiResult.Success).value.single().title)
            assertEquals("ABC12", (client.createSession("basics") as ApiResult.Success).value.code)
            assertEquals(ApiResult.Failure("Código de criação inválido", 403), client.createSession("basics", "invalid"))
            assertEquals(ApiResult.Failure("Sala inexistente", 404), client.getSession("ZZZZZ"))
            assertEquals(ApiResult.Success(StartResponse(status = "running")), client.startSession("abc12"))
            assertEquals(ApiResult.Success(SessionResults("ABC12", "finished", emptyList())), client.getResults("ABC12"))
            assertEquals(ApiResult.Failure("O servidor devolveu uma resposta inesperada."), client.getLevels())
        }

        val requests = List(7) { checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) }
        assertEquals(
            listOf("/api/levels", "/api/sessions", "/api/sessions", "/api/sessions/ZZZZZ",
                "/api/sessions/ABC12/start", "/api/sessions/ABC12/results", "/api/levels"),
            requests.map { it.path },
        )
        assertTrue(requests.all { it.getHeader("Content-Type") == "application/json" })
        assertEquals("""{"level_id":"basics"}""", requests[1].body.readUtf8())
        assertEquals("""{"level_id":"basics","code":"invalid"}""", requests[2].body.readUtf8())
        assertEquals("POST", requests[4].method)
    }

    @Test
    fun socketIgnoresUnknownEventsAndClosesBeforeRejoining() = MockWebServer().use { server ->
        val messages = LinkedBlockingQueue<String>()
        val firstClose = LinkedBlockingQueue<Int>()
        val player = client(server).session
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                messages.add(text)
                if (text.contains("\"join\"")) {
                    webSocket.send("""{"t":"lobby","d":{"players":[{"name":"Ana","score":0,"extra":1}]}}""")
                    webSocket.send("""{"t":"new_event","d":[1,2]}""")
                    webSocket.send("""{"t":"error","d":{"msg":"already answered"}}""")
                    webSocket.send("""{"t":"round_start","d":{"round_idx":0,"challenge":{"type":"multiple_choice"}}}""")
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                firstClose.add(code)
                webSocket.close(code, null)
            }
        }))
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.close(4004, null)
            }
        }))

        runBlocking {
            val events = Channel<SessionEvent>(Channel.UNLIMITED)
            val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                player.events.collect { events.send(it) }
            }
            try {
                withTimeout(5_000) {
                    player.connect("abc12", "Ana")
                    assertEquals(SessionEvent.Lobby(listOf(PlayerScore("Ana", 0))), events.receive())
                    assertEquals(SessionEvent.Error("Já respondeste a esta ronda.", answerRejected = true), events.receive())
                    assertEquals(0, (events.receive() as SessionEvent.RoundStart).roundIndex)
                    assertTrue(player.sendAnswer("A"))
                    assertEquals("""{"t":"join","d":{"name":"Ana"}}""", messages.poll(5, TimeUnit.SECONDS))
                    assertEquals("""{"t":"answer","d":{"answer":"A"}}""", messages.poll(5, TimeUnit.SECONDS))
                    player.leave()
                    player.connect("ZZZZZ", "Ana")
                    assertEquals(ConnectionState.Failed("Sala inexistente", roomUnavailable = true), player.state.first { it is ConnectionState.Failed })
                    assertEquals(1000, firstClose.poll(5, TimeUnit.SECONDS))
                    assertFalse(player.sendAnswer("A"))
                }
            } finally {
                player.leave()
                collector.cancel()
            }
        }

        assertEquals("/ws/player?code=ABC12", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals("/ws/player?code=ZZZZZ", server.takeRequest(5, TimeUnit.SECONDS)?.path)
    }

    @Test
    fun bothPlayersReceiveLobbyAndRoundStart() = MockWebServer().use { server ->
        val joined = LinkedBlockingQueue<WebSocket>()
        repeat(2) {
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("\"join\"")) joined.add(webSocket)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                }
            }))
        }
        server.enqueue(MockResponse().setBody("""{"ok":true,"status":"active"}"""))

        runBlocking {
            withTimeout(5_000) {
                val host = client(server)
                val guest = client(server)
                val players = listOf(PlayerScore("Ana", 0), PlayerScore("Bruno", 0))
                val events = listOf(host, guest).map { client ->
                    val channel = Channel<SessionEvent>(Channel.UNLIMITED)
                    val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                        client.session.events.collect { channel.send(it) }
                    }
                    channel to collector
                }
                try {
                    host.session.connect("ABC12", "Ana")
                    guest.session.connect("ABC12", "Bruno")
                    val sockets = List(2) { checkNotNull(joined.poll(5, TimeUnit.SECONDS)) }
                    sockets.forEach {
                        it.send("""{"t":"lobby","d":{"players":[{"name":"Ana","score":0},{"name":"Bruno","score":0}]}}""")
                    }
                    events.forEach { (channel, _) -> assertEquals(SessionEvent.Lobby(players), channel.receive()) }
                    assertEquals(ApiResult.Success(StartResponse(true, "active")), host.startSession("ABC12"))
                    sockets.forEach {
                        it.send("""{"t":"round_start","d":{"round_idx":0,"time_s":20,"challenge":{"type":"multiple_choice"}}}""")
                    }
                    events.forEach { (channel, _) ->
                        assertEquals(20.0, (channel.receive() as SessionEvent.RoundStart).timeSeconds)
                    }
                    sockets.forEach {
                        it.send("""{"t":"round_start","d":{"round_idx":1,"time_s":20.0,"challenge":{"type":"multiple_choice","time_s":20.5}}}""")
                    }
                    events.forEach { (channel, _) ->
                        val round = channel.receive() as SessionEvent.RoundStart
                        assertEquals(1, round.roundIndex)
                        assertEquals(20.0, round.timeSeconds)
                        assertEquals(20.5, round.challenge.timeSeconds)
                    }
                } finally {
                    host.session.leave()
                    guest.session.leave()
                    events.forEach { (_, collector) -> collector.cancel() }
                }
            }
        }
    }

    private fun client(server: MockWebServer) = QuizArenaClient(
        OkHttpClient(), server.url("/api/"), server.url("/ws/player").toString(),
    )
}
