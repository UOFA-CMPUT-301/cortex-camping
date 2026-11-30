package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateListOf
import com.example.cortex_camping.model.trailside.TrailClip
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore

/** Loads, posts and edits Trailside clips. Callbacks get null on success, or an error message. */
interface TrailClipRepository {
    /** The newest clips, newest first. Starts listening the first time it's read. */
    val clips: List<TrailClip>

    /** Reads a single clip; [onResult] gets null if it doesn't exist or can't be read. */
    fun fetch(clipId: String, onResult: (TrailClip?) -> Unit)

    /** Posts a new clip, after checking it has an author, a video and a short enough caption. */
    fun post(clip: TrailClip, onResult: (String?) -> Unit = {})

    /** Adds one to a clip's share count. */
    fun recordShare(clipId: String)

    /** Deletes a clip, then its comments and likes. */
    fun delete(clipId: String, onResult: (String?) -> Unit = {})

    /** Saves a new caption and tags on a clip. */
    fun update(clipId: String, caption: String, tags: List<String>, onResult: (String?) -> Unit = {})

    /**
     * The clips one person has posted, newest first. Starts listening the first time
     * it's read, the same way [clips] does.
     */
    fun clipsBy(authorId: String): List<TrailClip>

    /** Stops every listener. */
    fun close()
}

/**
 * [TrailClipRepository] backed by the "trailClips" Firestore collection.
 *
 * @param feedSize how many of the newest clips the feed loads
 */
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

    override fun update(clipId: String, caption: String, tags: List<String>, onResult: (String?) -> Unit) {
        val trimmed = caption.trim()
        TrailClip.captionProblem(trimmed)?.let { return onResult(it) }
        if (clipId.isBlank()) return onResult("Couldn't find that clip.")
        clipsRef.document(clipId).update(mapOf("caption" to trimmed, "tags" to tags))
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Couldn't save your changes.") }
    }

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
        /** The Firestore collection clips are stored in. */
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

        /** Reads a clip from a Firestore document, or null if it has no video URL or post time. */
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
