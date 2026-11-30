package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateMapOf
import com.example.cortex_camping.model.trailside.TrailComment
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore

/** Loads, posts and deletes comments on Trailside clips. Callbacks get null on success, or an error message. */
interface TrailCommentRepository {
    /** The comments on a clip, oldest first. Empty until [watch] has been called for it. */
    fun comments(clipId: String): List<TrailComment>

    /** Starts listening to a clip's comments. Does nothing if already listening. */
    fun watch(clipId: String)

    /** Stops listening to a clip's comments and forgets them. */
    fun stopWatching(clipId: String)

    /** Posts a comment and adds one to the clip's comment count. */
    fun add(clipId: String, authorId: String, text: String, onResult: (String?) -> Unit = {})

    /** Deletes a comment and takes one off the clip's comment count. */
    fun delete(clipId: String, commentId: String, onResult: (String?) -> Unit = {})

    /** Stops every listener. */
    fun close()
}

/** [TrailCommentRepository] backed by the "trailComments" Firestore collection. */
class FirestoreTrailCommentRepository : TrailCommentRepository {
    private val db = Firebase.firestore
    private val commentsRef = db.collection(COLLECTION)
    private val clipsRef = db.collection(FirestoreTrailClipRepository.COLLECTION)
    private val byClip = mutableStateMapOf<String, List<TrailComment>>()
    private val registrations = mutableMapOf<String, ListenerRegistration>()

    override fun comments(clipId: String): List<TrailComment> = byClip[clipId].orEmpty()

    override fun watch(clipId: String) {
        if (clipId.isBlank() || clipId in registrations) return
        registrations[clipId] = commentsRef.whereEqualTo("clipId", clipId).addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            byClip[clipId] = snapshot.documents.mapNotNull(::toComment).sortedBy { it.postedAt }
        }
    }

    override fun stopWatching(clipId: String) {
        registrations.remove(clipId)?.remove()
        byClip.remove(clipId)
    }

    override fun add(clipId: String, authorId: String, text: String, onResult: (String?) -> Unit) {
        TrailComment.problem(text)?.let { return onResult(it) }
        if (clipId.isBlank() || authorId.isBlank()) return onResult("Couldn't find that clip.")
        val document = commentsRef.document()
        db.batch()
            .set(
                document,
                mapOf(
                    "id" to document.id,
                    "clipId" to clipId,
                    "authorId" to authorId,
                    "text" to text.trim(),
                    "postedAt" to FieldValue.serverTimestamp(),
                )
            )
            .update(clipsRef.document(clipId), "commentCount", FieldValue.increment(1))
            .commit()
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't post the comment.") }
    }

    override fun delete(clipId: String, commentId: String, onResult: (String?) -> Unit) {
        if (clipId.isBlank() || commentId.isBlank()) return onResult("Couldn't find that comment.")
        db.batch()
            .delete(commentsRef.document(commentId))
            .update(clipsRef.document(clipId), "commentCount", FieldValue.increment(-1))
            .commit()
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't delete the comment.") }
    }

    override fun close() {
        registrations.values.forEach(ListenerRegistration::remove)
        registrations.clear()
        byClip.clear()
    }

    private fun toComment(document: DocumentSnapshot): TrailComment? {
        val data = document.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return TrailComment(
            id = document.id,
            clipId = data["clipId"] as? String ?: return null,
            authorId = data["authorId"] as? String ?: "",
            text = data["text"] as? String ?: "",
            postedAt = data["postedAt"].toLocalDateTime() ?: return null,
        )
    }

    companion object {
        /** The Firestore collection comments are stored in. */
        const val COLLECTION = "trailComments"
    }
}
