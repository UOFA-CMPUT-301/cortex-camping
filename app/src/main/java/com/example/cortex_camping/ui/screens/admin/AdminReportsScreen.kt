package com.example.cortex_camping.ui.screens.admin

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cortex_camping.ui.components.ActionPair
import com.example.cortex_camping.ui.components.AvatarSlot
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexConfirmDialog
import com.example.cortex_camping.ui.components.ManagementCard
import com.example.cortex_camping.ui.components.SectionTitle
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.viewmodel.AdminReportsViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("MMM d, h:mm a")

/** Formats epoch milliseconds like "Mar 5, 3:45 PM". */
private fun Long.asTime(): String = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).format(timeFormat)

/**
 * The admin's queue of reported Trailside clips and comments. Loads the open reports and
 * handles dismissing them or removing what was reported.
 *
 * @param authorName the name of whoever posted the reported clip or comment
 * @param onViewClip opens Trailside on the reported clip
 * @param onMessage shows a short message, like "Report dismissed"
 */
@Composable
fun AdminReportsRoute(
    authorName: (String) -> String,
    onBack: () -> Unit,
    onViewClip: (clipId: String) -> Unit,
    onMessage: (String) -> Unit,
    vm: AdminReportsViewModel = viewModel(factory = AdminReportsViewModel.factory()),
) {
    var removing by rememberSaveable { mutableStateOf<String?>(null) } // key of the group being removed
    val groups = vm.groups

    AdminScaffold("Manage Reports", onBack) {
        item { SectionTitle("Open reports · ${groups.size}") }
        if (groups.isEmpty()) item {
            Text("No open reports.", color = CortexTheme.colors.textSecondary)
        }
        items(groups, key = { it.key }) { group ->
            val reasons = group.reports.groupingBy { it.reason }.eachCount()
                .entries.joinToString { "${it.key.label} (${it.value})" }
            val note = group.reports.firstOrNull { it.details.isNotBlank() }?.details
            val count = group.reports.size
            ManagementCard(
                title = (if (group.isComment) "Comment" else "Clip") + " by ${authorName(group.first.targetAuthorId)}",
                subtitle = "“${group.first.preview}”",
                meta = "$count report${if (count == 1) "" else "s"} · latest ${group.reports.maxOf { it.createdAt }.asTime()}",
                leading = { modifier -> AvatarSlot(modifier) },
            ) {
                Text(reasons, style = MaterialTheme.typography.bodySmall, color = CortexTheme.colors.textSecondary)
                note?.let {
                    Text("Reporter: $it", style = MaterialTheme.typography.bodySmall, color = CortexTheme.colors.textSecondary)
                }
                CortexButton("View clip", { onViewClip(group.clipId) }, Modifier.fillMaxWidth())
                ActionPair(
                    "Dismiss", { vm.dismiss(group) { error -> onMessage(error ?: "Report dismissed") } },
                    "Remove", { removing = group.key },
                )
            }
        }
    }

    removing?.let { key ->
        val group = groups.firstOrNull { it.key == key }
        if (group == null) { removing = null; return@let }
        CortexConfirmDialog(
            title = if (group.isComment) "Remove comment?" else "Remove clip?",
            text = if (group.isComment) "The comment will be removed for everyone. This cannot be undone."
            else "The clip, its comments and likes will be removed for everyone. This cannot be undone.",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = { removing = null; vm.remove(group) { error -> onMessage(error ?: "Removed") } },
            onDismiss = { removing = null },
        )
    }
}
