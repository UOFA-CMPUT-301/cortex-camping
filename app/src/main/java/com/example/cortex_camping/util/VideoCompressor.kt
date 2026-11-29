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

@OptIn(UnstableApi::class)
class VideoCompressor(
    context: Context,
    private val targetShortSide: Int = 720,
    private val targetBitrate: Int = 2_500_000,
) {
    private val appContext = context.applicationContext

    fun needsCompression(info: VideoInfo): Boolean =
        info.shortSide > targetShortSide || info.bitrate > targetBitrate * 1.25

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
