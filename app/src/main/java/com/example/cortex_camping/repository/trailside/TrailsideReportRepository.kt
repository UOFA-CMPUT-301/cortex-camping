package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateListOf
import com.example.cortex_camping.model.trailside.ReportStatus
import com.example.cortex_camping.model.trailside.TrailReport
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore

/** Files and resolves reports against Trailside clips and comments. Callbacks get null on success, or an error message. */
interface TrailReportRepository {
    /** Open reports. Only filled in after [watch], which only admins call. */
    val openReports: List<TrailReport>

    /** Files a report. Fails if this person has already reported the same thing. */
    fun submit(report: TrailReport, onResult: (String?) -> Unit)

    /** Starts listening to open reports. */
    fun watch()

    /** Closes every open report on exactly this clip or comment (a blank [commentId] means the clip itself). */
    fun resolve(clipId: String, commentId: String, status: ReportStatus, onResult: (String?) -> Unit)

    /** Closes every open report on a clip and on all of its comments, for when the clip is removed. */
    fun resolveClip(clipId: String, status: ReportStatus, onResult: (String?) -> Unit)

    /** Stops listening. */
    fun close()
}

/** [TrailReportRepository] backed by the "trailReports" Firestore collection. */
class FirestoreTrailReportRepository : TrailReportRepository {
    private val db = Firebase.firestore
    private val reportsRef = db.collection(COLLECTION)
    private val open = mutableStateListOf<TrailReport>()
    private var registration: ListenerRegistration? = null

    override val openReports: List<TrailReport>
        get() = open

    override fun submit(report: TrailReport, onResult: (String?) -> Unit) {
        val document = reportsRef.document(report.id)
        db.runTransaction { transaction ->
            check(!transaction.get(document).exists()) { "You've already reported this." }
            transaction.set(document, TrailReport.toMap(report))
            null
        }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't send your report.") }
    }

    override fun watch() {
        if (registration != null) return
        registration = reportsRef.whereEqualTo("status", ReportStatus.OPEN.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                open.clear()
                snapshot.documents.forEach { document ->
                    document.data?.let { TrailReport.fromMap(it) }?.let { open.add(it) }
                }
            }
    }

    override fun resolve(clipId: String, commentId: String, status: ReportStatus, onResult: (String?) -> Unit) =
        resolveWhere(clipId, status, onResult) { (it.getString("commentId") ?: "") == commentId }

    override fun resolveClip(clipId: String, status: ReportStatus, onResult: (String?) -> Unit) =
        resolveWhere(clipId, status, onResult) { true }

    /** Sets [status] on every open report on [clipId] that [match] accepts. */
    private fun resolveWhere(
        clipId: String,
        status: ReportStatus,
        onResult: (String?) -> Unit,
        match: (DocumentSnapshot) -> Boolean,
    ) {
        if (clipId.isBlank()) return onResult("Couldn't find that clip.")
        reportsRef.whereEqualTo("clipId", clipId).whereEqualTo("status", ReportStatus.OPEN.name).get()
            .addOnSuccessListener { snapshot ->
                val batch = db.batch()
                snapshot.documents.filter(match).forEach { batch.update(it.reference, "status", status.name) }
                batch.commit()
                    .addOnSuccessListener { onResult(null) }
                    .addOnFailureListener { onResult(it.message ?: "Couldn't update the reports.") }
            }
            .addOnFailureListener { onResult(it.message ?: "Couldn't update the reports.") }
    }

    override fun close() {
        registration?.remove()
        registration = null
    }

    companion object {
        /** The Firestore collection reports are stored in. */
        const val COLLECTION = "trailReports"
    }
}
