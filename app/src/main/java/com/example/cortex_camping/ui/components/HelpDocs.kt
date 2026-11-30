package com.example.cortex_camping.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.ui.theme.CortexPalette
import com.example.cortex_camping.ui.theme.CortexTheme

/** Scrollable popup showing the app help & guidance docs. */
@Composable
fun HelpDocsDialog(
    onDismiss: () -> Unit,
) {
    val colors = CortexTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceDefault,
        title = {
            Text(
                text = "Cortex Camping – Help & Guidance",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Welcome to Cortex Camping! Here is how to make the most of your outdoor adventures:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )

                Text(
                    text = "1. Browsing & Searching",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = "Use the Browse tab to discover campsites. You can filter by guests, location, and dates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Text(
                    text = "2. Trailside",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = "Got some time to spare? Watch camping related content on Trailside!",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Text(
                    text = "3. Managing Reservations",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = "View your upcoming and past reservations in the My Reservations tab. Once you win a lottery offer, pick your dates to confirm your stay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Text(
                    text = "4. Entering Lotteries",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = "Check your My Lotteries tab to see the lotteries you've entered and their statuses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CortexPalette.BrandPrimary)
            }
        },
    )
}