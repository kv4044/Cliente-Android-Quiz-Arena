package pt.ipt.quizarena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { QuizArenaApp() }
    }
}

@Preview(showBackground = true)
@Composable
fun QuizArenaApp() {
    MaterialTheme {
        Scaffold { innerPadding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Quiz Arena", style = MaterialTheme.typography.headlineLarge)
                Text("Bem-vindo à arena!", style = MaterialTheme.typography.titleMedium)
                Text("A entrada em salas e os modos de jogo serão implementados nas próximas tarefas.")
            }
        }
    }
}
