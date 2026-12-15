package pt.ipt.quizarena.ui.session

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pt.ipt.quizarena.R

@Composable
internal fun SessionRoute(onOpenCircuitDemo: () -> Unit, model: SessionViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    BackHandler(enabled = state.screen != SessionScreen.Entry || state.busy, onBack = model::leave)

    Scaffold { padding ->
        key(state.screen) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                    .verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (state.screen) {
                    SessionScreen.Entry -> Entry(state, model, onOpenCircuitDemo)
                    SessionScreen.Creation -> Creation(state, model)
                    SessionScreen.Lobby -> Lobby(state, model)
                    SessionScreen.Game -> Game(state, model::leave)
                }
            }
        }
    }
}

@Composable
private fun Entry(state: SessionUiState, model: SessionViewModel, onOpenCircuitDemo: () -> Unit) {
    Text("Quiz Arena", style = MaterialTheme.typography.headlineLarge)
    OutlinedTextField(
        value = state.name,
        onValueChange = model::setName,
        label = { Text("Nome do jogador") },
        singleLine = true,
        enabled = !state.busy,
        isError = state.nameError != null,
        supportingText = state.nameError?.let { message -> { Text(message) } },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.roomCode,
        onValueChange = model::setRoomCode,
        label = { Text("Código da sala") },
        singleLine = true,
        enabled = !state.busy,
        isError = state.actionError != null,
        supportingText = state.actionError?.let { message -> { Text(message) } },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = model::joinRoom, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text("Entrar numa sala")
    }
    if (state.busy) Progress("A aguardar confirmação da sala…")
    OutlinedButton(onClick = model::openCreation, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text("Criar sala de teste")
    }
    TextButton(onClick = onOpenCircuitDemo, enabled = !state.busy) {
        Text(stringResource(R.string.circuit_demo_open))
    }
}

@Composable
private fun Creation(state: SessionUiState, model: SessionViewModel) {
    Text("Criar sala de teste", style = MaterialTheme.typography.headlineLarge)
    when (val options = state.levels) {
        LevelList.Loading -> Progress("A carregar níveis públicos…")
        is LevelList.Failed -> {
            ErrorMessage(options.message)
            OutlinedButton(onClick = model::retryLevels) { Text("Tentar novamente") }
        }
        is LevelList.Loaded -> if (options.levels.isEmpty()) {
            Text("Não há níveis públicos disponíveis.")
        } else {
            Text("Escolhe um nível", style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                options.levels.forEach { level ->
                    val selected = level == state.selectedLevel
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = selected,
                            enabled = !state.busy,
                            role = Role.RadioButton,
                            onClick = { model.selectLevel(level) },
                        ).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = selected, onClick = null, enabled = !state.busy)
                        Text(level.title)
                    }
                }
            }
            OutlinedTextField(
                value = state.creationCode,
                onValueChange = model::setCreationCode,
                label = { Text("Código de criação (opcional)") },
                singleLine = true,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = model::createRoom,
                enabled = state.selectedLevel != null && !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Criar e entrar na sala")
            }
            if (state.busy) Progress("A preparar a sala…")
            state.actionError?.let { ErrorMessage(it) }
        }
    }
    TextButton(onClick = model::leave) { Text("Voltar ao início") }
}

@Composable
private fun Lobby(state: SessionUiState, model: SessionViewModel) {
    val context = LocalContext.current
    Text("Código da sala", style = MaterialTheme.typography.titleMedium)
    Text(state.joinedCode, style = MaterialTheme.typography.displayMedium)
    OutlinedButton(onClick = {
        val invite = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Entra na minha sala do Quiz Arena com o código ${state.joinedCode}.")
        }
        context.startActivity(Intent.createChooser(invite, "Partilhar convite"))
    }) {
        Text("Partilhar código")
    }

    Text("Jogadores (${state.players.size})", style = MaterialTheme.typography.titleLarge)
    state.players.forEach { player -> Text(player.name) }

    if (state.creator && !state.roundUnavailable) {
        Button(
            onClick = model::startGame,
            enabled = !state.busy && !state.awaitingRound,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Começar jogo")
        }
        if (state.busy || (state.awaitingRound && !state.canRecoverRound)) {
            Progress("A aguardar a primeira ronda…")
        }
    } else if (!state.creator) {
        Text("A aguardar o início do jogo.")
    }
    state.actionError?.let { ErrorMessage(it) }
    if (state.canRecoverRound) {
        OutlinedButton(onClick = model::recoverRound, enabled = !state.busy) {
            Text("Recuperar a ligação à ronda")
        }
    }
    TextButton(onClick = model::leave) { Text("Sair da sala") }
}

@Composable
private fun Game(state: SessionUiState, leave: () -> Unit) {
    val round = state.round ?: return
    Text("Ronda ${round.roundIndex + 1}", style = MaterialTheme.typography.headlineLarge)
    val prompt = round.challenge.prompt ?: round.challenge.question ?: round.challenge.description
    if (!prompt.isNullOrBlank()) Text(prompt)
    state.actionError?.let { ErrorMessage(it) }
    TextButton(onClick = leave) { Text("Sair da sala") }
}

@Composable
private fun Progress(message: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.padding(4.dp))
        Text(message)
    }
}

@Composable
private fun ErrorMessage(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error)
}
