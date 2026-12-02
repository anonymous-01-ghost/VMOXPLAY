package com.appsmarttechnology.vmoxplay.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

private const val DEMO_VIDEO_URL =
    "https://storage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"

@Composable
fun DemoPlayerScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var playbackError by remember { mutableStateOf<String?>(null) }

    val player = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(DEMO_VIDEO_URL))
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    playbackError = "No se pudo cargar el vídeo de muestra. Comprueba tu conexión e inténtalo de nuevo."
                }
            })
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player, lifecycleOwner) {
        var resumeAfterPause = true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    resumeAfterPause = player.playWhenReady
                    player.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (resumeAfterPause) player.play()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    Column(
        modifier.fillMaxSize().background(Color(0xFF080B12)).padding(20.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B2A39)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("‹  Volver", color = Color(0xFF68D8D0))
        }
        Spacer(Modifier.height(22.dp))
        Text("Reproductor de prueba", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text(
            "Big Buck Bunny · vídeo de muestra",
            color = Color(0xFF68D8D0),
            modifier = Modifier.padding(top = 7.dp)
        )
        Spacer(Modifier.height(18.dp))
        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            update = { it.player = player }
        )
        playbackError?.let { message ->
            Text(message, color = Color(0xFFFFA4A4), modifier = Modifier.padding(top = 14.dp))
            Button(
                onClick = {
                    playbackError = null
                    player.seekTo(0)
                    player.prepare()
                    player.play()
                },
                modifier = Modifier.padding(top = 8.dp)
            ) { Text("Reintentar") }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Este clip es únicamente una prueba técnica del reproductor; no corresponde a la película o serie seleccionada en el catálogo.",
            color = Color(0xFF9BA8B9)
        )
        Text(
            "Big Buck Bunny · Blender Foundation · Creative Commons Attribution 3.0",
            color = Color(0xFF748297),
            modifier = Modifier.padding(top = 10.dp)
        )
    }
}
