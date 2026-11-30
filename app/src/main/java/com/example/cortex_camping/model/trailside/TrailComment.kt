package com.example.cortex_camping.model.trailside

import java.time.LocalDateTime

/**
 * A comment on a Trailside clip.
 *
 * @property id Firestore document ID
 * @property clipId the clip it's on
 * @property authorId the user who wrote it
 * @property text the comment text
 * @property postedAt when it was posted
 */
data class TrailComment(
    val id: String = "",
    val clipId: String = "",
    val authorId: String = "",
    val text: String = "",
    val postedAt: LocalDateTime = LocalDateTime.now(),
) {

    /** True if [userId] wrote this comment. */
    fun isAuthor(userId: String): Boolean = userId.isNotBlank() && authorId == userId
    companion object {
        const val MAX_LENGTH = 500

        /** Why [text] can't be posted as a comment, or null if it can. */
        fun problem(text: String): String? {
            val trimmed = text.trim()
            return when {
                trimmed.isEmpty() -> "Write something first."
                trimmed.length > MAX_LENGTH -> "Comments can be up to $MAX_LENGTH characters."
                else -> null
            }
        }
    }
}
