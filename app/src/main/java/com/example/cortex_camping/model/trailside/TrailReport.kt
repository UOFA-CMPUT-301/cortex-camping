package com.example.cortex_camping.model.trailside

/** What a report is about. */
enum class ReportTarget { CLIP, COMMENT }

/** Where a report stands: waiting for review, dismissed, or the content was removed. */
enum class ReportStatus { OPEN, DISMISSED, REMOVED }

/**
 * Why something was reported.
 *
 * @property label the text shown to the reporter
 */
enum class ReportReason(val label: String) {
    OFFENSIVE("Offensive or hateful"),
    HARASSMENT("Harassment or bullying"),
    GUIDELINES("Breaks the community guidelines"),
    SPAM("Spam or misleading"),
    UNSAFE("Dangerous or illegal activity"),
    OTHER("Something else"),
}

/**
 * A report someone files against a Trailside clip or comment. Each person can only report
 * a given clip or comment once.
 *
 * @property id the document ID, see [idFor]
 * @property reporterId the user who filed it
 * @property target whether it's about a clip or a comment
 * @property clipId the clip reported, or the clip the reported comment is on
 * @property commentId blank when the report is about the clip itself
 * @property targetAuthorId the author of the reported content
 * @property reason why it was reported
 * @property details the reporter's explanation, required when [reason] is [ReportReason.OTHER]
 * @property status where the report stands
 * @property preview the caption or comment text when it was reported, kept as evidence
 * @property createdAt milliseconds since the epoch
 */
data class TrailReport(
    val id: String = "",
    val reporterId: String = "",
    val target: ReportTarget = ReportTarget.CLIP,
    val clipId: String = "",
    val commentId: String = "",
    val targetAuthorId: String = "",
    val preview: String = "",
    val reason: ReportReason = ReportReason.OTHER,
    val details: String = "",
    val status: ReportStatus = ReportStatus.OPEN,
    val createdAt: Long = 0L,
) {
    companion object {
        const val MAX_DETAILS_LENGTH = 300
        const val PREVIEW_LENGTH = 200

        /** The document id: one report per person per clip or comment. */
        fun idFor(reporterId: String, clipId: String, commentId: String = ""): String =
            listOf(reporterId, clipId, commentId).filter { it.isNotBlank() }.joinToString("_")

        /**
         * Checks if this report can be sent.
         *
         * @param reporterId the user filing the report
         * @param targetAuthorId the author of the reported content
         * @param reason the reason picked, null if none
         * @param details the reporter's explanation
         * @return why it can't be sent, or null if it can
         */
        fun problem(reporterId: String, targetAuthorId: String, reason: ReportReason?, details: String): String? {
            if (reporterId == targetAuthorId) return "You can't report your own content."
            if (reason == null) return "Pick a reason."
            if (reason == ReportReason.OTHER && details.isBlank()) return "Tell us what's wrong."
            if (details.trim().length > MAX_DETAILS_LENGTH) return "Details can be up to $MAX_DETAILS_LENGTH characters."
            return null
        }

        /** Converts [report] to a Firestore document. */
        fun toMap(report: TrailReport): Map<String, Any> = mapOf(
            "id" to report.id,
            "reporterId" to report.reporterId,
            "target" to report.target.name,
            "clipId" to report.clipId,
            "commentId" to report.commentId,
            "targetAuthorId" to report.targetAuthorId,
            "preview" to report.preview,
            "reason" to report.reason.name,
            "details" to report.details,
            "status" to report.status.name,
            "createdAt" to report.createdAt,
        )

        /** Reads a report from a Firestore document, or null if it's malformed. */
        fun fromMap(data: Map<String, Any?>): TrailReport? = try {
            TrailReport(
                id = data["id"] as? String ?: "",
                reporterId = data["reporterId"] as? String ?: "",
                target = ReportTarget.valueOf(data["target"] as String),
                clipId = data["clipId"] as? String ?: "",
                commentId = data["commentId"] as? String ?: "",
                targetAuthorId = data["targetAuthorId"] as? String ?: "",
                preview = data["preview"] as? String ?: "",
                reason = ReportReason.valueOf(data["reason"] as String),
                details = data["details"] as? String ?: "",
                status = ReportStatus.valueOf(data["status"] as String),
                createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L,
            )
        } catch (e: Exception) {
            null
        }
    }
}
