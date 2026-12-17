package dev.anilbeesetti.nextplayer.feature.player

import android.content.Intent
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import androidx.media3.common.listen
import dev.anilbeesetti.nextplayer.feature.player.state.rememberMediaController
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Whether the video was minimised into the in-app floating window. */
object MiniPlayerState {
    var active by mutableStateOf(false)
}

@Composable
fun InAppMiniPlayer() {
    if (!MiniPlayerState.active) return
    val player: Player = rememberMediaController() ?: return
    val context = LocalContext.current
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    val textureView = remember(player) { TextureView(context) }

    LaunchedEffect(player) {
        player.setVideoTextureView(textureView)
        // Attach once more in case the closing player screen cleared the surface afterwards.
        delay(600)
        player.clearVideoTextureView(textureView)
        player.setVideoTextureView(textureView)
        if (!player.isPlaying) player.seekTo(player.currentPosition)
        player.listen { isPlaying = this.isPlaying }
    }

    Box(Modifier.fillMaxSize().zIndex(1f)) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 96.dp)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .width(220.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        offsetX += drag.x
                        offsetY += drag.y
                    }
                }
                .clickable {
                    MiniPlayerState.active = false
                    context.startActivity(Intent(context, PlayerActivity::class.java))
                },
        ) {
            AndroidView(factory = { textureView }, modifier = Modifier.fillMaxSize())
            IconButton(
                onClick = {
                    player.pause()
                    player.stop()
                    player.clearMediaItems()
                    MiniPlayerState.active = false
                },
                modifier = Modifier.align(Alignment.TopEnd),
            ) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            IconButton(
                onClick = { if (player.isPlaying) player.pause() else player.play() },
                modifier = Modifier.align(Alignment.Center),
            ) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", tint = Color.White)
            }
        }
    }
}
