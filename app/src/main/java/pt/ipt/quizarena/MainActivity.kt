package pt.ipt.quizarena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pt.ipt.quizarena.ui.circuit.CircuitDemo

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuizArenaApp() }
    }
}

@Preview(showBackground = true)
@Composable
fun QuizArenaApp() {
    var showCircuitDemo by rememberSaveable { mutableStateOf(false) }

    MaterialTheme {
        Scaffold { innerPadding ->
            val screenModifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp)
            if (showCircuitDemo) {
                CircuitDemo(onExit = { showCircuitDemo = false }, modifier = screenModifier)
            } else {
                Column(
                    modifier = screenModifier,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Text("Quiz Arena", style = MaterialTheme.typography.headlineLarge)
                    Text("Bem-vindo à arena!", style = MaterialTheme.typography.titleMedium)
                    Text("A entrada em salas e as partidas serão implementadas nas próximas tarefas.")
                    Button(onClick = { showCircuitDemo = true }) {
                        Text(stringResource(R.string.circuit_demo_open))
                    }
                }
            }
        }
    }
}
