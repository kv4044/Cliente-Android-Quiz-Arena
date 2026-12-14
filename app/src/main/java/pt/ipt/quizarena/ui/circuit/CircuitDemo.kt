package pt.ipt.quizarena.ui.circuit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pt.ipt.quizarena.R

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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onExit) {
            Text(stringResource(R.string.circuit_demo_exit))
        }
        CircuitArena(
            prompt = stringResource(R.string.circuit_demo_title),
            description = stringResource(R.string.circuit_demo_description),
            config = ExampleArena,
            active = true,
            onPositionChanged = {},
            modifier = Modifier.weight(1f),
        )
    }
}
