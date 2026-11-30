package com.example.cortex_camping.ui.components

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.cortex_camping.ui.theme.CortexTheme

/**
 * A dialog asking the user to confirm an action.
 *
 * @param destructive shows the confirm button in red
 */
@Composable
fun CortexConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CortexTheme.colors.surfaceHigh,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall, color = CortexTheme.colors.textPrimary) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium, color = CortexTheme.colors.textSecondary) },
        dismissButton = { CortexButton(dismissLabel, onDismiss, style = CortexButtonStyle.Text) },
        confirmButton = {
            CortexButton(
                confirmLabel, onConfirm,
                style = if (destructive) CortexButtonStyle.TextDanger else CortexButtonStyle.Text,
            )
        },
    )
}

/**
 * A dialog with scrolling content. When more content is below, a "More below" button fades in
 * that scrolls to the end.
 *
 * @param actions the buttons along the bottom
 * @param footer pinned between the scrolling content and the actions, so it is always on screen
 * @param content the scrolling content
 */
@Composable
fun CortexContentDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CortexTheme.colors
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = true)) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(colors.surfaceHigh)
                .padding(24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
            Box(Modifier.weight(1f, fill = false)) {
                Column(
                    Modifier
                        .verticalScroll(scroll)
                        .padding(top = 4.dp),
                    content = content,
                )
                // fades out the cut-off content and offers a tap to scroll when more is below
                androidx.compose.animation.AnimatedVisibility(
                    visible = scroll.canScrollForward,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.surfaceHigh))),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceBase)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .clickable(onClickLabel = "Scroll down") {
                                    scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                                }
                                .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("More below", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (footer != null) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), content = footer)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = if (footer != null) 12.dp else 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}
