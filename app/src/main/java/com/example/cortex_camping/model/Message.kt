package com.example.cortex_camping.model

import java.time.LocalDateTime

/**
 * A chat message between a camper and a campsite owner.
 *
 * @property id Firestore document ID
 * @property campsiteId together with [entrantId], identifies the conversation
 * @property entrantId the camper in the conversation
 * @property senderId the message's author
 * @property text the message text
 * @property sentAt local date-time for display, converted from the server timestamp by the
 * repository (or read directly from a legacy local-time string)
 */
data class Message(
    val id: String = "",
    val campsiteId: String = "",
    val entrantId: String = "",
    val senderId: String = "",
    val text: String = "",
    val sentAt: LocalDateTime = LocalDateTime.now()
)
