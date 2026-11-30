package com.example.cortex_camping.viewmodel

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.cortex_camping.model.trailside.ClipRecommender
import com.example.cortex_camping.model.trailside.InteractionType
import com.example.cortex_camping.model.trailside.InterestProfile
import com.example.cortex_camping.model.trailside.InterestRecommender
import com.example.cortex_camping.model.trailside.ReportReason
import com.example.cortex_camping.model.trailside.ReportStatus
import com.example.cortex_camping.model.trailside.ReportTarget
import com.example.cortex_camping.model.trailside.TrailReport
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.model.trailside.TrailComment
import com.example.cortex_camping.model.trailside.TrailInteraction
import com.example.cortex_camping.model.trailside.TrailShareLink
import com.example.cortex_camping.repository.trailside.FirebaseTrailMediaRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailClipRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailReportRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailCommentRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailInteractionRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailLikeRepository
import com.example.cortex_camping.repository.trailside.TrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailCommentRepository
import com.example.cortex_camping.repository.trailside.TrailInteractionRepository
import com.example.cortex_camping.repository.trailside.TrailLikeRepository
import com.example.cortex_camping.repository.trailside.TrailMediaRepository
import com.example.cortex_camping.repository.trailside.TrailReportRepository
import com.example.cortex_camping.repository.trailside.UploadedMedia
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The Trailside feed: orders clips by the user's interests and handles likes, comments,
 * shares and reports. Records what the user does to improve recommendations.
 *
 * @param userId the user watching
 * @param recommender orders the feed
 * @param reportRepository used for reports; reporting is unavailable if null
 * @param mediaRepository used to delete removed clips' files
 * @param isAdmin true if the user can remove other people's clips
 */
