package com.example.cortex_camping.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.example.cortex_camping.model.trailside.TrailClip
import java.io.File

/**
 * On-disk cache shared by Trailside playback and preloading. Media3 allows only one
 * [SimpleCache] per directory, so this holds a single process-wide instance.
 */
@OptIn(UnstableApi::class)
object TrailVideoCache {
    private const val DIRECTORY = "trailside_video_cache"
    private const val MAX_BYTES = 200L * 1024 * 1024

    @Volatile
    private var cache: SimpleCache? = null

    /** The process-wide cache, created on first use. */
    fun get(context: Context): SimpleCache =
        cache ?: synchronized(this) {
            cache ?: context.applicationContext.let { app ->
                SimpleCache(
                    File(app.cacheDir, DIRECTORY),
                    LeastRecentlyUsedCacheEvictor(MAX_BYTES),
                    StandaloneDatabaseProvider(app),
                )
            }.also { cache = it }
        }

    /** Reads from the cache first and writes whatever it fetches from the network back into it. */
    fun dataSourceFactory(context: Context): CacheDataSource.Factory {
        val app = context.applicationContext
        val upstream = DefaultDataSource.Factory(app, DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true))
        return CacheDataSource.Factory()
            .setCache(get(app))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Keyed by clip id so a refreshed download token on the same video still hits the cache. */
    fun cacheKey(clip: TrailClip): String = "trailclip:${clip.id}"
}
