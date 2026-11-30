package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateListOf
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore

/** Tracks which Trailside clips a user has liked. */
interface TrailLikeRepository {
    /** IDs of every clip the user has liked. */
    val likedClipIds: Set<String>

    /**
     * Likes or unlikes a clip and updates its like count. Does nothing if it's already in that state.
     *
     * @param onResult gets null on success, or an error message
     */
    fun setLiked(clipId: String, liked: Boolean, onResult: (String?) -> Unit = {})

    /** Stops listening. */
    fun close()
}

/**
 * [TrailLikeRepository] backed by the "trailLikes" Firestore collection, with one document per
 * clip and user.
 *
 * @param userId the user whose likes are tracked
 */
class FirestoreTrailLikeRepository(private val userId: String) : TrailLikeRepository {
    private val db = Firebase.firestore
    private val likesRef = db.collection(COLLECTION)
    private val clipsRef = db.collection(FirestoreTrailClipRepository.COLLECTION)
    private val _liked = mutableStateListOf<String>()
    private val registration: ListenerRegistration

    override val likedClipIds: Set<String>
        get() = _liked.toSet()

    init {
        registration = likesRef.whereEqualTo("userId", userId).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            _liked.clear()
            _liked += snapshot.documents.mapNotNull { it.getString("clipId") }
        }
    }

    override fun setLiked(clipId: String, liked: Boolean, onResult: (String?) -> Unit) {
        if (clipId.isBlank() || userId.isBlank()) return onResult("Couldn't find that clip.")
        val likeDoc = likesRef.document("${clipId}_$userId")
        val clipDoc = clipsRef.document(clipId)
        db.runTransaction { transaction ->
            val alreadyLiked = transaction.get(likeDoc).exists()
            if (alreadyLiked == liked) return@runTransaction
            if (liked) {
                transaction.set(likeDoc, mapOf("clipId" to clipId, "userId" to userId, "at" to FieldValue.serverTimestamp()))
            } else {
                transaction.delete(likeDoc)
            }
            transaction.update(clipDoc, "likeCount", FieldValue.increment(if (liked) 1 else -1))
        }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't update the like.") }
    }

    override fun close() = registration.remove()

    companion object {
        /** The Firestore collection likes are stored in. */
        const val COLLECTION = "trailLikes"
    }
}
