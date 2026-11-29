package com.example.cortex_camping.model.trailside

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.exp
import kotlin.math.ln

interface ClipRecommender {
    fun rank(clips: List<TrailClip>, profile: InterestProfile): List<TrailClip>
}

class InterestRecommender(
    private val weights: Weights = Weights(),
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : ClipRecommender {

    data class Weights(
        val campsite: Double = 3.0,
        val tag: Double = 1.0,
        val popularity: Double = 0.5,
        val freshness: Double = 2.0,
        val freshnessHalfLifeHours: Double = 48.0,
    )

    override fun rank(clips: List<TrailClip>, profile: InterestProfile): List<TrailClip> {
        val seen = profile.seen
        return clips.sortedWith(
            compareBy<TrailClip> { it.id in seen }.thenByDescending { score(it, profile) }
        )
    }

    fun score(clip: TrailClip, profile: InterestProfile): Double =
        weights.campsite * profile.campsiteAffinity(clip.campsiteId) +
            weights.tag * profile.tagAffinity(clip.tags) +
            weights.popularity * popularity(clip) +
            weights.freshness * freshness(clip)

    private fun popularity(clip: TrailClip): Double =
        ln(1.0 + clip.likeCount + 2 * clip.commentCount + 3 * clip.shareCount)

    private fun freshness(clip: TrailClip): Double {
        val hours = Duration.between(clip.postedAt, now()).toMinutes().coerceAtLeast(0) / 60.0
        return exp(-ln(2.0) * hours / weights.freshnessHalfLifeHours)
    }
}
