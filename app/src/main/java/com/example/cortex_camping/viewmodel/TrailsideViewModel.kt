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

    val feed: List<TrailClip> by derivedStateOf {
        val clips = clipRepository.clips
        val byId = clips.associateBy { it.id }
        val ranked = rankedIds.toSet()
        val ordered = rankedIds.mapNotNull(byId::get) + clips.filter { it.id !in ranked }.sortedByDescending { it.postedAt }
        val top = focused?.let { byId[it.id] ?: it }
        if (top == null) ordered else listOf(top) + ordered.filter { it.id != top.id }
    }

    val recommendedCampsiteIds: List<String> by derivedStateOf { profile.topCampsites(RECOMMENDED_CAMPSITES) }

    init {
        viewModelScope.launch {
            snapshotFlow { clipRepository.clips.isNotEmpty() }.first { it }
            refreshFeed()
        }
    }

    fun refreshFeed() {
        focused = null
        rankedIds = recommender.rank(clipRepository.clips, profile).map { it.id }
    }

    fun focus(clipId: String, onMissing: () -> Unit = {}) {
        if (clipId.isBlank() || focused?.id == clipId) return
        clipRepository.clips.firstOrNull { it.id == clipId }?.let { focused = it; return }
        clipRepository.fetch(clipId) { clip -> if (clip != null) focused = clip else onMissing() }
    }

    fun isLiked(clip: TrailClip): Boolean = clip.id in likeRepository.likedClipIds

    fun comments(clip: TrailClip): List<TrailComment> = commentRepository.comments(clip.id)

    fun onClipViewed(clip: TrailClip) {
        if (viewedThisSession.add(clip.id)) record(clip, InteractionType.VIEW)
    }

    fun onClipWatchedThrough(clip: TrailClip) {
        if (watchedThisSession.add(clip.id)) record(clip, InteractionType.WATCHED_THROUGH)
    }

    fun onCampsiteClicked(clip: TrailClip) {
        if (clip.hasCampsite) record(clip, InteractionType.CAMPSITE_CLICK)
    }

    fun toggleLike(clip: TrailClip, onResult: (String?) -> Unit = {}) {
        val like = !isLiked(clip)
        likeRepository.setLiked(clip.id, like) { error ->
            if (error == null && like) record(clip, InteractionType.LIKE)
            onResult(error)
        }
    }

    fun openComments(clip: TrailClip) = commentRepository.watch(clip.id)

    fun closeComments(clip: TrailClip) = commentRepository.stopWatching(clip.id)

    fun postComment(clip: TrailClip, text: String, onResult: (String?) -> Unit = {}) {
        commentRepository.add(clip.id, userId, text) { error ->
            if (error == null) record(clip, InteractionType.COMMENT)
            onResult(error)
        }
    }
    fun canDelete(comment: TrailComment): Boolean = comment.isAuthor(userId)

    fun deleteComment(clip: TrailClip, comment: TrailComment, onResult: (String?) -> Unit = {}) {
        if (!canDelete(comment)) return onResult("You can only delete your own comments.")
        commentRepository.delete(clip.id, comment.id) { error ->
            if (error == null && isAdmin) reportRepository?.resolve(clip.id, comment.id, ReportStatus.REMOVED) {}
            onResult(error)
        }
    }

    // people can report anything except their own clips and comments
    fun canReport(clip: TrailClip): Boolean = !clip.isAuthor(userId)

    fun canReport(comment: TrailComment): Boolean = !comment.isAuthor(userId)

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

    // admins only: takes down anyone's clip along with its video and its open reports
    val canRemoveClips: Boolean
        get() = isAdmin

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
