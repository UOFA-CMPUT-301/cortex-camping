package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateListOf
import com.example.cortex_camping.model.trailside.TrailClip
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore

interface TrailClipRepository {
    val clips: List<TrailClip>
    fun fetch(clipId: String, onResult: (TrailClip?) -> Unit)
    fun post(clip: TrailClip, onResult: (String?) -> Unit = {})
    fun recordShare(clipId: String)
    fun delete(clipId: String, onResult: (String?) -> Unit = {})
    fun update(clipId: String, caption: String, tags: List<String>, onResult: (String?) -> Unit = {})
    fun clipsBy(authorId: String): List<TrailClip>
    fun close()
}

class FirestoreTrailClipRepository(private val feedSize: Long = DEFAULT_FEED_SIZE) : TrailClipRepository {
    private val clipsRef = Firebase.firestore.collection(COLLECTION)
    private val _clips = mutableStateListOf<TrailClip>()
    private var registration: ListenerRegistration? = null

    private val _authorClips = mutableStateListOf<TrailClip>()

    private var authorRegistration: ListenerRegistration? = null

    override val clips: List<TrailClip>
        get() {
            if (registration == null) listen()
            return _clips
        }

    private fun listen() {
        registration = clipsRef
            .orderBy("postedAt", Query.Direction.DESCENDING)
            .limit(feedSize)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                _clips.clear()
                _clips += snapshot.documents.mapNotNull(::toClip)
            }
    }

    override fun fetch(clipId: String, onResult: (TrailClip?) -> Unit) {
        if (clipId.isBlank()) return onResult(null)
        clipsRef.document(clipId).get()
            .addOnSuccessListener { onResult(toClip(it)) }
            .addOnFailureListener { onResult(null) }
    }

    override fun post(clip: TrailClip, onResult: (String?) -> Unit) {
        val caption = clip.caption.trim()
        when {
            clip.authorId.isBlank() -> return onResult("Sign in before posting.")
            clip.videoUrl.isBlank() -> return onResult("Add a video first.")
            caption.length > TrailClip.MAX_CAPTION_LENGTH ->
                return onResult("Captions can be up to ${TrailClip.MAX_CAPTION_LENGTH} characters.")
        }
        val document = clipsRef.document()
        document.set(toMap(clip.copy(id = document.id, caption = caption)))
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't post the clip.") }
    }

    override fun recordShare(clipId: String) {
        if (clipId.isBlank()) return
        clipsRef.document(clipId).update("shareCount", FieldValue.increment(1))
    }

    // Deletes a clip, then its comments and likes.
    override fun delete(clipId: String, onResult: (String?) -> Unit) {
        if (clipId.isBlank()) return onResult("Couldn't find that clip.")
        clipsRef.document(clipId).delete()
            .addOnSuccessListener {
                // the clip is gone, so also clear out the comments and likes that pointed at it
                listOf(FirestoreTrailCommentRepository.COLLECTION, FirestoreTrailLikeRepository.COLLECTION).forEach { collection ->
                    Firebase.firestore.collection(collection).whereEqualTo("clipId", clipId).get()
                        .addOnSuccessListener { snapshot -> snapshot.documents.forEach { it.reference.delete() } }
                }
                onResult(null)
            }
            .addOnFailureListener { onResult(it.message ?: "Couldn't delete the clip.") }
    }

    // Saves a new caption and tags on a clip.
    override fun update(clipId: String, caption: String, tags: List<String>, onResult: (String?) -> Unit) {
        val trimmed = caption.trim()
        TrailClip.captionProblem(trimmed)?.let { return onResult(it) }
        if (clipId.isBlank()) return onResult("Couldn't find that clip.")
        clipsRef.document(clipId).update(mapOf("caption" to trimmed, "tags" to tags))
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't save your changes.") }
    }

    /**
     * The clips one person has posted, newest first. Starts listening the first time
     * it's read, the same way [clips] does.
    */
    override fun clipsBy(authorId: String): List<TrailClip> {
        if (authorRegistration == null) {
            authorRegistration = clipsRef.whereEqualTo("authorId", authorId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    _authorClips.clear()
                    _authorClips += snapshot.documents.mapNotNull(::toClip).sortedByDescending { it.postedAt }
                }
        }
        return _authorClips
    }
    override fun close() {
        registration?.remove()
        registration = null
        authorRegistration?.remove()
        authorRegistration = null
    }

    private fun toMap(clip: TrailClip): Map<String, Any?> = mapOf(
        "id" to clip.id,
        "authorId" to clip.authorId,
        "campsiteId" to clip.campsiteId,
        "videoUrl" to clip.videoUrl,
        "thumbnailUrl" to clip.thumbnailUrl,
        "caption" to clip.caption,
        "tags" to clip.tags,
        "postedAt" to FieldValue.serverTimestamp(),
        "likeCount" to 0,
        "commentCount" to 0,
        "shareCount" to 0,
        "aspectRatio" to clip.aspectRatio,
    )

    companion object {
        const val COLLECTION = "trailClips"
        private const val DEFAULT_FEED_SIZE = 200L

        /** A single read of the same clips the feed listens to, without keeping a listener open. */
        fun fetchFeedOnce(feedSize: Long = DEFAULT_FEED_SIZE, onResult: (List<TrailClip>) -> Unit) {
            Firebase.firestore.collection(COLLECTION)
                .orderBy("postedAt", Query.Direction.DESCENDING)
                .limit(feedSize)
                .get()
                .addOnSuccessListener { snapshot -> onResult(snapshot.documents.mapNotNull(::toClip)) }
                .addOnFailureListener { onResult(emptyList()) }
        }

        private fun toClip(document: DocumentSnapshot): TrailClip? {
            val data = document.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            val videoUrl = data["videoUrl"] as? String ?: return null
            return TrailClip(
                id = document.id,
                authorId = data["authorId"] as? String ?: "",
                campsiteId = data["campsiteId"] as? String ?: "",
                videoUrl = videoUrl,
                thumbnailUrl = data["thumbnailUrl"] as? String,
                caption = data["caption"] as? String ?: "",
                tags = data["tags"].toStringList(),
                postedAt = data["postedAt"].toLocalDateTime() ?: return null,
                likeCount = data["likeCount"].toCount(),
                commentCount = data["commentCount"].toCount(),
                shareCount = data["shareCount"].toCount(),
                aspectRatio = (data["aspectRatio"] as? Number)?.toFloat() ?: 0f,
            )
        }
    }
}
