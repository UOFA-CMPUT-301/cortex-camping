package com.example.cortex_camping.playback

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.cortex_camping.model.trailside.TrailClip

class TrailPlaybackController(context: Context) {
    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
    }
    private var onLoop: (() -> Unit)? = null
    private var inBackground = false

    var currentClipId by mutableStateOf<String?>(null)
        private set
    var isPausedByUser by mutableStateOf(false)
        private set
    var isMuted by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set
    var hasFirstFrame by mutableStateOf(false)
        private set
    var videoAspectRatio by mutableStateOf(0f)
        private set

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            isBuffering = state == Player.STATE_BUFFERING
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                videoAspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }

        override fun onRenderedFirstFrame() {
            hasFirstFrame = true
        }

        override fun onPlayerError(error: PlaybackException) {
            hasError = true
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) onLoop?.invoke()
        }
    }

    init {
        player.addListener(listener)
    }

    fun play(clip: TrailClip, onLoop: () -> Unit = {}) {
        this.onLoop = onLoop
        if (clip.id != currentClipId) {
            currentClipId = clip.id
            hasError = false
            hasFirstFrame = false
            isPausedByUser = false
            videoAspectRatio = 0f
            player.setMediaItem(MediaItem.fromUri(clip.videoUrl))
            player.prepare()
        }
        updatePlayWhenReady()
    }

    fun togglePause() {
        isPausedByUser = !isPausedByUser
        updatePlayWhenReady()
    }

    fun toggleMute() {
        isMuted = !isMuted
        player.volume = if (isMuted) 0f else 1f
    }

    fun retry() {
        hasError = false
        player.prepare()
        updatePlayWhenReady()
    }

    fun onAppBackgrounded() {
        inBackground = true
        updatePlayWhenReady()
    }

    fun onAppForegrounded() {
        inBackground = false
        updatePlayWhenReady()
    }

    fun attach(view: PlayerView) {
        view.player = player
    }

    fun detach(view: PlayerView) {
        if (view.player === player) view.player = null
    }

    fun release() {
        onLoop = null
        player.removeListener(listener)
        player.release()
    }

    private fun updatePlayWhenReady() {
        player.playWhenReady = !isPausedByUser && !inBackground
    }
}
