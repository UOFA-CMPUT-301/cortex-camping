package com.example.cortex_camping.model.trailside

import java.time.LocalDateTime

enum class InteractionType(val weight: Double) {
    VIEW(0.5),
    WATCHED_THROUGH(1.0),
    LIKE(2.0),
    COMMENT(2.5),
    SHARE(3.0),
    CAMPSITE_CLICK(4.0),
}

data class TrailInteraction(
    val userId: String = "",
    val clipId: String = "",
    val campsiteId: String = "",
    val tags: List<String> = emptyList(),
    val type: InteractionType = InteractionType.VIEW,
    val at: LocalDateTime = LocalDateTime.now(),
) {
    companion object {
        fun of(userId: String, clip: TrailClip, type: InteractionType) = TrailInteraction(
            userId = userId,
            clipId = clip.id,
            campsiteId = clip.campsiteId,
            tags = clip.tags,
            type = type,
        )
    }
}
