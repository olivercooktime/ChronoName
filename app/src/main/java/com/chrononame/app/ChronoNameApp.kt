package com.chrononame.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.chrononame.app.data.media.MediaThumbnailFetcher
import com.chrononame.app.data.media.MediaThumbnailKeyer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi

class ChronoNameApp : Application(), ImageLoaderFactory {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun newImageLoader(): ImageLoader {
        val fetchDispatcher = Dispatchers.IO.limitedParallelism(6)
        val decodeDispatcher = Dispatchers.IO.limitedParallelism(4)

        return ImageLoader.Builder(this)
            .components {
                add(MediaThumbnailKeyer())
                add(MediaThumbnailFetcher.Factory(applicationContext))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.30)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("thumb_cache"))
                    .maxSizeBytes(100L * 1024L * 1024L)
                    .build()
            }
            .fetcherDispatcher(fetchDispatcher)
            .decoderDispatcher(decodeDispatcher)
            .allowHardware(true)
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
