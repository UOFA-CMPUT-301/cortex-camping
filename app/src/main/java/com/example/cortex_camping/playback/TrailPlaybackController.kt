package com.example.cortex_camping.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.cortex_camping.model.trailside.TrailClip

/**
 * Plays Trailside clips one at a time on a single looping [ExoPlayer], and exposes its state
 * to Compose. Call [release] when done.
 */
@OptIn(UnstableApi::class)
class TrailPlaybackController(context: Context) {
    // Reading through the disk cache means loops and replays don't download the clip again.
    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(TrailVideoCache.dataSourceFactory(context)))
        .setLoadControl(fastStartLoadControl())
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }
    private val preloader = TrailVideoPreloader.get(context)
    private var onLoop: (() -> Unit)? = null
    private var inBackground = false

    /** The clip loaded in the player, or null before the first [play]. */
    var currentClipId by mutableStateOf<String?>(null)
        private set
    /** True if the user paused playback. */
    var isPausedByUser by mutableStateOf(false)
        private set
    /** True if the sound is off. */
    var isMuted by mutableStateOf(false)
        private set
    /** True while the player is waiting for data. */
    var isBuffering by mutableStateOf(false)
        private set
    /** True if the current clip failed to play. */
    var hasError by mutableStateOf(false)
        private set
    /** True once the current clip's first frame has been drawn. */
    var hasFirstFrame by mutableStateOf(false)
        private set
    /** Width / height of the current clip, 0 until it's known. */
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

    /**
     * Plays [clip], loading it first if it isn't the current clip.
     *
     * @param clip the clip to play
     * @param onLoop called every time the clip loops back to the start
     */
    fun play(clip: TrailClip, onLoop: () -> Unit = {}) {
        this.onLoop = onLoop
        if (clip.id != currentClipId) {
            currentClipId = clip.id
            hasError = false
            hasFirstFrame = false
            isPausedByUser = false
            videoAspectRatio = 0f
            preloader.handOff(clip)
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(clip.videoUrl)
                    .setCustomCacheKey(TrailVideoCache.cacheKey(clip))
                    .build(),
            )
            player.prepare()
        }
        updatePlayWhenReady()
    }

    /** Warms the cache with the start of the clips the viewer is likely to swipe to next. */
    fun preload(clips: List<TrailClip>) {
        preloader.preload(clips)
    }

    /** Pauses or resumes playback. */
    fun togglePause() {
        isPausedByUser = !isPausedByUser
        updatePlayWhenReady()
    }

    /** Turns the sound off or on. */
    fun toggleMute() {
        isMuted = !isMuted
        player.volume = if (isMuted) 0f else 1f
    }

    /** Tries to play the current clip again after an error. */
    fun retry() {
        hasError = false
        player.prepare()
        updatePlayWhenReady()
    }

    /** Pauses while the app is in the background. */
    fun onAppBackgrounded() {
        inBackground = true
        updatePlayWhenReady()
    }

    /** Resumes when the app comes back, unless the user paused. */
    fun onAppForegrounded() {
        inBackground = false
        updatePlayWhenReady()
    }

    /** Shows the player in [view]. */
    fun attach(view: PlayerView) {
        view.player = player
    }

    /** Removes the player from [view], if it's still showing it. */
    fun detach(view: PlayerView) {
        if (view.player === player) view.player = null
    }

    /** Frees the player. The controller can't be used afterwards. */
    fun release() {
        onLoop = null
        player.removeListener(listener)
        player.release()
    }

    /**
     * Start playing once half a second is buffered instead of ExoPlayer's default 2.5 s.
     * Clips are short and mostly come from the disk cache, so a small start buffer is safe.
     */
    private fun fastStartLoadControl() = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            MIN_BUFFER_MS,
            MAX_BUFFER_MS,
            BUFFER_FOR_PLAYBACK_MS,
            BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    private fun updatePlayWhenReady() {
        player.playWhenReady = !isPausedByUser && !inBackground
    }

    private companion object {
        const val MIN_BUFFER_MS = 15_000
        const val MAX_BUFFER_MS = 60_000
        const val BUFFER_FOR_PLAYBACK_MS = 500
        const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 1_500
    }
}
