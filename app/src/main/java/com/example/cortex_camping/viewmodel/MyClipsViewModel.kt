package com.example.cortex_camping.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.repository.trailside.FirebaseTrailMediaRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailMediaRepository
import com.example.cortex_camping.repository.trailside.UploadedMedia

/**
 * Holds the clips the user has posted for the My clips page, and lets them edit or delete
 * their own clips.
 *
 * @param userId the user whose clips are shown
 */
class MyClipsViewModel(
    private val userId: String,
    private val clipRepository: TrailClipRepository,
    private val mediaRepository: TrailMediaRepository = FirebaseTrailMediaRepository(),
) : ViewModel() {

    /** The user's clips, newest first. Updates live when one is posted, edited or deleted. */
    val clips: List<TrailClip>
        get() = clipRepository.clipsBy(userId)

    /** Likes across all of the user's clips. */
    val totalLikes: Int
        get() = clips.sumOf { it.likeCount }


    /**
     * Changes the caption and tags on the user's own clip.
     *
     * @param tagsInput the tags as typed, see [TrailClip.parseTags]
     * @param onResult gets null on success, or an error message
     */
    fun editClip(clip: TrailClip, caption: String, tagsInput: String, onResult: (String?) -> Unit = {}) {
        if (!clip.isAuthor(userId)) return onResult("You can only edit your own clips.")
        clipRepository.update(clip.id, caption, TrailClip.parseTags(tagsInput), onResult)
    }

    /**
     * Deletes the user's own clip along with its video and thumbnail.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteClip(clip: TrailClip, onResult: (String?) -> Unit = {}) {
        if (!clip.isAuthor(userId)) return onResult("You can only delete your own clips.")
        clipRepository.delete(clip.id) { error ->
            if (error == null) mediaRepository.delete(UploadedMedia(clip.videoUrl, clip.thumbnailUrl))
            onResult(error)
        }
    }

    override fun onCleared() {
        clipRepository.close()
        super.onCleared()
    }

    companion object {
        /** Creates the view model for [userId] with its Firestore repositories. */
        fun factory(userId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MyClipsViewModel(userId = userId, clipRepository = FirestoreTrailClipRepository())
            }
        }
    }
}