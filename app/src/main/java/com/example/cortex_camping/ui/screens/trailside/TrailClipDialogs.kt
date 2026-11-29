/*
 * TrailClipDialogs.kt
 *
 * Dialogs for managing your own clip from the My clips page: the Edit / Delete menu
 * (#123, #124) and the edit caption and tags dialog (#124).
 */

package com.example.cortex_camping.ui.screens.trailside

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexButtonStyle
import com.example.cortex_camping.ui.components.CortexContentDialog
import com.example.cortex_camping.ui.components.CortexTextField
import com.example.cortex_camping.ui.theme.CortexTheme

// Menu for one of the user's clips: edit it or delete it.
@Composable
fun ManageClipDialog(onEdit: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    CortexContentDialog(
        title = "Manage clip",
        onDismiss = onDismiss,
        actions = {
            CortexButton("Delete", onDelete, style = CortexButtonStyle.TextDanger)
            Spacer(Modifier.weight(1f))
            CortexButton("Cancel", onDismiss, style = CortexButtonStyle.Text)
            CortexButton("Edit", onEdit, style = CortexButtonStyle.Text)
        },
    ) {
        Text(
            "Change the caption and tags, or delete this clip.",
            style = MaterialTheme.typography.bodyMedium,
            color = CortexTheme.colors.textSecondary,
        )
    }
}

//Lets the author change their clip's caption and tags.
@Composable
fun EditClipDialog(
    clip: TrailClip,
    onSave: (caption: String, tags: String, onDone: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var caption by rememberSaveable(clip.id) { mutableStateOf(clip.caption) }
    var tags by rememberSaveable(clip.id) { mutableStateOf(clip.tags.joinToString(", ")) }
    var saving by remember { mutableStateOf(false) }
    CortexContentDialog(
        title = "Edit clip",
        onDismiss = onDismiss,
        actions = {
            Spacer(Modifier.weight(1f))
            CortexButton("Cancel", onDismiss, style = CortexButtonStyle.Text)
            CortexButton(
                "Save",
                {
                    saving = true
                    onSave(caption, tags) { saved ->
                        saving = false
                        if (saved) onDismiss()
                    }
                },
                style = CortexButtonStyle.Text,
                enabled = !saving && TrailClip.captionProblem(caption) == null,
            )
        },
    ) {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CortexTextField(
                value = caption,
                onValueChange = { if (it.length <= TrailClip.MAX_CAPTION_LENGTH) caption = it },
                label = "Caption",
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
            Text(
                "Up to ${TrailClip.MAX_TAGS} tags",
                style = MaterialTheme.typography.bodySmall,
                color = CortexTheme.colors.textSecondary,
            )
        }
    }
}