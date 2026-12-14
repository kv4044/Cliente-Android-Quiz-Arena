package pt.ipt.quizarena.ui.circuit

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pt.ipt.quizarena.R

private const val DEMO_DURATION_SECONDS = 45

private val ExampleArena = CircuitArenaConfig(
    energyPoints = listOf(
        EnergyPoint("e1", CircuitTarget(CircuitPosition(0.25f, 0.30f), 0.06f)),
        EnergyPoint("e2", CircuitTarget(CircuitPosition(0.70f, 0.45f), 0.06f)),
        EnergyPoint("e3", CircuitTarget(CircuitPosition(0.40f, 0.75f), 0.06f)),
    ),
    goal = CircuitTarget(CircuitPosition(0.80f, 0.85f), 0.08f),
)

@Composable
internal fun CircuitDemo(onExit: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onExit)
    val title = stringResource(R.string.circuit_demo_title)
    val instructions = stringResource(R.string.circuit_demo_description)
    val attempt = remember(title, instructions) {
        val start = SystemClock.elapsedRealtime()
        CircuitAttempt(
            roundIndex = 0,
            prompt = title,
            description = instructions,
            config = ExampleArena,
            holdMillis = 1_000,
            startedAtMillis = start,
            expiresAtMillis = start + DEMO_DURATION_SECONDS * 1_000L,
        )
    }
    val done = attempt.done
    var secondsLeft by remember(attempt) { mutableIntStateOf(DEMO_DURATION_SECONDS) }
    LaunchedEffect(attempt, done) {
        if (done) return@LaunchedEffect
        while (true) {
            val remainingMillis = (attempt.expiresAtMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            secondsLeft = ((remainingMillis + 999) / 1_000).toInt()
            if (remainingMillis == 0L) break
            // Wake at the next displayed second, using the same deadline as the attempt.
            delay(remainingMillis - (secondsLeft - 1) * 1_000L)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onExit) {
            Text(stringResource(R.string.circuit_demo_exit))
        }
        Text(
            text = when {
                done -> stringResource(R.string.circuit_demo_completed)
                secondsLeft == 0 -> stringResource(R.string.circuit_demo_expired)
                else -> stringResource(R.string.circuit_demo_time_remaining, secondsLeft)
            },
            style = MaterialTheme.typography.titleMedium,
        )
        CircuitArena(
            attempt = attempt,
            active = true,
            onProgress = {},
            onResult = {},
            modifier = Modifier.weight(1f),
        )
    }
}
