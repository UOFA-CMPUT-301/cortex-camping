package com.example.cortex_camping.util

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Re-encodes Trailside videos to H.264 at a smaller size and bitrate before upload.
 *
 * @param context any context; only the application context is kept
 * @param targetShortSide the short side of the output, in pixels
 * @param targetBitrate the output's video bitrate, in bits per second
 */
@OptIn(UnstableApi::class)
class VideoCompressor(
    context: Context,
    private val targetShortSide: Int = 720,
    private val targetBitrate: Int = 2_500_000,
) {
    private val appContext = context.applicationContext

    /** True if the video is bigger or a noticeably higher bitrate than the target. */
    fun needsCompression(info: VideoInfo): Boolean =
        info.shortSide > targetShortSide || info.bitrate > targetBitrate * 1.25

    /**
     * Compresses a video into a new temporary file in the cache directory.
     *
     * @param input the video to compress
     * @param onProgress gets the progress, from 0 to 1
     * @return the compressed file; the caller should delete it when done
     * @throws Throwable if the export fails or is cancelled; the output file is deleted
     */
    suspend fun compress(input: Uri, onProgress: (Float) -> Unit = {}): File = withContext(Dispatchers.Main) {
        val output = File.createTempFile("trailside-", ".mp4", appContext.cacheDir)
        val item = EditedMediaItem.Builder(MediaItem.fromUri(input))
            .setEffects(Effects(emptyList(), listOf(Presentation.createForShortSide(targetShortSide))))
            .build()

        val done = CompletableDeferred<Unit>()
        val transformer = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(appContext)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(targetBitrate).build())
                    .setEnableFallback(true)
                    .build()
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    done.completeExceptionally(exportException)
                }
            })
            .build()

        transformer.start(item, output.absolutePath)
        val progressJob = launch {
            val holder = ProgressHolder()
            while (true) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                delay(PROGRESS_POLL_MS)
            }
        }
        try {
            done.await()
            onProgress(1f)
            output
        } catch (e: Throwable) {
            transformer.cancel()
            output.delete()
            throw e
        } finally {
            progressJob.cancel()
        }
    }

    private companion object {
        const val PROGRESS_POLL_MS = 200L
    }
}
