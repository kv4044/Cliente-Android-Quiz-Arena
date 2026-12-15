package pt.ipt.quizarena.ui.circuit

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.ipt.quizarena.data.Challenge
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.ServerConfig
import pt.ipt.quizarena.data.SessionEvent

@OptIn(ExperimentalCoroutinesApi::class)
class CircuitAttemptTest {
    @Test
    fun requiresOrderAndUninterruptedHoldsAndCompletesOnlyOnce() {
        val attempt = attempt()

        attempt.moveTo(0.75f, 0)
        attempt.advance(1_100)
        assertTrue(attempt.progress().active.isEmpty())

        attempt.moveTo(0.25f, 1_200)
        attempt.moveTo(0.50f, 2_199)
        attempt.moveTo(0.25f, 2_200)
        attempt.advance(3_199)
        assertTrue(attempt.progress().active.isEmpty())
        attempt.advance(3_200)
        assertEquals(listOf("e1"), attempt.progress().active)

        attempt.moveTo(0.75f, 3_300)
        attempt.advance(4_300)
        attempt.moveTo(0.90f, 4_400)
        attempt.moveTo(0.50f, 5_399)
        attempt.moveTo(0.90f, 5_400)
        assertNull(attempt.advance(6_399))
        assertFalse(attempt.progress().done)
        val result = checkNotNull(attempt.advance(6_400))
        val finalProgress = attempt.progress()
        assertTrue(finalProgress.done)
        assertEquals(listOf("e1", "e2"), finalProgress.active)
        assertEquals(7, result.roundIndex)
        assertEquals(2, result.activated)
        assertTrue(result.completed)
        assertEquals(6_400L, result.elapsedMillis)
        assertEquals(
            """{"round_idx":7,"activated":2,"completed":true,"elapsed_ms":6400}""",
            ServerConfig.json.encodeToString(result),
        )
        assertNull(attempt.advance(7_500))
        assertNull(attempt.moveTo(0.90f, 7_600))
    }

    @Test
    fun interruptedAttemptRetainsValidatedNodesAndStopsAtDeadline() {
        val attempt = attempt(durationSeconds = 2.5, holdMillis = 500)
        attempt.moveTo(0.25f, 0)
        attempt.advance(500)
        attempt.moveTo(0.75f, 600)
        attempt.interruptHold()
        attempt.advance(1_600)
        assertEquals(listOf("e1"), attempt.progress().active)
        attempt.advance(2_100)
        attempt.moveTo(0.90f, 2_200)

        assertNull(attempt.advance(2_700))
        assertFalse(attempt.isRunning(2_500))
        assertFalse(attempt.progress().done)
        assertEquals(listOf("e1", "e2"), attempt.progress().active)

        val next = attempt()
        assertEquals(CircuitPosition(0.5f, 0.5f), next.position)
        assertTrue(next.progress().active.isEmpty())
    }

    @Test
    fun progressRunsAtTwelveAndAHalfHertzWithoutMovementAndStopsOnExpiryOrExit() = runTest {
        val expiring = attempt(durationSeconds = 2.0)
        val timestamps = mutableListOf<Long>()
        expiring.emitProgress({ testScheduler.currentTime }) { progress ->
            timestamps.add(testScheduler.currentTime)
            assertEquals(7, progress.roundIndex)
            assertEquals(0.5, progress.x, 0.0)
            assertEquals(0.5, progress.y, 0.0)
            assertFalse(progress.done)
        }
        assertEquals((0L until 2_000L step 80L).toList(), timestamps)
        assertEquals(2_000L, testScheduler.currentTime)

        val next = attempt(startedAtMillis = testScheduler.currentTime)
        val exit = launch { next.emitProgress({ testScheduler.currentTime }) { timestamps.add(testScheduler.currentTime) } }
        advanceTimeBy(161)
        runCurrent()
        exit.cancel()
        advanceTimeBy(1_000)
        assertEquals(listOf(2_000L, 2_080L, 2_160L), timestamps.takeLast(3))
    }

    @Test
    fun publishesNodeValidatedAfterLastPeriodicProgressBeforeExpiry() = runTest {
        val attempt = attempt(durationSeconds = 2.0)
        val sent = mutableListOf<Pair<Long, CircuitProgress>>()
        val ticker = launch {
            attempt.emitProgress({ testScheduler.currentTime }) { sent.add(testScheduler.currentTime to it) }
        }

        advanceTimeBy(950)
        assertNull(attempt.moveTo(0.25f, testScheduler.currentTime))
        advanceTimeBy(1_000)
        assertEquals(1_920L, sent.last().first)
        assertTrue(sent.last().second.active.isEmpty())

        assertNull(attempt.advance(testScheduler.currentTime))
        assertEquals(1_950L, sent.last().first)
        assertEquals(listOf("e1"), sent.last().second.active)
        assertFalse(sent.last().second.done)

        advanceTimeBy(100)
        ticker.join()
        assertNull(attempt.advance(testScheduler.currentTime))
        assertEquals((0L until 2_000L step 80L).toList() + 1_950L, sent.map { it.first })
    }

    private fun attempt(
        durationSeconds: Double = 10.0,
        holdMillis: Long? = null,
        startedAtMillis: Long = 0,
    ): CircuitAttempt {
        val params = ServerConfig.json.parseToJsonElement(
            """{
                "energy_points": [
                    {"id":"e1","x":0.25,"y":0.5,"radius":0.05},
                    {"id":"e2","x":0.75,"y":0.5,"radius":0.05}
                ],
                "goal":{"x":0.9,"y":0.5,"radius":0.05}
                ${if (holdMillis != null) ""","hold_ms":$holdMillis""" else ""}
            }""",
        ).jsonObject
        val round = SessionEvent.RoundStart(
            roundIndex = 7,
            timeSeconds = durationSeconds,
            challenge = Challenge(type = "energy_circuit", params = params),
        )
        return checkNotNull(CircuitAttempt.fromRound(round, startedAtMillis))
    }

    private fun CircuitAttempt.moveTo(x: Float, now: Long) =
        move(CircuitPosition(x - position.x, 0f), now)
}
