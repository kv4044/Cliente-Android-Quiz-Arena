package pt.ipt.quizarena.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChallengeMediaTest {
    @Test
    fun supportsFlatImageAndNestedVideoFromServer() {
        val image = challenge("""{"type":"multiple_choice","media_url":"/uploads/map.png","media_type":"image/png"}""")
        assertEquals(ChallengeMedia("http://quiz-arena.pmonteiro.ovh/uploads/map.png", false), image.resolveMedia())

        val video = challenge("""{"type":"true_false","media":{"url":"https://example.org/clip","kind":"video/mp4"}}""")
        assertEquals(ChallengeMedia("https://example.org/clip", true), video.resolveMedia())
    }

    @Test
    fun resolvesRelativePathsAndVideoWithoutMimeType() {
        val video = challenge("""{"type":"multiple_choice","media":{"url":"uploads/demo.MP4?v=1"}}""")
        assertEquals(ChallengeMedia("http://quiz-arena.pmonteiro.ovh/uploads/demo.MP4?v=1", true), video.resolveMedia())
    }

    @Test
    fun absentAndInvalidMediaAreIgnored() {
        assertNull(challenge("""{"type":"multiple_choice","media":null}""").resolveMedia())
        assertNull(challenge("""{"type":"multiple_choice","media_url":"file:///private/image.png"}""").resolveMedia())
        assertNull(challenge("""{"type":"multiple_choice","media_url":"https://user:pass@example.org/image.png"}""").resolveMedia())
    }

    private fun challenge(json: String): Challenge = ServerConfig.json.decodeFromString(json)
}
