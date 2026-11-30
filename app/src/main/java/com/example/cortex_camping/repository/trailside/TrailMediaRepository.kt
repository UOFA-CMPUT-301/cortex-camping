package com.example.cortex_camping.repository.trailside

import android.net.Uri
import android.util.Log
import com.example.cortex_camping.repository.CampsiteImageRepository
import com.google.firebase.Firebase
import com.google.firebase.storage.StorageReference
import com.google.firebase.storage.storage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Download URLs of an uploaded clip.
 *
 * @property videoUrl the video
 * @property thumbnailUrl the thumbnail, null if there wasn't one or its upload failed
 */
data class UploadedMedia(val videoUrl: String, val thumbnailUrl: String?)

/** Uploads and deletes the video and thumbnail files behind Trailside clips. */
interface TrailMediaRepository {
    /**
     * Uploads a clip's video and thumbnail into a new folder.
     *
     * @param authorId the user posting the clip
     * @param video the local video to upload
     * @param mimeType the video's MIME type
     * @param thumbnailJpeg the thumbnail, or null for none
     * @param onProgress gets the video upload's progress, from 0 to 1
     * @return the download URLs
     * @throws Exception if the video upload fails; the thumbnail is deleted again
     */
    suspend fun upload(
        authorId: String,
        video: Uri,
        mimeType: String,
        thumbnailJpeg: ByteArray?,
        onProgress: (Float) -> Unit = {},
    ): UploadedMedia

    /** Deletes the uploaded files. Failures are only logged. */
    fun delete(media: UploadedMedia)
}

/** [TrailMediaRepository] that stores files in Firebase Storage under `trailside/{authorId}/`. */
class FirebaseTrailMediaRepository : TrailMediaRepository {
    private val storage = Firebase.storage(CampsiteImageRepository.BUCKET).apply {
        maxUploadRetryTimeMillis = RETRY_LIMIT_MS
    }

    override suspend fun upload(
        authorId: String,
        video: Uri,
        mimeType: String,
        thumbnailJpeg: ByteArray?,
        onProgress: (Float) -> Unit,
    ): UploadedMedia = coroutineScope {
        val folder = storage.reference.child("trailside/$authorId/${UUID.randomUUID()}")
        val thumbnail = async { thumbnailJpeg?.let { uploadThumbnail(folder.child("thumbnail.jpg"), it) } }

        val videoRef = folder.child("clip.mp4")
        val task = videoRef.putFile(
            video,
            storageMetadata {
                contentType = mimeType
                cacheControl = "public, max-age=31536000"
            },
        ).addOnProgressListener { snapshot ->
            if (snapshot.totalByteCount > 0) onProgress(snapshot.bytesTransferred.toFloat() / snapshot.totalByteCount)
        }
        try {
            task.await()
        } catch (e: Exception) {
            task.cancel()
            thumbnail.await()?.let { url -> deleteUrl(url) }
            throw e
        }
        UploadedMedia(urlOrCleanUp(videoRef), thumbnail.await())
    }

    override fun delete(media: UploadedMedia) {
        listOfNotNull(media.videoUrl, media.thumbnailUrl).forEach(::deleteUrl)
    }

    /** Uploads a thumbnail and returns its URL, or null if it failed. */
    private suspend fun uploadThumbnail(ref: StorageReference, jpeg: ByteArray): String? = runCatching {
        ref.putBytes(jpeg, storageMetadata { contentType = "image/jpeg" }).await()
        urlOrCleanUp(ref)
    }.onFailure { Log.w(TAG, "Thumbnail upload failed", it) }.getOrNull()

    /** Gets the file's download URL, deleting the file if that fails. */
    private suspend fun urlOrCleanUp(ref: StorageReference): String = try {
        ref.downloadUrl.await().toString()
    } catch (e: Exception) {
        ref.delete()
        throw e
    }

    private fun deleteUrl(url: String) {
        runCatching { storage.getReferenceFromUrl(url).delete() }
            .onFailure { Log.w(TAG, "Couldn't delete $url", it) }
    }

    private companion object {
        const val TAG = "TrailMediaRepository"
        const val RETRY_LIMIT_MS = 60_000L
    }
}
