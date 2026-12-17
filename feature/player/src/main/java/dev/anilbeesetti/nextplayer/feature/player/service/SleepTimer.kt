package dev.anilbeesetti.nextplayer.feature.player.service

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Lives outside the activity so it keeps working during background playback. */
object SleepTimer {
    var minutes by mutableStateOf(0)
        private set
    var endOfVideo by mutableStateOf(false)
        private set

    private var player: ExoPlayer? = null
    private var previousPauseAtEnd = false
    private val handler = Handler(Looper.getMainLooper())
    private val pause = Runnable {
        player?.pause()
        minutes = 0
    }
    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) cancel()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (endOfVideo) cancel()
        }
    }

    fun attach(exoPlayer: ExoPlayer) {
        player = exoPlayer
        exoPlayer.addListener(listener)
    }

    fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
    }

    fun start(durationMinutes: Int) {
        cancel()
        minutes = durationMinutes
        handler.postDelayed(pause, durationMinutes * 60_000L)
    }

    fun stopAtEndOfVideo() {
        cancel()
        val exoPlayer = player ?: return
        previousPauseAtEnd = exoPlayer.pauseAtEndOfMediaItems
        exoPlayer.pauseAtEndOfMediaItems = true
        endOfVideo = true
    }

    fun cancel() {
        handler.removeCallbacks(pause)
        minutes = 0
        if (endOfVideo) {
            endOfVideo = false
            player?.pauseAtEndOfMediaItems = previousPauseAtEnd
        }
    }
}
