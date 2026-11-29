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

    /** Ranked the same way [com.example.cortex_camping.viewmodel.TrailsideViewModel] orders its feed. */
    fun firstClips(
        clips: List<TrailClip>,
        profile: InterestProfile,
        recommender: ClipRecommender = InterestRecommender(),
        count: Int = CLIPS_AT_LAUNCH,
    ): List<TrailClip> = recommender.rank(clips, profile).take(count)
}
