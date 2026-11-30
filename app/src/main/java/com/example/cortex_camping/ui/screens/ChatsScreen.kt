package com.example.cortex_camping.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.model.Message
import com.example.cortex_camping.ui.components.CortexBackTopBar
import com.example.cortex_camping.ui.components.formatShortDate
import com.example.cortex_camping.ui.components.formatTime
import com.example.cortex_camping.ui.theme.CortexTheme

/**
 * A list of conversations, each showing its latest message.
 *
 * @param chats the latest message of each conversation
 * @param participantName the name of the other person in a conversation
 * @param campsiteName looks up a campsite's name by ID
 * @param onChat opens a conversation
 */
@Composable
fun ChatsScreen(
    chats: List<Message>,
    participantName: (Message) -> String,
    campsiteName: (String) -> String,
    onChat: (Message) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = { CortexBackTopBar("Chats", onBack) },
        containerColor = CortexTheme.colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (chats.isEmpty()) {
                item { Text("No chats yet. Start a conversation from a reservation.") }
            }
            items(chats, key = { it.id }) { message ->
                ListItem(
                    modifier = Modifier.clickable { onChat(message) },
                    headlineContent = { Text(participantName(message)) },
                    overlineContent = { Text(campsiteName(message.campsiteId)) },
                    supportingContent = {
                        Text(message.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        Text("${formatShortDate(message.sentAt.toLocalDate())}\n${formatTime(message.sentAt)}")
                    },
                )
            }
        }
    }
}
