package com.example.cortex_camping.ui.screens.trailside

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.playback.TrailPlaybackController
import kotlinx.coroutines.delay

/**
 * Creates a [TrailPlaybackController] tied to this screen. Playback pauses while the app is in
 * the background, and the player is released when the screen leaves.
 */
@Composable
fun rememberTrailPlaybackController(): TrailPlaybackController {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val controller = remember { TrailPlaybackController(context) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controller.onAppBackgrounded()
                Lifecycle.Event.ON_START -> controller.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.release()
        }
    }
    return controller
}

/**
 * One clip in the feed. Shows the clip's thumbnail until the video is ready, and plays it while
 * [active]. Tapping pauses or resumes. Videos that don't roughly match the screen's shape are
 * letterboxed over a blurred copy of the thumbnail.
 *
 * @param controller the shared player
 * @param active true if this clip is the one on screen
 * @param onWatchedThrough called when the clip has been watched to the end
 */
@Composable
fun TrailVideoPlayer(
    clip: TrailClip,
    controller: TrailPlaybackController,
    active: Boolean,
    onWatchedThrough: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCurrent = active && controller.currentClipId == clip.id
    LaunchedEffect(active, clip.id) {
        if (active) controller.play(clip, onWatchedThrough)
    }

    // Keep the thumbnail over the video until the first frame is out and the surface has
    // its final size, so the swap from thumbnail to video is seamless.
    val videoSizeKnown = controller.videoAspectRatio > 0f
    var revealed by remember(clip.id) { mutableStateOf(false) }
    LaunchedEffect(isCurrent, controller.hasFirstFrame, videoSizeKnown) {
        if (isCurrent && controller.hasFirstFrame && videoSizeKnown) {
            repeat(SETTLE_FRAMES) { withFrameNanos { } }
            revealed = true
        } else {
            revealed = false
        }
    }

    // Most clips start from the cache in well under this, so don't flash a spinner for them.
    var spinnerDue by remember(clip.id) { mutableStateOf(false) }
    LaunchedEffect(isCurrent) {
        spinnerDue = false
        if (isCurrent) {
            delay(SPINNER_DELAY_MS)
            spinnerDue = true
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = isCurrent) {
                controller.togglePause()
            },
    ) {
        // The aspect ratio saved with the clip lets the surface start at the right shape, before
        // the player has decoded anything; the real video size takes over if it differs.
        val videoAspect = controller.videoAspectRatio.takeIf { isCurrent && it > 0f } ?: clip.aspectRatio
        val fill = fillsScreen(videoAspect, maxWidth / maxHeight)
        val frame = videoFrameSize(videoAspect, maxWidth.value, maxHeight.value, fill)

        if (!fill) {
            AsyncImage(
                model = clip.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(BACKDROP_BLUR)
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black.copy(alpha = BACKDROP_DIM))
                    },
            )
        }
        if (isCurrent) {
            val surfaceModifier = frame
                ?.let { (w, h) -> Modifier.align(Alignment.Center).requiredSize(Dp(w), Dp(h)) }
                ?: Modifier.fillMaxSize()
            PlayerSurface(controller, surfaceModifier)
        }
        if (!revealed) {
            AsyncImage(
                model = clip.thumbnailUrl,
                contentDescription = null,
                contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (fill) Modifier.background(Color.Black) else Modifier),
            )
        }
        if (isCurrent) {
            when {
                controller.hasError -> PlaybackError(controller::retry, Modifier.align(Alignment.Center))
                !revealed && spinnerDue ->
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
                controller.isPausedByUser -> Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "Paused",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.Center).size(72.dp),
                )
            }
        }
    }
}

/** The view the shared player draws the current video into. */
@OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(controller: TrailPlaybackController, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(false)
                // The composable already sizes this view to the video's shape. Letting PlayerView
                // resize its own surface when the video size arrives is what caused a stretched frame.
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                controller.attach(this)
            }
        },
        onRelease = controller::detach,
    )
}

/**
 * True if the video is close enough to the screen's shape to fill it, cropping the edges,
 * instead of being letterboxed. False if either shape isn't known.
 */
internal fun fillsScreen(videoAspect: Float, screenAspect: Float): Boolean {
    if (videoAspect <= 0f || screenAspect <= 0f) return false
    val ratio = videoAspect / screenAspect
    return ratio in (1f - FILL_TOLERANCE)..(1f + FILL_TOLERANCE)
}

/**
 * The size of the video's frame, in the same units as the box, so it fits inside it (letterboxed)
 * or, when [fill] is true, covers it with the overflow cropped. Null when the shape isn't known.
 */
internal fun videoFrameSize(videoAspect: Float, boxWidth: Float, boxHeight: Float, fill: Boolean): Pair<Float, Float>? {
    if (videoAspect <= 0f || boxWidth <= 0f || boxHeight <= 0f) return null
    val wider = videoAspect > boxWidth / boxHeight
    val matchWidth = if (fill) !wider else wider
    return if (matchWidth) boxWidth to boxWidth / videoAspect else boxHeight * videoAspect to boxHeight
}

private const val FILL_TOLERANCE = 0.25f
private const val SPINNER_DELAY_MS = 400L
private const val SETTLE_FRAMES = 3
private const val BACKDROP_DIM = 0.45f
private val BACKDROP_BLUR = 32.dp

/** Shown when a clip fails to play, with a button to try again. */
@Composable
private fun PlaybackError(onRetry: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("This clip couldn't play.", color = Color.White)
        TextButton(onClick = onRetry) { Text("Try again", color = Color.White) }
    }
}
