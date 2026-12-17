package dev.anilbeesetti.nextplayer.feature.player.service

import android.content.Context
import android.media.MediaCodec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter

/** Frame stepping and the FPS limit (hardware decoders only). */
object FrameControl {
    var fpsLimit by mutableIntStateOf(0)
        private set
    private var player: ExoPlayer? = null

    fun attach(context: Context, exoPlayer: ExoPlayer) {
        player = exoPlayer
        fpsLimit = prefs(context).getInt("fps", 0)
    }

    fun detach() {
        player = null
    }

    fun cycleFpsLimit(context: Context) {
        fpsLimit = when (fpsLimit) {
            0 -> 30
            30 -> 24
            else -> 0
        }
        prefs(context).edit().putInt("fps", fpsLimit).apply()
    }

    fun step(forward: Boolean) {
        val exoPlayer = player ?: return
        val rate = exoPlayer.videoFormat?.frameRate?.takeIf { it > 0 } ?: 30f
        val frameMs = (1000 / rate).toLong().coerceAtLeast(1) + 1
        val previous = exoPlayer.seekParameters
        exoPlayer.pause()
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        exoPlayer.seekTo((exoPlayer.currentPosition + if (forward) frameMs else -frameMs).coerceAtLeast(0))
        exoPlayer.setSeekParameters(previous)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("player_frames", Context.MODE_PRIVATE)

    fun codecFactory(delegate: MediaCodecAdapter.Factory) = MediaCodecAdapter.Factory { configuration ->
        val adapter = delegate.createAdapter(configuration)
        if (MimeTypes.isVideo(configuration.format.sampleMimeType)) FrameDroppingAdapter(adapter) else adapter
    }

    private class FrameDroppingAdapter(private val adapter: MediaCodecAdapter) : MediaCodecAdapter by adapter {
        private val times = HashMap<Int, Long>()
        private var nextFrameUs = 0L

        override fun dequeueOutputBufferIndex(bufferInfo: MediaCodec.BufferInfo): Int {
            val index = adapter.dequeueOutputBufferIndex(bufferInfo)
            if (index >= 0) times[index] = bufferInfo.presentationTimeUs
            return index
        }

        override fun releaseOutputBuffer(index: Int, render: Boolean) {
            adapter.releaseOutputBuffer(index, render && keep(index))
        }

        override fun releaseOutputBuffer(index: Int, renderTimeStampNs: Long) {
            if (keep(index)) {
                adapter.releaseOutputBuffer(index, renderTimeStampNs)
            } else {
                adapter.releaseOutputBuffer(index, false)
            }
        }

        private fun keep(index: Int): Boolean {
            val limit = fpsLimit
            val time = times[index] ?: return true
            if (limit == 0) return true
            val interval = 1_000_000L / limit
            val ahead = nextFrameUs - time
            val jumped = ahead > 1_000_000L // seeked backwards
            if (!jumped && ahead > 2_000L) return false
            nextFrameUs = if (jumped || -ahead > interval) time + interval else nextFrameUs + interval
            return true
        }
    }
}
