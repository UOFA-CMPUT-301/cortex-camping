package com.example.cortex_camping.model.trailside

import java.time.LocalDateTime

data class TrailComment(
    val id: String = "",
    val clipId: String = "",
    val authorId: String = "",
    val text: String = "",
    val postedAt: LocalDateTime = LocalDateTime.now(),
) {

    fun isAuthor(userId: String): Boolean = userId.isNotBlank() && authorId == userId
    companion object {
        const val MAX_LENGTH = 500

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