class TrailsideViewModel(
    private val userId: String,
    private val clipRepository: TrailClipRepository,
    private val likeRepository: TrailLikeRepository,
    private val commentRepository: TrailCommentRepository,
    private val interactionRepository: TrailInteractionRepository,
    private val recommender: ClipRecommender = InterestRecommender(),
    private val reportRepository: TrailReportRepository? = null,
    private val mediaRepository: TrailMediaRepository? = null,
    private val isAdmin: Boolean = false,
    ) : ViewModel() {

    private val profile by derivedStateOf { InterestProfile.from(interactionRepository.interactions) }
    private var rankedIds by mutableStateOf(emptyList<String>())
    private var focused by mutableStateOf<TrailClip?>(null)
    private val viewedThisSession = mutableSetOf<String>()
    private val watchedThisSession = mutableSetOf<String>()

    /**
     * The clips to show, in order: the focused clip first if there is one, then the ranked
     * clips, then any clips posted since the feed was last ranked, newest first.
     */
    val feed: List<TrailClip> by derivedStateOf {
        val clips = clipRepository.clips
        val byId = clips.associateBy { it.id }
        val ranked = rankedIds.toSet()
        val ordered = rankedIds.mapNotNull(byId::get) + clips.filter { it.id !in ranked }.sortedByDescending { it.postedAt }
        val top = focused?.let { byId[it.id] ?: it }
        if (top == null) ordered else listOf(top) + ordered.filter { it.id != top.id }
    }

    /** The campsites the user seems most interested in, most interesting first. */
    val recommendedCampsiteIds: List<String> by derivedStateOf { profile.topCampsites(RECOMMENDED_CAMPSITES) }

    init {
        viewModelScope.launch {
            snapshotFlow { clipRepository.clips.isNotEmpty() }.first { it }
            refreshFeed()
        }
    }

    /** Re-ranks the feed using the user's latest interests and clears the focused clip. */
    fun refreshFeed() {
        focused = null
        rankedIds = recommender.rank(clipRepository.clips, profile).map { it.id }
    }

    /**
     * Puts a clip at the top of the feed, e.g. when opened from a share link.
     *
     * @param clipId the clip to show
     * @param onMissing called if the clip doesn't exist
     */
    fun focus(clipId: String, onMissing: () -> Unit = {}) {
        if (clipId.isBlank() || focused?.id == clipId) return
        clipRepository.clips.firstOrNull { it.id == clipId }?.let { focused = it; return }
        clipRepository.fetch(clipId) { clip -> if (clip != null) focused = clip else onMissing() }
    }

    /** True if the user has liked [clip]. */
    fun isLiked(clip: TrailClip): Boolean = clip.id in likeRepository.likedClipIds

    /** The comments on [clip], oldest first. Empty until [openComments] is called. */
    fun comments(clip: TrailClip): List<TrailComment> = commentRepository.comments(clip.id)

    /** Records a view, once per clip per session. */
    fun onClipViewed(clip: TrailClip) {
        if (viewedThisSession.add(clip.id)) record(clip, InteractionType.VIEW)
    }

    /** Records that the clip was watched to the end, once per clip per session. */
    fun onClipWatchedThrough(clip: TrailClip) {
        if (watchedThisSession.add(clip.id)) record(clip, InteractionType.WATCHED_THROUGH)
    }

    /** Records that the user opened the clip's campsite. */
    fun onCampsiteClicked(clip: TrailClip) {
        if (clip.hasCampsite) record(clip, InteractionType.CAMPSITE_CLICK)
    }

    /**
     * Likes or unlikes [clip].
     *
     * @param onResult gets null on success, or an error message
     */
    fun toggleLike(clip: TrailClip, onResult: (String?) -> Unit = {}) {
        val like = !isLiked(clip)
        likeRepository.setLiked(clip.id, like) { error ->
            if (error == null && like) record(clip, InteractionType.LIKE)
            onResult(error)
        }
    }

    /** Starts loading [clip]'s comments. */
    fun openComments(clip: TrailClip) = commentRepository.watch(clip.id)

    /** Stops loading [clip]'s comments. */
    fun closeComments(clip: TrailClip) = commentRepository.stopWatching(clip.id)

    /**
     * Posts a comment on [clip].
     *
     * @param onResult gets null on success, or an error message
     */
    fun postComment(clip: TrailClip, text: String, onResult: (String?) -> Unit = {}) {
        commentRepository.add(clip.id, userId, text) { error ->
            if (error == null) record(clip, InteractionType.COMMENT)
            onResult(error)
        }
    }
    /** True if the user wrote [comment]; only they can delete it. */
    fun canDelete(comment: TrailComment): Boolean = comment.isAuthor(userId)

    /**
     * Deletes one of the user's own comments. For admins, also closes the reports on it.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteComment(clip: TrailClip, comment: TrailComment, onResult: (String?) -> Unit = {}) {
        if (!canDelete(comment)) return onResult("You can only delete your own comments.")
        commentRepository.delete(clip.id, comment.id) { error ->
            if (error == null && isAdmin) reportRepository?.resolve(clip.id, comment.id, ReportStatus.REMOVED) {}
            onResult(error)
        }
    }

    /** True if the user can report [clip]; people can report anything except their own clips and comments. */
    fun canReport(clip: TrailClip): Boolean = !clip.isAuthor(userId)

    /** True if the user can report [comment]. */
    fun canReport(comment: TrailComment): Boolean = !comment.isAuthor(userId)

    /**
     * Reports [clip].
     *
     * @param reason why it's being reported, null if none was picked
     * @param details the user's explanation
     * @param onResult gets null on success, or an error message
     */
    fun reportClip(clip: TrailClip, reason: ReportReason?, details: String, onResult: (String?) -> Unit) {
        val problem = TrailReport.problem(userId, clip.authorId, reason, details)
        if (problem != null || reason == null) return onResult(problem ?: "Pick a reason.")
        submitReport(
            TrailReport(
                id = TrailReport.idFor(userId, clip.id),
                reporterId = userId,
                target = ReportTarget.CLIP,
                clipId = clip.id,
                targetAuthorId = clip.authorId,
                preview = clip.caption.ifBlank { "(no caption)" }.take(TrailReport.PREVIEW_LENGTH),
                reason = reason,
                details = details.trim(),
                createdAt = System.currentTimeMillis(),
            ),
            onResult,
        )
    }

    /**
     * Reports [comment] on [clip].
     *
     * @param reason why it's being reported, null if none was picked
     * @param details the user's explanation
     * @param onResult gets null on success, or an error message
     */
    fun reportComment(clip: TrailClip, comment: TrailComment, reason: ReportReason?, details: String, onResult: (String?) -> Unit) {
        val problem = TrailReport.problem(userId, comment.authorId, reason, details)
        if (problem != null || reason == null) return onResult(problem ?: "Pick a reason.")
        submitReport(
            TrailReport(
                id = TrailReport.idFor(userId, clip.id, comment.id),
                reporterId = userId,
                target = ReportTarget.COMMENT,
                clipId = clip.id,
                commentId = comment.id,
                targetAuthorId = comment.authorId,
                preview = comment.text.take(TrailReport.PREVIEW_LENGTH),
                reason = reason,
                details = details.trim(),
                createdAt = System.currentTimeMillis(),
            ),
            onResult,
        )
    }

    private fun submitReport(report: TrailReport, onResult: (String?) -> Unit) {
        val repository = reportRepository ?: return onResult("Reporting isn't available right now.")
        repository.submit(report, onResult)
    }

    /** True if the user can remove other people's clips (admins only). */
    val canRemoveClips: Boolean
        get() = isAdmin

    /**
     * Admins only: takes down anyone's clip along with its video and its open reports.
     *
     * @param onResult gets null on success, or an error message
     */
    fun removeClip(clip: TrailClip, onResult: (String?) -> Unit = {}) {
        if (!isAdmin) return onResult("Only admins can remove other people's clips.")
        clipRepository.delete(clip.id) { error ->
            if (error == null) {
                mediaRepository?.delete(UploadedMedia(clip.videoUrl, clip.thumbnailUrl))
                reportRepository?.resolveClip(clip.id, ReportStatus.REMOVED) {}
            }
            onResult(error)
        }
    }
    /** Records a share of [clip] and returns its share link. */
    fun share(clip: TrailClip): String {
        clipRepository.recordShare(clip.id)
        record(clip, InteractionType.SHARE)
        return TrailShareLink.forClip(clip)
    }

    private fun record(clip: TrailClip, type: InteractionType) =
        interactionRepository.record(TrailInteraction.of(userId, clip, type))

    override fun onCleared() {
        clipRepository.close()
        likeRepository.close()
        commentRepository.close()
        interactionRepository.close()
        reportRepository?.close()
        super.onCleared()
    }

    companion object {
        private const val RECOMMENDED_CAMPSITES = 10

        /** Creates the view model for [userId] with its Firebase repositories. */
        fun factory(userId: String, isAdmin: Boolean = false): ViewModelProvider.Factory = viewModelFactory {
        initializer {
                TrailsideViewModel(
                    userId = userId,
                    clipRepository = FirestoreTrailClipRepository(),
                    likeRepository = FirestoreTrailLikeRepository(userId),
                    commentRepository = FirestoreTrailCommentRepository(),
                    interactionRepository = FirestoreTrailInteractionRepository(userId),
                    reportRepository = FirestoreTrailReportRepository(),
                    mediaRepository = FirebaseTrailMediaRepository(),
                    isAdmin = isAdmin,
                    )
            }
        }
    }
}
