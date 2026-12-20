package pt.ipt.quizarena.data

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl

internal data class ChallengeMedia(val url: String, val isVideo: Boolean)

internal fun Challenge.resolveMedia(): ChallengeMedia? {
    val source = mediaUrl?.takeIf { it.isNotBlank() }
        ?: (media?.get("url") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: return null
    val url = ServerConfig.API_BASE_URL.toHttpUrl().resolve("/")?.resolve(source.trim()) ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null

    val kind = mediaType?.takeIf { it.isNotBlank() }
        ?: (media?.get("kind") as? JsonPrimitive)?.contentOrNull
    val extension = url.pathSegments.lastOrNull()?.substringAfterLast('.', "")?.lowercase()
    val isVideo = kind?.trim()?.lowercase()?.startsWith("video") == true ||
        extension in setOf("mp4", "webm", "mov", "m4v", "3gp", "mkv", "ogv")
    return ChallengeMedia(url.toString(), isVideo)
}
