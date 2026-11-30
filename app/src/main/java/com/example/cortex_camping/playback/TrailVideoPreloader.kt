package com.example.cortex_camping.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import com.example.cortex_camping.model.trailside.TrailClip
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger

/**
 * Writes the opening bytes of upcoming clips into [TrailVideoCache] so they start
 * without waiting on the network. One instance lives for the whole process so the
 * app can start warming the cache before the Trailside tab is ever opened.
 */
@OptIn(UnstableApi::class)
class TrailVideoPreloader private constructor(context: Context) {
    private val dataSourceFactory = TrailVideoCache.dataSourceFactory(context)
    private val threadCount = AtomicInteger()
    private val executor: ExecutorService = Executors.newFixedThreadPool(PARALLEL_DOWNLOADS) { r ->
        Thread(r, "trailside-preload-${threadCount.incrementAndGet()}").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }
    private val tasks = mutableMapOf<String, Task>()

    private class Task(val writer: CacheWriter, val future: Future<*>)

    /**
     * Preloads [clips] in order and cancels any queued or running preload for clips no
     * longer in the list. Bytes already written stay in the cache.
     */
    @Synchronized
    fun preload(clips: List<TrailClip>) {
        val wanted = clips.filter { it.videoUrl.isNotBlank() }.associateBy { it.id }
        tasks.keys.filter { it !in wanted }.forEach { id -> tasks.remove(id)?.cancel() }
        tasks.entries.removeAll { it.value.future.isDone }
        wanted.values.filter { it.id !in tasks }.forEach { clip -> tasks[clip.id] = start(clip) }
    }

    /** The player is taking over [clip]; stop preloading it so both don't download the same bytes. */
    @Synchronized
    fun handOff(clip: TrailClip) {
        tasks.remove(clip.id)?.cancel()
    }

    private fun start(clip: TrailClip): Task {
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(clip.videoUrl))
            .setKey(TrailVideoCache.cacheKey(clip))
            .setLength(PRELOAD_BYTES)
            .build()
        val writer = CacheWriter(dataSourceFactory.createDataSource(), spec, null, null)
        val future = executor.submit {
            try {
                writer.cache()
            } catch (e: IOException) {
                // Cancelled, offline, or the clip is shorter than PRELOAD_BYTES; playback will fetch normally.
                Log.d(TAG, "Preload stopped for ${clip.id}: ${e.message}")
            }
        }
        return Task(writer, future)
    }

    private fun Task.cancel() {
        writer.cancel()
        future.cancel(true)
    }

    companion object {
        private const val TAG = "TrailVideoPreloader"

        /** About 8 seconds of a clip at the 2.5 Mbps that [com.example.cortex_camping.util.VideoCompressor] targets. */
        const val PRELOAD_BYTES = 2_560L * 1024

        /** How many clips after the current one to preload while scrolling the feed. */
        const val CLIPS_AHEAD = 3

        private const val PARALLEL_DOWNLOADS = 2

        @Volatile
        private var instance: TrailVideoPreloader? = null

        /** The process-wide preloader, created on first use. */
        fun get(context: Context): TrailVideoPreloader =
            instance ?: synchronized(this) {
                instance ?: TrailVideoPreloader(context.applicationContext).also { instance = it }
            }

        /**
         * The clips after [currentIndex] to preload.
         *
         * @param clips the feed
         * @param currentIndex the clip being watched, or -1 for none
         * @param ahead how many clips to return
         */
        fun upcoming(clips: List<TrailClip>, currentIndex: Int, ahead: Int = CLIPS_AHEAD): List<TrailClip> {
            if (currentIndex < 0 || ahead <= 0) return emptyList()
            return clips.drop(currentIndex + 1).take(ahead)
        }
    }
}
