package com.example.cortex_camping.ui.screens.trailside

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.model.trailside.TrailComment
import com.example.cortex_camping.playback.TrailPlaybackController
import com.example.cortex_camping.playback.TrailVideoPreloader
import com.example.cortex_camping.ui.components.formatRelativeTime
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.viewmodel.TrailsideViewModel
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import com.example.cortex_camping.ui.components.CortexConfirmDialog
data class TrailClipActions(
    val onViewed: (TrailClip) -> Unit,
    val onWatchedThrough: (TrailClip) -> Unit,
    val onLike: (TrailClip) -> Unit,
    val onComments: (TrailClip) -> Unit,
    val onShare: (TrailClip) -> Unit,
    val onCampsite: (TrailClip) -> Unit,
    val canReport: (TrailClip) -> Boolean = { false },
    val onReport: (TrailClip) -> Unit = {},
    val onRemove: ((TrailClip) -> Unit)? = null, // admins only
)

@Composable
fun TrailsideRoute(
    userId: String,
    focusClipId: String?,
    campsiteName: (String) -> String?,
    authorName: (String) -> String,
    isAdmin: Boolean = false,
    onOpenCampsite: (campsiteId: String) -> Unit,
    onPost: () -> Unit,
    onMyClips: () -> Unit = {},
    onMessage: (String) -> Unit,
    vm: TrailsideViewModel = viewModel(
        key = if (isAdmin) "trailside-admin" else "trailside",
        factory = TrailsideViewModel.factory(userId, isAdmin),
    ),
    ) {
    val context = LocalContext.current
    var commentsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var reportingClip by rememberSaveable { mutableStateOf<String?>(null) }
    var reportingComment by rememberSaveable { mutableStateOf<String?>(null) } // set when a comment is being reported
    var removingClip by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(focusClipId) {
        focusClipId?.let { vm.focus(it) { onMessage("That clip isn't available any more.") } }
    }

    TrailsideFeed(
        clips = vm.feed,
        isLiked = vm::isLiked,
        campsiteName = campsiteName,
        authorName = authorName,
        playbackPaused = commentsFor != null,
        onPost = onPost,
        onMyClips = onMyClips,
        onRefresh = vm::refreshFeed,
        actions = TrailClipActions(
            onViewed = vm::onClipViewed,
            onWatchedThrough = vm::onClipWatchedThrough,
            onLike = { clip -> vm.toggleLike(clip) { error -> error?.let(onMessage) } },
            onComments = { commentsFor = it.id },
            onShare = { clip ->
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, vm.share(clip))
                context.startActivity(Intent.createChooser(send, "Share clip"))
            },
            onCampsite = { clip ->
                vm.onCampsiteClicked(clip)
                onOpenCampsite(clip.campsiteId)
            },
            canReport = { vm.canReport(it) },
            onReport = { clip -> reportingClip = clip.id; reportingComment = null },
            onRemove = if (vm.canRemoveClips) { clip -> removingClip = clip.id } else null,
            ),
    )

    vm.feed.firstOrNull { it.id == commentsFor }?.let { clip ->
        DisposableEffect(clip.id) {
            vm.openComments(clip)
            onDispose { vm.closeComments(clip) }
        }
        TrailCommentsSheet(
            comments = vm.comments(clip),
            authorName = authorName,
            onPost = { text, onDone ->
                vm.postComment(clip, text) { error -> error?.let(onMessage); onDone(error == null) }
            },
            canDelete = vm::canDelete,
            canReport = { vm.canReport(it) },
            onReport = { comment -> reportingClip = clip.id; reportingComment = comment.id },
            onDelete = { comment -> vm.deleteComment(clip, comment) { error -> onMessage(error ?: "Comment deleted") } },
            onDismiss = { commentsFor = null },
        )
    }
    val reportClip = vm.feed.firstOrNull { it.id == reportingClip }
    val reportComment = reportingComment?.let { id -> reportClip?.let { c -> vm.comments(c).firstOrNull { it.id == id } } }
    if (reportClip != null && (reportingComment == null || reportComment != null)) {
        ReportDialog(
            title = if (reportComment != null) "Report comment" else "Report clip",
            onSubmit = { reason, details, onDone ->
                val finish = { error: String? -> onMessage(error ?: "Thanks, we'll take a look."); onDone(error == null) }
                if (reportComment != null) vm.reportComment(reportClip, reportComment, reason, details, finish)
                else vm.reportClip(reportClip, reason, details, finish)
            },
            onDismiss = { reportingClip = null; reportingComment = null },
        )
    }
    vm.feed.firstOrNull { it.id == removingClip }?.let { clip ->
        CortexConfirmDialog(
            title = "Remove clip?",
            text = "This clip, its comments and likes will be removed for everyone. This cannot be undone.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = { removingClip = null; vm.removeClip(clip) { error -> onMessage(error ?: "Clip removed") } },
            onDismiss = { removingClip = null },
        )
    }

}

