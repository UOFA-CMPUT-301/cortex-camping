package com.example.cortex_camping.playback

import android.content.Context
import com.example.cortex_camping.model.trailside.ClipRecommender
import com.example.cortex_camping.model.trailside.InterestProfile
import com.example.cortex_camping.model.trailside.InterestRecommender
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.repository.trailside.FirestoreTrailClipRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailInteractionRepository

/**
 * Preloads the clips the Trailside feed will open on, as soon as the app starts,
 * so the first clip plays without waiting on the network.
 */
object TrailFeedWarmup {
    /** The first clip plus the next couple the viewer is likely to swipe to. */
    const val CLIPS_AT_LAUNCH = 3

    /**
     * Fetches the feed and the user's interactions once, then preloads the clips the feed will open on.
     *
     * @param context any context
     * @param userId the user, whose interests decide the order of the feed
     */
    fun start(context: Context, userId: String) {
        val app = context.applicationContext
        FirestoreTrailClipRepository.fetchFeedOnce { clips ->
            if (clips.isEmpty()) return@fetchFeedOnce
            FirestoreTrailInteractionRepository.fetchOnce(userId) { interactions ->
                val profile = InterestProfile.from(interactions)
                TrailVideoPreloader.get(app).preload(firstClips(clips, profile))
            }
        }
    }

    /**
     * The clips the feed will open on, ranked the same way
     * [com.example.cortex_camping.viewmodel.TrailsideViewModel] orders its feed.
     *
     * @param clips every clip in the feed
     * @param profile the user's interests
     * @param recommender orders the clips
     * @param count how many clips to return
     */
    fun firstClips(
        clips: List<TrailClip>,
        profile: InterestProfile,
        recommender: ClipRecommender = InterestRecommender(),
        count: Int = CLIPS_AT_LAUNCH,
    ): List<TrailClip> = recommender.rank(clips, profile).take(count)
}
