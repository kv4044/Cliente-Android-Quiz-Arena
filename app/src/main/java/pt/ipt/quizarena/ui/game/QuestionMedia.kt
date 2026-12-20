package pt.ipt.quizarena.ui.game

import android.view.LayoutInflater
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import pt.ipt.quizarena.R
import pt.ipt.quizarena.data.ChallengeMedia

@Composable
internal fun QuestionMedia(media: ChallengeMedia) {
    if (media.isVideo) QuestionVideo(media.url) else QuestionImage(media.url)
}

@Composable
private fun QuestionImage(url: String) {
    var loading by remember(url) { mutableStateOf(true) }
    var failed by remember(url) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = url,
            contentDescription = "Imagem da pergunta",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onLoading = {
                loading = true
                failed = false
            },
            onSuccess = { loading = false },
            onError = {
                loading = false
                failed = true
            },
        )
        if (loading) CircularProgressIndicator()
        if (failed) Text("Não foi possível carregar a imagem.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun QuestionVideo(url: String) {
    val context = LocalContext.current
    var player by remember(url) { mutableStateOf<ExoPlayer?>(null) }
    var failed by remember(url) { mutableStateOf(false) }

    LifecycleStartEffect(url) {
        failed = false
        val video = ExoPlayer.Builder(context).build()
        video.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        })
        video.setMediaItem(MediaItem.fromUri(url))
        video.prepare()
        player = video
        onStopOrDispose {
            player = null
            video.release()
        }
    }

    if (failed) {
        Text("Não foi possível reproduzir o vídeo.", color = MaterialTheme.colorScheme.error)
    } else {
        AndroidView(
            factory = { LayoutInflater.from(it).inflate(R.layout.question_video, null) as PlayerView },
            modifier = Modifier.fillMaxWidth().height(220.dp),
            update = { it.player = player },
            onRelease = { it.player = null },
        )
    }
}
