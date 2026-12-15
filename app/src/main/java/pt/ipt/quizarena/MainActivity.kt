package pt.ipt.quizarena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pt.ipt.quizarena.ui.circuit.CircuitDemo
import pt.ipt.quizarena.ui.session.SessionRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuizArenaApp() }
    }
}

@Composable
private fun QuizArenaApp() {
    var showCircuitDemo by rememberSaveable { mutableStateOf(false) }
    MaterialTheme {
        if (showCircuitDemo) {
            BackHandler { showCircuitDemo = false }
            Scaffold { padding ->
                CircuitDemo(
                    onExit = { showCircuitDemo = false },
                    modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                )
            }
        } else {
            SessionRoute(onOpenCircuitDemo = { showCircuitDemo = true })
        }
    }
}