@Composable
fun TrailsideFeed(
    clips: List<TrailClip>,
    isLiked: (TrailClip) -> Boolean,
    campsiteName: (String) -> String?,
    authorName: (String) -> String,
    playbackPaused: Boolean,
    onPost: () -> Unit,
    onMyClips: () -> Unit = {},
    onRefresh: () -> Unit,
    actions: TrailClipActions,
    modifier: Modifier = Modifier,
) {
    val controller = rememberTrailPlaybackController()
    val pager = rememberPagerState { clips.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pager.settledPage, clips.size) {
        clips.getOrNull(pager.settledPage)?.let(actions.onViewed)
    }

    // Start the next clip as soon as the finger lifts and the pager is heading for it,
    // instead of waiting for the settle animation to finish.
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    val playingPage = if (pager.isScrollInProgress && !dragging) pager.targetPage else pager.settledPage

    LaunchedEffect(playingPage, clips) {
        controller.preload(TrailVideoPreloader.upcoming(clips, playingPage))
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (clips.isEmpty()) {
            EmptyFeed(onPost, Modifier.align(Alignment.Center))
        } else {
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { clips[it].id }, beyondViewportPageCount = 1) { page ->
                val clip = clips[page]
                TrailClipPage(
                    clip = clip,
                    active = page == playingPage && !playbackPaused,
                    liked = isLiked(clip),
                    campsiteName = campsiteName(clip.campsiteId),
                    authorName = authorName(clip.authorId),
                    controller = controller,
                    actions = actions,
                )
            }
        }
        FeedTopBar(
            onRefresh = {
                onRefresh()
                scope.launch { pager.scrollToPage(0) }
            },
            onPost = onPost,
            onMyClips = onMyClips,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun FeedTopBar(onRefresh: () -> Unit, onPost: () -> Unit, onMyClips: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Trailside",
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp).weight(1f),
        )
        IconButton(onClick = onRefresh) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh feed", tint = Color.White) }
        IconButton(onClick = onMyClips) { Icon(Icons.Outlined.AccountCircle, contentDescription = "My clips", tint = Color.White) }
        IconButton(onClick = onPost) { Icon(Icons.Outlined.AddCircleOutline, contentDescription = "Post a clip", tint = Color.White) }
    }
}

@Composable
private fun EmptyFeed(onPost: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("No clips yet.", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Be the first to share a campsite.",
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.clickable(onClick = onPost).padding(8.dp),
        )
    }
}

@Composable
private fun TrailClipPage(
    clip: TrailClip,
    active: Boolean,
    liked: Boolean,
    campsiteName: String?,
    authorName: String,
    controller: TrailPlaybackController,
    actions: TrailClipActions,
) {
    Box(Modifier.fillMaxSize()) {
        TrailVideoPlayer(
            clip = clip,
            controller = controller,
            active = active,
            onWatchedThrough = { actions.onWatchedThrough(clip) },
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))),
        )
        ClipDetails(
            clip = clip,
            campsiteName = campsiteName,
            authorName = authorName,
            onCampsite = { actions.onCampsite(clip) },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 88.dp, bottom = 20.dp),
        )
        TrailActionRail(
            clip = clip,
            liked = liked,
            muted = controller.isMuted,
            onToggleMute = controller::toggleMute,
            actions = actions,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 20.dp),
        )
    }
}

