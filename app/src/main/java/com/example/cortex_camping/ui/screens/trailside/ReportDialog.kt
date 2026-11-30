package com.example.cortex_camping.ui.screens.trailside

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.model.trailside.ReportReason
import com.example.cortex_camping.model.trailside.TrailReport
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexButtonStyle
import com.example.cortex_camping.ui.components.CortexContentDialog
import com.example.cortex_camping.ui.components.CortexTextField
import com.example.cortex_camping.ui.theme.CortexTheme

/**
 * Asks why a Trailside clip or comment is being reported. Closes once the report is sent.
 *
 * @param title the dialog title, e.g. "Report clip"
 * @param onSubmit sends the report with the picked reason and details, then calls onDone(true)
 * if it was sent
 */
@Composable
fun ReportDialog(
    title: String,
    onSubmit: (ReportReason, String, onDone: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val colors = CortexTheme.colors
    CortexContentDialog(
        title = title,
        onDismiss = onDismiss,
        actions = {
            Spacer(Modifier.weight(1f))
            CortexButton("Cancel", onDismiss, style = CortexButtonStyle.Text)
            CortexButton(
                "Report",
                {
                    reason?.let { picked ->
                        sending = true
                        onSubmit(picked, details) { sent ->
                            sending = false
                            if (sent) onDismiss()
                        }
                    }
                },
                style = CortexButtonStyle.TextDanger,
                // reuses the "pick a reason / explain 'other'" rules, with ids that can't match
                enabled = !sending && TrailReport.problem("", "-", reason, details) == null,
            )
        },
    ) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Why are you reporting this?", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            ReportReason.entries.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = reason == option, role = Role.RadioButton, onClick = { reason = option }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = reason == option, onClick = null)
                    Text(option.label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.padding(start = 8.dp))
                }
            }
            CortexTextField(
                value = details,
                onValueChange = { if (it.length <= TrailReport.MAX_DETAILS_LENGTH) details = it },
                label = if (reason == ReportReason.OTHER) "Details" else "Details (optional)",
                singleLine = false,
                imeAction = ImeAction.Default,
            )
        }
    }
}
