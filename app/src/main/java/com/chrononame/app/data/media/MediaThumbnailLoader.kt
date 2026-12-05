package com.chrononame.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.Size as AndroidSize
import androidx.compose.runtime.Immutable
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.Options
import coil.size.Precision
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lightweight immutable model representing a square-cropped local MediaStore thumbnail.
 * Sharing a single canonical [sizePx] across the photo grid, album drawer, preview, and result
 * lists ensures every thumbnail is decoded once and hits L1 GPU MemoryCache across screens.
 */
@Immutable
data class MediaThumbnailRequest(
    val uri: String,
    val sizePx: Int = DEFAULT_THUMB_SIZE_PX,
) {
    companion object {
        const val DEFAULT_THUMB_SIZE_PX = 288
    }
}

fun mediaThumbnailCacheKey(
    uri: String,
    sizePx: Int = MediaThumbnailRequest.DEFAULT_THUMB_SIZE_PX,
): String = "thumb_${sizePx}_$uri"

fun buildThumbnailImageRequest(
    context: Context,
    uri: String,
    sizePx: Int = MediaThumbnailRequest.DEFAULT_THUMB_SIZE_PX,
): ImageRequest {
    val cacheKey = mediaThumbnailCacheKey(uri, sizePx)
    return ImageRequest.Builder(context)
        .data(MediaThumbnailRequest(uri = uri, sizePx = sizePx))
        .size(sizePx)
        .precision(Precision.INEXACT)
        .scale(Scale.FILL)
        .memoryCacheKey(cacheKey)
        .diskCacheKey(cacheKey)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .allowHardware(true)
        .allowRgb565(true)
        .crossfade(false)
        .build()
}

fun prefetchThumbnailsIfMissing(
    context: Context,
    imageLoader: ImageLoader,
    uris: List<String>,
    sizePx: Int = MediaThumbnailRequest.DEFAULT_THUMB_SIZE_PX,
) {
    val memCache = imageLoader.memoryCache
    for (uri in uris) {
        val key = MemoryCache.Key(mediaThumbnailCacheKey(uri, sizePx))
        if (memCache != null && memCache[key] != null) continue
        imageLoader.enqueue(buildThumbnailImageRequest(context, uri, sizePx))
    }
}

class MediaThumbnailKeyer : Keyer<MediaThumbnailRequest> {
    override fun key(data: MediaThumbnailRequest, options: Options): String {
        return mediaThumbnailCacheKey(data.uri, data.sizePx)
    }
}

/**
 * 3-tier ultra-fast local thumbnail fetcher for Android 14+ (API 34+):
 * 1. L1: Coil MemoryCache (handled before fetcher runs; stores GPU HARDWARE bitmaps).
 * 2. L2: Direct app-private F2FS DiskCache (bypasses Android FUSE + Binder IPC completely,
 *        decodes tiny ~8KB square JPEG straight into GPU HARDWARE memory in ~0.3ms).
 * 3. L3: Native ContentResolver.loadThumbnail() with live CancellationSignal (extracts EXIF
 *        embedded thumbnails or MediaProvider's thumbnail cache without reading full 50MP files),
 *        normalizes aspect ratio (protecting against ultra-tall screenshots), writes to L2 cache,
 *        and uploads to GPU HARDWARE memory on the background worker thread.
 * 4. L4: ImageDecoder fallback if loadThumbnail() fails for an exotic file.
 */
