package com.example.cortex_camping.model.trailside

import java.time.LocalDateTime

/**
 * Something a user did with a clip.
 *
 * @property weight how strongly it signals interest in the clip's campsite and tags
 */
enum class InteractionType(val weight: Double) {
    VIEW(0.5),
    WATCHED_THROUGH(1.0),
    LIKE(2.0),
    COMMENT(2.5),
    SHARE(3.0),
    CAMPSITE_CLICK(4.0),
}

/**
 * One thing a user did with a clip, used to learn what they're interested in.
 *
 * @property userId the user
 * @property clipId the clip
 * @property campsiteId the clip's campsite, blank if none
 * @property tags the clip's tags
 * @property type what the user did
 * @property at when they did it
 */
data class TrailInteraction(
    val userId: String = "",
    val clipId: String = "",
    val campsiteId: String = "",
    val tags: List<String> = emptyList(),
    val type: InteractionType = InteractionType.VIEW,
    val at: LocalDateTime = LocalDateTime.now(),
) {
    companion object {
        /** Records that [userId] did [type] with [clip]. */
        fun of(userId: String, clip: TrailClip, type: InteractionType) = TrailInteraction(
            userId = userId,
            clipId = clip.id,
            campsiteId = clip.campsiteId,
            tags = clip.tags,
            type = type,
        )
    }
}
