package pt.ipt.quizarena.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val message: String, val statusCode: Int? = null) : ApiResult<Nothing>
}

/** Reutilizar a mesma instância nos ecrãs de entrada, lobby e jogo. */
class QuizArenaClient internal constructor(
    private val http: OkHttpClient,
    private val apiBase: HttpUrl,
    socketUrl: String,
) {
    constructor() : this(
        OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .build(),
        ServerConfig.API_BASE_URL.toHttpUrl(),
        ServerConfig.PLAYER_SOCKET_URL,
    )

    private val json = ServerConfig.json
    private val jsonMediaType = "application/json".toMediaType()

    val session = PlayerConnection(
        http.newBuilder().pingInterval(20, TimeUnit.SECONDS).build(),
        Request.Builder().url(socketUrl).build().url,
    )

    suspend fun getLevels(): ApiResult<List<PublicLevel>> = request(apiBase.resolve("levels")!!)

    suspend fun createSession(levelId: String, creationCode: String? = null): ApiResult<RoomState> {
        val body = CreateSessionRequest(levelId, creationCode?.trim()?.takeIf(String::isNotEmpty))
        return request(apiBase.resolve("sessions")!!, json.encodeToString(body), creating = true)
    }

    suspend fun getSession(roomCode: String): ApiResult<RoomState> =
        request(sessionUrl(roomCode).build())

    suspend fun startSession(roomCode: String): ApiResult<StartResponse> =
        request(sessionUrl(roomCode).addPathSegment("start").build(), "{}")

    suspend fun getResults(roomCode: String): ApiResult<SessionResults> =
        request(sessionUrl(roomCode).addPathSegment("results").build())

    private fun sessionUrl(roomCode: String) = apiBase.newBuilder()
        .addPathSegment("sessions")
        .addPathSegment(roomCode.trim().uppercase())

    private suspend inline fun <reified T> request(
        url: HttpUrl,
        body: String? = null,
        creating: Boolean = false,
    ): ApiResult<T> = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(url).header("Content-Type", "application/json")
        if (body != null) request.post(body.encodeToByteArray().toRequestBody(jsonMediaType))
        val call = http.newCall(request.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resume(ApiResult.Failure("Não foi possível contactar o servidor."))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = response.use {
                    when {
                        !it.isSuccessful -> httpError(it.code, creating)
                        else -> try {
                            ApiResult.Success(json.decodeFromString<T>(it.body?.string().orEmpty()))
                        } catch (_: IOException) {
                            ApiResult.Failure("A ligação ao servidor foi interrompida.")
                        } catch (_: IllegalArgumentException) {
                            ApiResult.Failure("O servidor devolveu uma resposta inesperada.")
                        }
                    }
                }
                continuation.resume(result)
            }
        })
    }

    private fun httpError(status: Int, creating: Boolean): ApiResult.Failure {
        val message = when {
            status == 403 && creating -> "Código de criação inválido"
            status == 404 && !creating -> "Sala inexistente"
            status == 410 -> "Sessão expirada"
            status in 500..599 -> "O servidor está temporariamente indisponível."
            else -> "O servidor recusou o pedido (HTTP $status)."
        }
        return ApiResult.Failure(message, status)
    }
}
