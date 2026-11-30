package com.example.cortex_camping.model.trailside

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.exp
import kotlin.math.ln

/** Orders Trailside clips for a user's feed. */
interface ClipRecommender {
    /**
     * Orders [clips] for a user.
     *
     * @param clips the clips to order
     * @param profile what the user has shown interest in
     * @return the same clips, best first
     */
    fun rank(clips: List<TrailClip>, profile: InterestProfile): List<TrailClip>
}

/**
 * Ranks clips by how well they match the user's interests, how popular they are and how
 * recently they were posted. Clips the user has already seen go to the back.
 *
 * @param weights how much each signal counts towards the score
 * @param now supplies the current time, used for freshness
 */
class InterestRecommender(
    private val weights: Weights = Weights(),
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : ClipRecommender {

    /**
     * How much each signal counts towards a clip's score.
     *
     * @property campsite weight of the user's affinity for the clip's campsite
     * @property tag weight of the user's affinity for the clip's tags
     * @property popularity weight of likes, comments and shares
     * @property freshness weight of how recently the clip was posted
     * @property freshnessHalfLifeHours hours until a clip's freshness score halves
     */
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

    /**
     * Scores a clip for a user; higher is better.
     *
     * @param clip the clip to score
     * @param profile what the user has shown interest in
     * @return the clip's score
     */
    fun score(clip: TrailClip, profile: InterestProfile): Double =
        weights.campsite * profile.campsiteAffinity(clip.campsiteId) +
            weights.tag * profile.tagAffinity(clip.tags) +
            weights.popularity * popularity(clip) +
            weights.freshness * freshness(clip)

    /** Log-scaled engagement, with comments and shares counting more than likes. */
    private fun popularity(clip: TrailClip): Double =
        ln(1.0 + clip.likeCount + 2 * clip.commentCount + 3 * clip.shareCount)

    /** 1.0 for a clip posted just now, halving every [Weights.freshnessHalfLifeHours]. */
    private fun freshness(clip: TrailClip): Double {
        val hours = Duration.between(clip.postedAt, now()).toMinutes().coerceAtLeast(0) / 60.0
        return exp(-ln(2.0) * hours / weights.freshnessHalfLifeHours)
    }
}
