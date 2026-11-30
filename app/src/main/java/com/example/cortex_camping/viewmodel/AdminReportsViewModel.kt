/*
 * AdminReportsViewModel.kt
 *
 * The admin's queue of reported Trailside clips and comments: review each one, then
 * dismiss the reports or remove what was reported.
 */

package com.example.cortex_camping.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.cortex_camping.model.trailside.ReportStatus
import com.example.cortex_camping.model.trailside.ReportTarget
import com.example.cortex_camping.model.trailside.TrailReport
import com.example.cortex_camping.repository.trailside.FirebaseTrailMediaRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailClipRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailCommentRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailReportRepository
import com.example.cortex_camping.repository.trailside.TrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailCommentRepository
import com.example.cortex_camping.repository.trailside.TrailMediaRepository
import com.example.cortex_camping.repository.trailside.TrailReportRepository
import com.example.cortex_camping.repository.trailside.UploadedMedia

/** Every open report on one clip or comment, grouped so the admin reviews it once. */
data class ReportGroup(val reports: List<TrailReport>) {
    val first: TrailReport get() = reports.first()
    val clipId: String get() = first.clipId
    val commentId: String get() = first.commentId
    val isComment: Boolean get() = first.target == ReportTarget.COMMENT
    val key: String get() = clipId + "|" + commentId
}

class AdminReportsViewModel(
    private val reportRepository: TrailReportRepository,
    private val clipRepository: TrailClipRepository,
    private val commentRepository: TrailCommentRepository,
    private val mediaRepository: TrailMediaRepository,
) : ViewModel() {

    init {
        reportRepository.watch()
    }

    // groups with the most recent report first
    val groups: List<ReportGroup>
        get() = reportRepository.openReports
            .groupBy { it.clipId to it.commentId }
            .values
            .map { ReportGroup(it) }
            .sortedByDescending { group -> group.reports.maxOf { it.createdAt } }

    // the content stays up, and these reports are closed
    fun dismiss(group: ReportGroup, onResult: (String?) -> Unit) =
        reportRepository.resolve(group.clipId, group.commentId, ReportStatus.DISMISSED, onResult)

    // takes down the reported clip or comment, then closes its reports
    fun remove(group: ReportGroup, onResult: (String?) -> Unit) {
        if (group.isComment) {
            commentRepository.delete(group.clipId, group.commentId) { error ->
                if (error != null) onResult(error)
                else reportRepository.resolve(group.clipId, group.commentId, ReportStatus.REMOVED, onResult)
            }
        } else {
            // read the clip first for its video and thumbnail urls: the feed listener may not be
            // running, and it only holds the newest clips
            clipRepository.fetch(group.clipId) { clip ->
                clipRepository.delete(group.clipId) { error ->
                    if (error != null) {
                        onResult(error)
                    } else {
                        clip?.let { mediaRepository.delete(UploadedMedia(it.videoUrl, it.thumbnailUrl)) }
                        reportRepository.resolveClip(group.clipId, ReportStatus.REMOVED, onResult)
                    }
                }
            }
        }
    }

    override fun onCleared() {
        reportRepository.close()
        clipRepository.close()
        commentRepository.close()
        super.onCleared()
    }

    companion object {
        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                AdminReportsViewModel(
                    reportRepository = FirestoreTrailReportRepository(),
                    clipRepository = FirestoreTrailClipRepository(),
                    commentRepository = FirestoreTrailCommentRepository(),
                    mediaRepository = FirebaseTrailMediaRepository(),
                )
            }
        }
    }
}

