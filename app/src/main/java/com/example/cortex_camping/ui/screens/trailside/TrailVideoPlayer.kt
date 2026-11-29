package com.example.cortex_camping.ui.screens.trailside

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = isCurrent) {
                controller.togglePause()
            },
    ) {
        val videoAspect = controller.videoAspectRatio.takeIf { isCurrent && it > 0f } ?: clip.aspectRatio
        val fill = fillsScreen(videoAspect, maxWidth / maxHeight)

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
        AsyncImage(
            model = clip.thumbnailUrl,
            contentDescription = null,
            contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        if (isCurrent) {
            PlayerSurface(controller, fill, Modifier.fillMaxSize())
            when {
                controller.hasError -> PlaybackError(controller::retry, Modifier.align(Alignment.Center))
                controller.isBuffering && !controller.hasFirstFrame ->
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

@OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(controller: TrailPlaybackController, fill: Boolean, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(false)
                controller.attach(this)
            }
        },
        update = { view ->
            view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
        onRelease = controller::detach,
    )
}

internal fun fillsScreen(videoAspect: Float, screenAspect: Float): Boolean {
    if (videoAspect <= 0f || screenAspect <= 0f) return false
    val ratio = videoAspect / screenAspect
    return ratio in (1f - FILL_TOLERANCE)..(1f + FILL_TOLERANCE)
}

private const val FILL_TOLERANCE = 0.25f
private const val BACKDROP_DIM = 0.45f
private val BACKDROP_BLUR = 32.dp

@Composable
private fun PlaybackError(onRetry: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("This clip couldn't play.", color = Color.White)
        TextButton(onClick = onRetry) { Text("Try again", color = Color.White) }
    }
}
