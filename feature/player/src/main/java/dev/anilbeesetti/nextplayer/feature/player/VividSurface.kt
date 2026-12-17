package dev.anilbeesetti.nextplayer.feature.player

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player

/** Video output with boosted saturation and contrast. [strength] is 0..1. */
@Composable
internal fun VividSurface(player: Player, strength: Float, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val textureView = remember { TextureView(context) }
    DisposableEffect(player) {
        player.setVideoTextureView(textureView)
        // Redraw the current frame if paused.
        if (!player.isPlaying) player.seekTo(player.currentPosition)
        onDispose { player.clearVideoTextureView(textureView) }
    }
    AndroidView(
        factory = { textureView },
        modifier = modifier,
        update = { it.setLayerPaint(vividPaint(strength)) },
    )
}

private fun vividPaint(strength: Float): Paint {
    val contrast = 1f + 0.25f * strength
    val shift = 255f * (0.5f * (1f - contrast) + 0.02f * strength)
    val matrix = ColorMatrix().apply { setSaturation(1f + 0.7f * strength) }
    matrix.postConcat(
        ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, shift,
                0f, contrast, 0f, 0f, shift,
                0f, 0f, contrast, 0f, shift,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
    return Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
}
