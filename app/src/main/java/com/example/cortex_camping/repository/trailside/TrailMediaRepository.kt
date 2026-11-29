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

data class UploadedMedia(val videoUrl: String, val thumbnailUrl: String?)

interface TrailMediaRepository {
    suspend fun upload(
        authorId: String,
        video: Uri,
        mimeType: String,
        thumbnailJpeg: ByteArray?,
        onProgress: (Float) -> Unit = {},
    ): UploadedMedia

    fun delete(media: UploadedMedia)
}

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

    private suspend fun uploadThumbnail(ref: StorageReference, jpeg: ByteArray): String? = runCatching {
        ref.putBytes(jpeg, storageMetadata { contentType = "image/jpeg" }).await()
        urlOrCleanUp(ref)
    }.onFailure { Log.w(TAG, "Thumbnail upload failed", it) }.getOrNull()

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
