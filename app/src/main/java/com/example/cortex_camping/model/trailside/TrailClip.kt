package com.example.cortex_camping.model.trailside

import java.time.LocalDateTime

/**
 * A short video posted to Trailside.
 *
 * @property id Firestore document ID
 * @property authorId the user who posted it
 * @property campsiteId the campsite it's tagged with, blank if none
 * @property videoUrl download URL of the video
 * @property thumbnailUrl download URL of the thumbnail, if there is one
 * @property caption the author's caption
 * @property tags lowercase tags, at most [MAX_TAGS]
 * @property postedAt when it was posted
 * @property likeCount number of likes
 * @property commentCount number of comments
 * @property shareCount number of shares
 * @property aspectRatio width / height of the video, 0 if unknown
 */
data class TrailClip(
    val id: String = "",
    val authorId: String = "",
    val campsiteId: String = "",
    val videoUrl: String = "",
    val thumbnailUrl: String? = null,
    val caption: String = "",
    val tags: List<String> = emptyList(),
    val postedAt: LocalDateTime = LocalDateTime.now(),
    val likeCount: Int = 0,
    val commentCount: Int = 0,
    val shareCount: Int = 0,
    val aspectRatio: Float = 0f,
) {
    /** True if the clip is tagged with a campsite. */
    val hasCampsite: Boolean
        get() = campsiteId.isNotBlank()
    /** True if [userId] posted this clip; only they can delete it. */
    fun isAuthor(userId: String): Boolean = userId.isNotBlank() && authorId == userId

    companion object {
        const val MAX_CAPTION_LENGTH = 300
        const val MAX_DURATION_SECONDS = 60
        const val MAX_SIZE_BYTES = 100L * 1024 * 1024
        const val MAX_TAGS = 5

        /**
         * Checks if a video can be posted.
         *
         * @param durationMs the video's length in milliseconds
         * @param sizeBytes the video file's size
         * @return why it can't be posted, or null if it can
         */
        fun videoProblem(durationMs: Long, sizeBytes: Long): String? = when {
            durationMs <= 0 -> "That video couldn't be read."
            durationMs > MAX_DURATION_SECONDS * 1000L -> "Clips can be up to $MAX_DURATION_SECONDS seconds long."
            sizeBytes > MAX_SIZE_BYTES -> "Clips can be up to ${MAX_SIZE_BYTES / (1024 * 1024)} MB."
            else -> null
        }

        /** Why [caption] can't be posted, or null if it can. */
        fun captionProblem(caption: String): String? =
            if (caption.trim().length > MAX_CAPTION_LENGTH) "Captions can be up to $MAX_CAPTION_LENGTH characters." else null

        /**
         * Turns what the user typed into tags. Tags can be separated by commas, spaces or `#`.
         *
         * @param input the raw tag text
         * @return up to [MAX_TAGS] distinct lowercase tags
         */
        fun parseTags(input: String): List<String> =
            input.split(',', '#', ' ')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_TAGS)
    }
}
