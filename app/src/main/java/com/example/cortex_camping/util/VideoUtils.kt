package com.example.cortex_camping.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * What [VideoUtils.inspect] found out about a video.
 *
 * @property durationMs length in milliseconds, 0 if unknown
 * @property sizeBytes file size, 0 if unknown
 * @property mimeType the video's MIME type
 * @property width display width in pixels, with rotation applied
 * @property height display height in pixels, with rotation applied
 * @property thumbnailJpeg the first frame as a JPEG, or null if it couldn't be read
 */
data class VideoInfo(
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val thumbnailJpeg: ByteArray?,
) {
    /** Length in whole seconds. */
    val durationSeconds: Long
        get() = durationMs / 1000

    /** Width / height, 0 if unknown. */
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) width.toFloat() / height else 0f

    /** The shorter of width and height. */
    val shortSide: Int
        get() = minOf(width, height)

    /** Average bitrate in bits per second, 0 if the duration is unknown. */
    val bitrate: Long
        get() = if (durationMs > 0) sizeBytes * 8 * 1000 / durationMs else 0L
}

/** Reads details about videos picked for Trailside. */
object VideoUtils {
    private const val THUMBNAIL_MAX_SIDE = 720
    private const val THUMBNAIL_QUALITY = 80

    /**
     * Reads a video's length, size, type, dimensions and first frame.
     *
     * @param context used to read [uri]
     * @param uri the video
     * @return what was found out
     */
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

    /** The file size of [uri], 0 if unknown. */
    private fun sizeOf(context: Context, uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        } ?: 0L

    /** Scales [frame] down to [THUMBNAIL_MAX_SIDE] and encodes it as a JPEG. */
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
