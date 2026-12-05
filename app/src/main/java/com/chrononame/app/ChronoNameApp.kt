package com.chrononame.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache

class ChronoNameApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        // Tuned for fast local gallery scrolling on Xiaomi 14 (12GB/16GB RAM) with zero network overhead
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
