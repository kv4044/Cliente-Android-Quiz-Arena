package pt.ipt.quizarena.ui.game

import android.os.SystemClock
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pt.ipt.quizarena.data.CircuitProgress
import pt.ipt.quizarena.data.CircuitResult
import pt.ipt.quizarena.data.PlayerScore
import pt.ipt.quizarena.data.resolveMedia
import pt.ipt.quizarena.ui.circuit.CircuitArena

@Composable
internal fun GameScreen(
    state: GameState,
    error: String?,
    onAnswer: (Int, String) -> Unit,
    onProgress: (CircuitProgress) -> Unit,
    onCircuitResult: (CircuitResult) -> Unit,
    onRetryResults: () -> Unit,
    onLeave: () -> Unit,
) {
    val podium = state.podium
    val round = state.round
    if (podium != null) {
        Text("Pódio final", style = MaterialTheme.typography.headlineLarge)
        ScoreList(podium)
    } else if (round != null) {
        RoundContent(round, state.disconnected, onAnswer, onProgress, onCircuitResult)
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (state.recoveringResults) {
        Text("A consultar os resultados…")
    } else if (state.disconnected && podium == null) {
        OutlinedButton(onClick = onRetryResults) { Text("Consultar resultados") }
    }
    TextButton(onClick = onLeave) {
        Text(if (podium != null) "Voltar ao início" else "Sair da sala")
    }
}

@Composable
private fun RoundContent(
    round: GameRound,
    disconnected: Boolean,
    onAnswer: (Int, String) -> Unit,
    onProgress: (CircuitProgress) -> Unit,
    onCircuitResult: (CircuitResult) -> Unit,
) {
    val start = round.start
    val number = start.roundIndex + 1
    val label = start.totalRounds?.let { "Ronda $number de $it" } ?: "Ronda $number"
    Text(label, style = MaterialTheme.typography.headlineLarge)
    val end = round.end
    if (end != null) {
        when {
            start.challenge.isChoiceQuestion -> {
                when (round.answerOutcome) {
                    AnswerOutcome.Correct -> Text("Acertaste!")
                    AnswerOutcome.Incorrect -> Text("A tua resposta estava errada.")
                    AnswerOutcome.Unanswered -> Text("A ronda terminou sem responderes.")
                    AnswerOutcome.Rejected -> Text("A tua resposta não foi contabilizada.")
                    AnswerOutcome.Unconfirmed -> Text("O servidor não confirmou a tua resposta.")
                    null -> Unit
                }
                end.correctOption?.let { option ->
                    val answer = option.text ?: start.challenge.options.firstOrNull { it.id == option.id }?.text
                        ?: option.id
                    if (answer != null) Text("Resposta certa: $answer")
                }
            }
            start.challenge.type == "energy_circuit" -> {
                Text("Resumo do circuito", style = MaterialTheme.typography.titleMedium)
                round.circuit?.let { attempt ->
                    Text(if (attempt.done) "Circuito concluído" else "Circuito por concluir")
                    Text("Pontos de energia ativados: ${attempt.activatedCount}")
                }
                round.circuitPoints?.let { Text("Pontuação da ronda: $it") }
                val targets = end.correctOption?.let { it.texts.ifEmpty { it.ids } }.orEmpty()
                if (targets.isNotEmpty()) Text(targets.joinToString())
            }
        }
        Text("Classificação", style = MaterialTheme.typography.titleLarge)
        ScoreList(end.scores)
        return
    }

    var remainingMillis by remember(start) {
        mutableLongStateOf((round.deadlineMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0))
    }
    LaunchedEffect(start) {
        while (true) {
            remainingMillis = (round.deadlineMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            if (remainingMillis == 0L) break
            delay((remainingMillis - 1) % 1_000 + 1)
        }
    }
    val seconds = if (remainingMillis == 0L) 0 else (remainingMillis - 1) / 1_000 + 1
    val active = !disconnected && !round.submitted && remainingMillis > 0
    Text("Tempo restante: $seconds s")

    val challenge = start.challenge
    when {
        challenge.isChoiceQuestion -> {
            val prompt = challenge.prompt ?: challenge.question ?: challenge.description
            if (prompt != null) Text(prompt, style = MaterialTheme.typography.titleLarge)
            if (active) challenge.resolveMedia()?.let { QuestionMedia(it) }
            if (!round.submitted) {
                challenge.options.forEach { option ->
                    OutlinedButton(
                        onClick = { onAnswer(start.roundIndex, option.id) },
                        enabled = active,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(option.text) }
                }
            }
        }
        challenge.type == "energy_circuit" -> {
            val attempt = round.circuit
            if (attempt != null) {
                CircuitArena(
                    attempt, active, onProgress, onCircuitResult,
                    Modifier.fillMaxWidth().height(440.dp),
                )
            } else {
                Text("O desafio do circuito está incompleto ou é inválido.")
            }
        }
        else -> Text("Tipo não suportado nesta versão")
    }

    if (!disconnected) {
        when {
            round.answerRejected -> Text("Resposta recusada. A aguardar o fim da ronda.")
            round.acknowledged -> Text("Resposta recebida. A aguardar o fim da ronda.")
            remainingMillis == 0L -> Text("Tempo esgotado. A aguardar o fim da ronda.")
            round.submitted && challenge.type == "energy_circuit" ->
                Text("Circuito concluído. A aguardar o fim da ronda.")
            round.submitted -> Text("A aguardar confirmação da resposta.")
        }
    }
    round.answerCount?.let { count ->
        val total = count.total ?: count.expected
        val answered = if (total == null) "${count.answered}" else "${count.answered}/$total"
        Text("Respostas recebidas: $answered")
    }
}

@Composable
private fun ScoreList(scores: List<PlayerScore>) {
    if (scores.isEmpty()) Text("Sem pontuações.")
    scores.sortedByDescending { it.score }.forEachIndexed { index, player ->
        Text("${index + 1}. ${player.name} · ${player.score} pontos")
    }
}
