package com.example.cortex_camping.ui.screens.trailside

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.ui.components.CortexBackTopBar
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexConfirmDialog
import com.example.cortex_camping.ui.components.countLabel
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.viewmodel.MyClipsViewModel

/**
 * Loads the user's clips, shows the My clips page, and handles editing and deleting.
 * Tapping a clip opens a menu to edit or delete it.
 *
 * @param userId this device's id
 * @param authorName the user's name, shown at the top
 * @param onPost called to open the Post a clip screen
 * @param onBack called when the back arrow is tapped
 * @param onMessage shows a short message, like "Clip deleted"
 */
@Composable
fun MyClipsRoute(
    userId: String,
    authorName: String,
    onPost: () -> Unit,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    vm: MyClipsViewModel = viewModel(factory = MyClipsViewModel.factory(userId)),
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) } // clip whose menu is open
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    MyClipsScreen(
        clips = vm.clips,
        totalLikes = vm.totalLikes,
        authorName = authorName,
        onClipClick = { selected = it.id },
        onPost = onPost,
        onBack = onBack,
    )

    vm.clips.firstOrNull { it.id == selected }?.let { clip ->
        ManageClipDialog(
            onEdit = { editing = clip.id; selected = null },
            onDelete = { deleting = clip.id; selected = null },
            onDismiss = { selected = null },
        )
    }
    vm.clips.firstOrNull { it.id == editing }?.let { clip ->
        EditClipDialog(
            clip = clip,
            onSave = { caption, tags, onDone ->
                vm.editClip(clip, caption, tags) { error ->
                    onMessage(error ?: "Clip updated")
                    onDone(error == null)
                }
            },
            onDismiss = { editing = null },
        )
    }
    vm.clips.firstOrNull { it.id == deleting }?.let { clip ->
        CortexConfirmDialog(
            title = "Delete clip?",
            text = "Your clip and its comments and likes will be removed. This cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                deleting = null
                vm.deleteClip(clip) { error -> onMessage(error ?: "Clip deleted") }
            },
            onDismiss = { deleting = null },
        )
    }
}


/**
 * A grid of the user's clips with their name and totals at the top.
 *
 * @param totalLikes likes across all of the user's clips
 * @param onClipClick called when a clip is tapped
 * @param onPost opens the Post a clip screen
 */
@Composable
fun MyClipsScreen(
    clips: List<TrailClip>,
    totalLikes: Int,
    authorName: String,
    onClipClick: (TrailClip) -> Unit,
    onPost: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = CortexTheme.colors
    Scaffold(
        topBar = { CortexBackTopBar("My clips", onBack) },
        containerColor = colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(authorName, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text(
                    "${countLabel(clips.size, "clip")} · ${countLabel(totalLikes, "like")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }
            if (clips.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("You haven't posted any clips yet.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    CortexButton("Post a clip", onPost)
                }
            } else {
                Text(
                    "Tap a clip to edit or delete it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(clips, key = { it.id }) { clip ->
                        ClipTile(clip, onClick = { onClipClick(clip) })
                    }
                }
            }
        }
    }
}

/** One thumbnail in the grid, with its like count in the corner. */
@Composable
private fun ClipTile(clip: TrailClip, onClick: () -> Unit) {
    Box(Modifier.aspectRatio(9f / 16f).background(Color.Black).clickable(onClick = onClick)) {
        AsyncImage(
            model = clip.thumbnailUrl,
            contentDescription = clip.caption.ifBlank { "Your clip" },
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Row(Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(clip.likeCount.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}