@Composable
private fun ClipDetails(
    clip: TrailClip,
    campsiteName: String?,
    authorName: String,
    onCampsite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (clip.hasCampsite && campsiteName != null) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.2f))
                    .clickable(onClick = onCampsite)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Place, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(campsiteName, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(authorName, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (clip.caption.isNotBlank()) {
            Text(clip.caption, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (clip.tags.isNotEmpty()) {
            Text(clip.tags.joinToString(" ") { "#$it" }, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TrailActionRail(
    clip: TrailClip,
    liked: Boolean,
    muted: Boolean,
    onToggleMute: () -> Unit,
    actions: TrailClipActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        RailButton(
            icon = if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            label = if (liked) "Unlike" else "Like",
            count = clip.likeCount,
            tint = if (liked) Color(0xFFFF4D67) else Color.White,
        ) { actions.onLike(clip) }
        RailButton(Icons.Outlined.ChatBubbleOutline, "Comments", clip.commentCount) { actions.onComments(clip) }
        RailButton(Icons.Outlined.Share, "Share", clip.shareCount) { actions.onShare(clip) }
        if (actions.canReport(clip)) RailButton(Icons.Outlined.Flag, "Report", null) { actions.onReport(clip) }
        actions.onRemove?.let { remove -> RailButton(Icons.Outlined.Delete, "Remove clip", null) { remove(clip) } }
        if (clip.hasCampsite) RailButton(Icons.Outlined.Place, "View campsite", null) { actions.onCampsite(clip) }
        RailButton(
            icon = if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
            label = if (muted) "Unmute" else "Mute",
            count = null,
            onClick = onToggleMute,
        )
    }
}

@Composable
private fun RailButton(icon: ImageVector, label: String, count: Int?, tint: Color = Color.White, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(30.dp)) }
        count?.let { Text(compactCount(it), color = Color.White, style = MaterialTheme.typography.labelSmall) }
    }
}

private fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M")
    n >= 1_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K")
    else -> n.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailCommentsSheet(
    comments: List<TrailComment>,
    authorName: (String) -> String,
    onPost: (text: String, onDone: (Boolean) -> Unit) -> Unit,
    canDelete: (TrailComment) -> Boolean = { false },
    canReport: (TrailComment) -> Boolean = { false },
    onReport: (TrailComment) -> Unit = {},
    onDelete: (TrailComment) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<TrailComment?>(null) }
    val colors = CortexTheme.colors

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceBase) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Comments · ${comments.size}", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            if (comments.isEmpty()) {
                Text(
                    "No comments yet. Start the conversation.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(vertical = 8.dp)) {
                    items(comments, key = { it.id }) { comment ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(authorName(comment.authorId), style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text(formatRelativeTime(comment.postedAt), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                Spacer(Modifier.weight(1f))
                                if (canReport(comment)) {
                                    IconButton(onClick = { onReport(comment) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Outlined.Flag, contentDescription = "Report comment", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (canDelete(comment)) {
                                    IconButton(onClick = { pendingDelete = comment }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete comment", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Text(comment.text, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= TrailComment.MAX_LENGTH) draft = it },
                    placeholder = { Text("Add a comment") },
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !posting && TrailComment.problem(draft) == null,
                    onClick = {
                        posting = true
                        onPost(draft) { posted ->
                            posting = false
                            if (posted) draft = ""
                        }
                    },
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Post comment") }
            }
        }
    }
    pendingDelete?.let { comment ->
        CortexConfirmDialog(
            title = "Delete comment?",
            text = "This comment will be removed. This cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { onDelete(comment); pendingDelete = null },
            onDismiss = { pendingDelete = null },
        )
    }
}
