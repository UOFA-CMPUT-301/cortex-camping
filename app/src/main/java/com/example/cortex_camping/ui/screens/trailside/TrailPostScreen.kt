package com.example.cortex_camping.ui.screens.trailside

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cortex_camping.model.Campsite
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.ui.components.CortexBackTopBar
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexButtonStyle
import com.example.cortex_camping.ui.components.CortexTextField
import com.example.cortex_camping.ui.components.SingleSelectDialog
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.util.VideoInfo
import com.example.cortex_camping.viewmodel.PostStage
import com.example.cortex_camping.viewmodel.TrailPostViewModel

/**
 * Connects the Post a clip screen to [TrailPostViewModel].
 *
 * @param userId the user posting
 * @param campsites the campsites the clip can be tagged with
 * @param onPosted called once the clip is posted
 * @param onMessage shows a short message, like "Clip posted"
 */
@Composable
fun TrailPostRoute(
    userId: String,
    campsites: List<Campsite>,
    onPosted: () -> Unit,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    vm: TrailPostViewModel = viewModel(factory = TrailPostViewModel.factory(userId)),
) {
    TrailPostScreen(
        campsites = campsites,
        hasVideo = vm.video != null,
        videoInfo = vm.videoInfo,
        videoError = vm.videoError,
        stage = vm.stage,
        canPost = vm.canPost,
        onVideoPicked = vm::selectVideo,
        onPost = { caption, campsiteId, tags ->
            vm.post(caption, campsiteId, tags) { error ->
                if (error == null) {
                    onMessage("Clip posted")
                    onPosted()
                } else {
                    onMessage(error)
                }
            }
        },
        onBack = onBack,
    )
}

/**
 * The Post a clip screen: pick a video, write a caption, choose a campsite and tags, and post.
 *
 * @param hasVideo true once a video has been picked
 * @param videoInfo details of the picked video, or null while it's being read
 * @param videoError why the picked video can't be posted, or null
 * @param stage where posting is up to
 * @param canPost enables the post button
 * @param onPost called with the caption, the campsite ID or null, and the tags as typed
 */
@Composable
fun TrailPostScreen(
    campsites: List<Campsite>,
    hasVideo: Boolean,
    videoInfo: VideoInfo?,
    videoError: String?,
    stage: PostStage,
    canPost: Boolean,
    onVideoPicked: (android.net.Uri) -> Unit,
    onPost: (caption: String, campsiteId: String?, tags: String) -> Unit,
    onBack: () -> Unit,
) {
    val isPosting = stage != PostStage.Idle
    var caption by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var campsiteId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingCampsite by rememberSaveable { mutableStateOf(false) }
    val colors = CortexTheme.colors

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(onVideoPicked)
    }
    val launchPicker = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }

    Scaffold(
        topBar = { CortexBackTopBar("Post a clip", onBack) },
        containerColor = colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        Column(
            Modifier
                .padding(inner)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VideoPickerCard(hasVideo, videoInfo, videoError, enabled = !isPosting, onClick = launchPicker)

            CortexTextField(
                value = caption,
                onValueChange = { if (it.length <= TrailClip.MAX_CAPTION_LENGTH) caption = it },
                label = "Caption",
                placeholder = "What's it like out there?",
                singleLine = false,
                imeAction = ImeAction.Default,
            )
            CortexTextField(
                value = tags,
                onValueChange = { tags = it },
                label = "Tags",
                placeholder = "lakeside, sunset, hiking",
                imeAction = ImeAction.Done,
            )
            Box {
                CortexTextField(
                    value = campsites.firstOrNull { it.campsiteId == campsiteId }?.name.orEmpty(),
                    onValueChange = {},
                    label = "Campsite (optional)",
                    placeholder = "Tag the campsite in this clip",
                )
                Box(Modifier.matchParentSize().clickableNoRipple { if (!isPosting) pickingCampsite = true })
            }

            if (isPosting) PostProgress(stage)
            CortexButton(
                text = if (isPosting) "Posting…" else "Post clip",
                onClick = { onPost(caption, campsiteId, tags) },
                modifier = Modifier.fillMaxWidth(),
                enabled = canPost,
            )
        }
    }

    if (pickingCampsite) {
        SingleSelectDialog(
            title = "Campsite",
            message = "Viewers can tap through to this campsite from your clip.",
            options = listOf("" to "No campsite") + campsites.map { it.campsiteId to it.name },
            selected = campsiteId ?: "",
            onConfirm = { campsiteId = it.ifBlank { null }; pickingCampsite = false },
            onDismiss = { pickingCampsite = false },
        )
    }
}

/** A progress bar and label for the current posting [stage]. Shows nothing when idle. */
@Composable
private fun PostProgress(stage: PostStage) {
    val (label, progress) = when (stage) {
        is PostStage.Compressing -> "Optimizing video… ${(stage.progress * 100).toInt()}%" to stage.progress
        is PostStage.Uploading -> "Uploading… ${(stage.progress * 100).toInt()}%" to stage.progress
        PostStage.Saving -> "Finishing up…" to null
        PostStage.Idle -> return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = CortexTheme.colors.textSecondary)
        if (progress == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * The tappable video preview: the picked video's thumbnail, a spinner while it's read, or a prompt
 * to choose one.
 *
 * @param info details of the picked video, or null
 * @param error why the video can't be posted, or null
 */
@Composable
private fun VideoPickerCard(
    hasVideo: Boolean,
    info: VideoInfo?,
    error: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = CortexTheme.colors
    val thumbnail = remember(info) {
        info?.thumbnailJpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .width(180.dp)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceHigh)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            when {
                thumbnail != null -> Image(thumbnail, contentDescription = "Selected video", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                hasVideo && info == null && error == null -> CircularProgressIndicator()
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.VideoLibrary, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(40.dp))
                    Text("Choose a video", color = colors.textSecondary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        when {
            error != null -> Text(error, color = colors.error, style = MaterialTheme.typography.bodySmall)
            info != null -> Text(
                "${info.durationSeconds}s · tap to change",
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            else -> Text(
                "Up to ${TrailClip.MAX_DURATION_SECONDS} seconds",
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (hasVideo) {
            CortexButton("Change video", onClick, style = CortexButtonStyle.OutlinedBrand, enabled = enabled)
        }
    }
}

/** Makes this clickable without the ripple. */
@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit) =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
