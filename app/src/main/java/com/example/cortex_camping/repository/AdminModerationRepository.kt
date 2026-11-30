package com.example.cortex_camping.repository

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.cortex_camping.model.ReservationStatus
import com.example.cortex_camping.ui.screens.admin.ManagedUser
import com.google.firebase.Firebase
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore

/**
 * Observes camper and owner profiles and performs Firestore moderation operations.
 *
 * Profile IDs come from document paths. Deletion does not cascade into related records.
 * Page access is handled by the caller; this repository performs no role checks.
 * The owning ViewModel must call [close] to release profile listeners.
 */
class AdminModerationRepository {
    private val db = Firebase.firestore
    private val entrants = mutableStateListOf<ManagedUser>()
    private val owners = mutableStateListOf<ManagedUser>()
    private val userListeners = mutableListOf<ListenerRegistration>()
    private var generation = 0
    private var closed = false

    /** Most recent profile-list loading error, exposed for UI feedback. */
    var error by mutableStateOf<String?>(null)
        private set

    /** Profiles sorted by name; a device with both roles appears as two separate entries. */
    val users: List<ManagedUser>
        get() = (entrants + owners).sortedBy { it.name.lowercase() }

    init {
        startUsers()
    }

    /**
     * Subscribes to both profile collections and maps their documents to display rows.
     * Callbacks from stopped subscriptions are ignored using a generation counter.
     */
    private fun startUsers() {
        val currentGeneration = ++generation
        listOf("entrants" to entrants, "owners" to owners).forEach { (collection, target) ->
            userListeners += db.collection(collection).addSnapshotListener { snapshot, failure ->
                if (closed || currentGeneration != generation) return@addSnapshotListener
                target.clear()
                if (failure != null) {
                    error = "Couldn't load user profiles. Please reopen the app to retry."
                    return@addSnapshotListener
                }
                target.addAll(snapshot?.documents.orEmpty().map { document ->
                    ManagedUser(
                        id = document.id,
                        name = (document.get("name") as? String).orEmpty().ifBlank { "Unnamed user" },
                        email = (document.get("email") as? String).orEmpty(),
                        summary = if (collection == "owners") "Campsite owner" else "Camper",
                        isOwner = collection == "owners"
                    )
                })
            }
        }
    }

    /**
     * Deletes only the profile selected by [user.isOwner] and [user.id].
     * Other profiles, messages, campsites, and authentication accounts are retained.
     *
     * @param onResult Receives null after server acknowledgement, or an error description.
     * Validation failures are reported immediately.
     */
    fun deleteUser(user: ManagedUser, onResult: (String?) -> Unit) =
        deleteDocument(if (user.isOwner) "owners" else "entrants", user.id, onResult)

    /**
     * Deletes the campsite document identified by [id] and cancels its active reservations,
     * keeping [name] on every reservation so campers can still see which campsite it was.
     *
     * @param onResult Receives null after server acknowledgement, or an error description.
     */
    fun deleteCampsite(id: String, name: String, onResult: (String?) -> Unit) {
        if (!validateRecord(id, onResult)) return
        db.collection("reservations").whereEqualTo("campsiteId", id).get()
            .continueWithTask { query ->
                val batch = db.batch()
                query.result.documents.forEach { doc ->
                    val active = ReservationRepository.fromMap(doc.data.orEmpty())?.isActive() == true
                    batch.update(doc.reference, if (active) mapOf("campsiteName" to name, "status" to ReservationStatus.CANCELLED.name) else mapOf("campsiteName" to name))
                }
                batch.delete(db.collection("campsite").document(id))
                batch.commit()
            }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Deletion failed. Please retry.") }
    }

    /** Validates the document ID, deletes the record, and forwards the write result. */
    private fun deleteDocument(collection: String, id: String, onResult: (String?) -> Unit) {
        if (!validateRecord(id, onResult)) return
        val target = db.collection(collection).document(id)
        target.delete().addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Deletion failed. Please retry.") }
    }

    /**
     * Sets the campsite's imageUrl field to null while preserving its other fields.
     *
     * The transaction fails if the campsite is missing or its image differs from
     * [expectedImage], so an image replaced since review is not removed accidentally.
     * Deleting the image file itself is left to the caller.
     *
     * @param id Firestore campsite document ID.
     * @param expectedImage Image value shown when the user confirmed removal.
     * @param onResult Receives null after commit, or a validation/transaction error.
     */
    fun deleteImage(id: String, expectedImage: String?, onResult: (String?) -> Unit) {
        if (!validateRecord(id, onResult)) return
        val target = db.collection("campsite").document(id)
        db.runTransaction { transaction ->
            val campsite = transaction.get(target)
            check(campsite.exists()) { "This campsite no longer exists." }
            check(campsite.get("imageUrl") == expectedImage) {
                "The image changed. Review the new image before deleting it."
            }
            transaction.update(target, "imageUrl", null)
            null
        }.addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Image deletion failed. Please retry.") }
    }

    /**
     * Removes a stay's rating and written review, and takes the rating out of the campsite's
     * average in the same transaction.
     *
     * @param bookingId the reservation holding the review
     * @param expectedRating the rating shown when the admin confirmed removal; the transaction
     * fails if it has changed since
     * @param onResult Receives null after commit, or an error description.
     */
    fun deleteReview(bookingId: String, expectedRating: Int, onResult: (String?) -> Unit) {
        if (!validateRecord(bookingId, onResult)) return
        val target = db.collection("reservations").document(bookingId)
        db.runTransaction { transaction ->
            val reservation = transaction.get(target)
            check(reservation.exists()) { "This reservation no longer exists." }
            val rating = (reservation.get("rating") as? Number)?.toInt() ?: 0
            check(rating != 0 && rating == expectedRating) {
                "The rating changed or was removed. Refresh and check it again."
            }
            val campsiteId = reservation.getString("campsiteId").orEmpty()
            check(campsiteId.isNotBlank() && '/' !in campsiteId) { "Invalid campsite ID." }
            val campsiteRef = db.collection("campsite").document(campsiteId)
            val campsite = transaction.get(campsiteRef)
            if (campsite.exists()) {
                val count = (campsite.get("ratingCount") as? Number)?.toInt() ?: 0
                val average = (campsite.get("rating") as? Number)?.toDouble() ?: 0.0
                val remaining = (count - 1).coerceAtLeast(0)
                val updatedAverage = if (remaining == 0) 0.0
                    else ((average * count - rating) / remaining).coerceIn(0.0, 5.0)
                transaction.update(campsiteRef, mapOf("rating" to updatedAverage, "ratingCount" to remaining))
            }
            transaction.update(target, mapOf("rating" to 0, "review" to ""))
            null
        }.addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Could not remove the rating.") }
    }

    /** Returns false and reports an error if the repository is closed or [id] is invalid. */
    private fun validateRecord(id: String, onResult: (String?) -> Unit): Boolean {
        if (closed) {
            onResult("This screen has closed. Please reopen it and retry.")
            return false
        }
        if (id.isBlank() || '/' in id) {
            onResult("Invalid record ID.")
            return false
        }
        return true
    }

    /** Invalidates queued callbacks, removes profile listeners, and clears cached profiles. */
    private fun stopUsers() {
        generation++
        userListeners.forEach { it.remove() }
        userListeners.clear()
        entrants.clear()
        owners.clear()
    }

    /** Releases profile listeners and prevents further mutations through this instance. */
    fun close() {
        closed = true
        stopUsers()
    }
}
