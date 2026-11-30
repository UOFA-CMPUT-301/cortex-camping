package com.example.cortex_camping.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.repository.trailside.FirebaseTrailMediaRepository
import com.example.cortex_camping.repository.trailside.FirestoreTrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailMediaRepository
import com.example.cortex_camping.util.VideoCompressor
import com.example.cortex_camping.util.VideoInfo
import com.example.cortex_camping.util.VideoUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

sealed interface PostStage {
    data object Idle : PostStage
    data class Compressing(val progress: Float) : PostStage
    data class Uploading(val progress: Float) : PostStage
    data object Saving : PostStage
}

class TrailPostViewModel(
    application: Application,
    private val userId: String,
    private val clipRepository: TrailClipRepository,
    private val mediaRepository: TrailMediaRepository,
    private val compressor: VideoCompressor = VideoCompressor(application),
) : AndroidViewModel(application) {

    var video by mutableStateOf<Uri?>(null)
        private set
    var videoInfo by mutableStateOf<VideoInfo?>(null)
        private set
    var videoError by mutableStateOf<String?>(null)
        private set
    var stage by mutableStateOf<PostStage>(PostStage.Idle)
        private set

    val isPosting: Boolean
        get() = stage != PostStage.Idle

    val canPost: Boolean
        get() = !isPosting && video != null && videoInfo != null && videoError == null

    fun selectVideo(uri: Uri) {
        video = uri
        videoInfo = null
        videoError = null
        viewModelScope.launch {
            try {
                val info = VideoUtils.inspect(getApplication(), uri)
                videoInfo = info
                val sizeToCheck = if (compressor.needsCompression(info)) 0L else info.sizeBytes
                videoError = TrailClip.videoProblem(info.durationMs, sizeToCheck)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                videoError = "That video couldn't be read."
            }
        }
    }

    fun post(caption: String, campsiteId: String?, tagsInput: String, onResult: (String?) -> Unit) {
        val uri = video ?: return onResult("Choose a video first.")
        val info = videoInfo ?: return onResult("Still reading the video.")
        if (isPosting) return
        uploads.launch {
            var compressed: File? = null
            try {
                val upload = prepareUpload(uri, info).also { if (it.file != null) compressed = it.file }
                stage = PostStage.Uploading(0f)
                val media = mediaRepository.upload(userId, upload.uri, upload.mimeType, info.thumbnailJpeg) { progress ->
                    stage = PostStage.Uploading(progress)
                }
                stage = PostStage.Saving
                val clip = TrailClip(
                    authorId = userId,
                    campsiteId = campsiteId.orEmpty(),
                    videoUrl = media.videoUrl,
                    thumbnailUrl = media.thumbnailUrl,
                    caption = caption,
                    tags = TrailClip.parseTags(tagsInput),
                    aspectRatio = info.aspectRatio,
                )
                clipRepository.post(clip) { error ->
                    if (error != null) mediaRepository.delete(media)
                    stage = PostStage.Idle
                    onResult(error)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stage = PostStage.Idle
                onResult(e.message ?: "Couldn't upload the video.")
            } finally {
                compressed?.delete()
            }
        }
    }

    private data class Upload(val uri: Uri, val mimeType: String, val file: File? = null)

    private suspend fun prepareUpload(uri: Uri, info: VideoInfo): Upload {
        if (!compressor.needsCompression(info)) return Upload(uri, info.mimeType)
        stage = PostStage.Compressing(0f)
        val file = try {
            compressor.compress(uri) { progress -> stage = PostStage.Compressing(progress) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Compression failed, uploading the original", e)
            TrailClip.videoProblem(info.durationMs, info.sizeBytes)?.let { throw IllegalStateException(it) }
            return Upload(uri, info.mimeType)
        }
        TrailClip.videoProblem(info.durationMs, file.length())?.let {
            file.delete()
            throw IllegalStateException(it)
        }
        return Upload(Uri.fromFile(file), MP4, file)
    }

    override fun onCleared() {
        clipRepository.close()
        super.onCleared()
    }

    companion object {
        private const val TAG = "TrailPostViewModel"
        private const val MP4 = "video/mp4"
        private val uploads = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        fun factory(userId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                TrailPostViewModel(
                    application = this[APPLICATION_KEY]!!,
                    userId = userId,
                    clipRepository = FirestoreTrailClipRepository(),
                    mediaRepository = FirebaseTrailMediaRepository(),
                )
            }
        }
    }
}
