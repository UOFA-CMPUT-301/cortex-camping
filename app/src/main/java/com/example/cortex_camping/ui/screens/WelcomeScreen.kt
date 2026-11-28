package com.example.cortex_camping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cabin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexButtonStyle
import com.example.cortex_camping.ui.theme.CortexTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import com.example.cortex_camping.R
import coil.compose.AsyncImage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.cortex_camping.ui.components.GuidelinesPolicy

/**
 * Welcome screen presented to non-authenticated users.
 * Shows Log-in if this device already has an account, otherwise Register, never both.
 */
@Composable
fun WelcomeScreen(
    hasAccount: Boolean = false,
    accountDescription: String = "Account found on this device",
    onRegisterClick: () -> Unit = {},
    onLoginClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showGuidelines by remember {mutableStateOf(false)}
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        // 1. Background Image
        AsyncImage(
            model = R.drawable.bg_welcome,
            contentDescription = "Camping Background",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Dark Scrim Overlay (ensures text readability)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
        )

        // 3. Foreground Content (Scaffold with transparent background)
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(modifier = Modifier.height(32.dp))

                // Branding / Hero Section
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cabin,
                            contentDescription = "Cortex Camping Logo",
                            tint = Color.White,
                            modifier = Modifier.size(48.dp),
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = "Welcome to Cortex Camping",
                        style = CortexTheme.emphasized.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Discover campsites, enter lotteries, and manage your outdoor adventures seamlessly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                // Action Button: Register or Log-in
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (hasAccount) {
                        Text(
                            text = accountDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    CortexButton(
                        text = if (hasAccount) "Log-in" else "Register",
                        onClick = if (hasAccount) onLoginClick else onRegisterClick,
                        style = CortexButtonStyle.Filled,
                        modifier = Modifier.fillMaxWidth(),
                    )

                }
            }
        }
        // Top Right Policies Button
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            IconButton(onClick = { showGuidelines = true }) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "App Policies & Guidelines",
                    tint = Color.White
                )
            }
        }

        if (showGuidelines) {
            GuidelinesPolicy(onDismiss = { showGuidelines = false })
        }
    }
}