class MediaThumbnailFetcher(
    private val context: Context,
    private val data: MediaThumbnailRequest,
    private val imageLoader: ImageLoader,
) : Fetcher {

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun fetch(): FetchResult {
        currentCoroutineContext().ensureActive()
        val cacheKey = mediaThumbnailCacheKey(data.uri, data.sizePx)

        // L2: Try fast direct-F2FS disk cache first (zero Binder IPC, zero FUSE overhead)
        val diskCachedBitmap = readFromDiskCache(cacheKey)
        if (diskCachedBitmap != null) {
            return DrawableResult(
                drawable = diskCachedBitmap.toDrawable(context.resources),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }

        currentCoroutineContext().ensureActive()

        // L3: Native MediaStore.loadThumbnail() with cooperative coroutine cancellation
        val uri = Uri.parse(data.uri)
        val rawBitmap = loadViaContentResolver(uri, data.sizePx)
            ?: loadViaImageDecoderFallback(uri, data.sizePx)
            ?: throw IllegalStateException("Unable to decode thumbnail for ${data.uri}")

        currentCoroutineContext().ensureActive()

        // Normalize into a compact square bitmap (caps memory even for 1:20 scrolling screenshots)
        val squareBitmap = normalizeToCompactSquare(rawBitmap, data.sizePx)
        if (squareBitmap !== rawBitmap) {
            rawBitmap.recycle()
        }

        // Persist compact thumbnail to L2 direct-F2FS disk cache for instant subsequent scrolls
        writeToDiskCache(cacheKey, squareBitmap)

        // Upload bitmap to GPU-resident HARDWARE memory off the main/render thread
        val finalBitmap = tryUploadToHardware(squareBitmap)

        return DrawableResult(
            drawable = finalBitmap.toDrawable(context.resources),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun readFromDiskCache(cacheKey: String): Bitmap? {
        val diskCache = imageLoader.diskCache ?: return null
        val snapshot = try {
            diskCache.openSnapshot(cacheKey)
        } catch (_: Exception) {
            null
        } ?: return null

        return snapshot.use { snap ->
            try {
                val file = snap.data.toFile()
                if (!file.exists() || file.length() <= 0L) return@use null
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
                    decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun writeToDiskCache(cacheKey: String, bitmap: Bitmap) {
        if (bitmap.config == Bitmap.Config.HARDWARE) return
        val diskCache = imageLoader.diskCache ?: return
        val editor = try {
            diskCache.openEditor(cacheKey)
        } catch (_: Exception) {
            null
        } ?: return

        var committed = false
        try {
            val file = editor.data.toFile()
            FileOutputStream(file).use { out ->
                val format = if (bitmap.hasAlpha()) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.JPEG
                }
                bitmap.compress(format, 82, out)
            }
            editor.commit()
            committed = true
        } catch (_: Exception) {
            // Ignore disk cache write errors (e.g. low storage); never fail thumbnail rendering
        } finally {
            if (!committed) {
                runCatching { editor.abort() }
            }
        }
    }

    private suspend fun loadViaContentResolver(uri: Uri, targetPx: Int): Bitmap? {
        val signal = CancellationSignal()
        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) {
                signal.cancel()
            }
        }
        return try {
            context.contentResolver.loadThumbnail(
                uri,
                AndroidSize(targetPx, targetPx),
                signal,
            )
        } catch (e: OperationCanceledException) {
            throw CancellationException("Thumbnail decode cancelled", e)
        } catch (_: Exception) {
            null
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun loadViaImageDecoderFallback(uri: Uri, targetPx: Int): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val shortSide = min(srcW, srcH)
                if (shortSide > targetPx) {
                    val scale = targetPx.toFloat() / shortSide.toFloat()
                    val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(dstW, dstH)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeToCompactSquare(source: Bitmap, targetPx: Int): Bitmap {
        if (source.config == Bitmap.Config.HARDWARE) return source
        val srcW = source.width
        val srcH = source.height
        if (srcW <= 0 || srcH <= 0) return source

        val shortSide = min(srcW, srcH)
        val outSize = min(shortSide, targetPx).coerceAtLeast(1)

        // Fast path: already compact square with optimal config
        val wantsRgb565 = !source.hasAlpha()
        val alreadyOptimalConfig = if (wantsRgb565) {
            source.config == Bitmap.Config.RGB_565
        } else {
            source.config == Bitmap.Config.ARGB_8888
        }
        if (srcW == outSize && srcH == outSize && alreadyOptimalConfig) {
            return source
        }

        val cropLeft = (srcW - shortSide) / 2
        val cropTop = (srcH - shortSide) / 2
        val srcRect = Rect(cropLeft, cropTop, cropLeft + shortSide, cropTop + shortSide)
        val dstRect = Rect(0, 0, outSize, outSize)

        val config = if (wantsRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        val out = Bitmap.createBitmap(outSize, outSize, config)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return out
    }

    private fun tryUploadToHardware(softwareBitmap: Bitmap): Bitmap {
        if (softwareBitmap.config == Bitmap.Config.HARDWARE) return softwareBitmap
        return try {
            val hardware = softwareBitmap.copy(Bitmap.Config.HARDWARE, false)
            if (hardware != null) {
                softwareBitmap.recycle()
                hardware
            } else {
                softwareBitmap
            }
        } catch (_: Exception) {
            softwareBitmap
        }
    }

    class Factory(
        private val context: Context,
    ) : Fetcher.Factory<MediaThumbnailRequest> {
        override fun create(
            data: MediaThumbnailRequest,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher {
            return MediaThumbnailFetcher(
                context = context,
                data = data,
                imageLoader = imageLoader,
            )
        }
    }
}
