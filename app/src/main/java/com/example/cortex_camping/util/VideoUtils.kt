package com.example.cortex_camping.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class VideoInfo(
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val thumbnailJpeg: ByteArray?,
) {
    val durationSeconds: Long
        get() = durationMs / 1000

    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 0f

    val shortSide: Int
        get() = minOf(width, height)

    val bitrate: Long
        get() = if (durationMs > 0) sizeBytes * 8 * 1000 / durationMs else 0L
}

object VideoUtils {
    private const val THUMBNAIL_MAX_SIDE = 720
    private const val THUMBNAIL_QUALITY = 80

    suspend fun inspect(context: Context, uri: Uri): VideoInfo = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun number(key: Int) = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
            val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val rawWidth = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val rawHeight = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val sideways = rotation == 90 || rotation == 270
            VideoInfo(
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                sizeBytes = sizeOf(context, uri),
                mimeType = context.contentResolver.getType(uri) ?: "video/mp4",
                width = if (sideways) rawHeight else rawWidth,
                height = if (sideways) rawWidth else rawHeight,
                thumbnailJpeg = retriever.getFrameAtTime(0)?.let(::toJpeg),
            )
        } finally {
            retriever.release()
        }
    }

    private fun sizeOf(context: Context, uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        } ?: 0L

    private fun toJpeg(frame: Bitmap): ByteArray {
        val scale = THUMBNAIL_MAX_SIDE.toFloat() / maxOf(frame.width, frame.height)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true)
        } else {
            frame
        }
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, out)
            out.toByteArray()
        }
    }
}
