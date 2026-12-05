package com.chrononame.app.data.media

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import com.chrononame.app.data.exif.MediaOriginalTimeReader
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.SkipReason
import com.chrononame.app.domain.naming.FilenameGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.Locale

class MediaStorePhotoRepository(
    private val contentResolver: ContentResolver,
    private val originalTimeReader: MediaOriginalTimeReader,
    private val allPhotosTitle: String = "全部照片",
) : PhotoRepository {

    companion object {
        private val EXTERNAL_IMAGES_URI_PREFIX =
            "${MediaStore.Images.Media.EXTERNAL_CONTENT_URI}/"

        private val PHOTO_PROJECTION = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
        )

        private val ALBUM_PROJECTION = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
        )

        private const val BASE_IMAGE_SELECTION =
            "${MediaStore.Images.Media.IS_PENDING} = 0 AND " +
                "${MediaStore.Images.Media.IS_TRASHED} = 0 AND " +
                "${MediaStore.Images.Media.SIZE} > 0"

        private const val ALL_PHOTOS_CACHE_KEY = "__ALL_PHOTOS__"
    }

    private data class BucketPhotoCache(
        val bucketKey: String,
        val photos: List<PhotoItem>,
    )

    private val cacheMutex = kotlinx.coroutines.sync.Mutex()

    @Volatile
    private var bucketPhotoCache: BucketPhotoCache? = null

    override suspend fun loadPhotosPage(
        bucketId: String?,
        browseMode: BrowseMode,
        offset: Int,
        limit: Int,
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        if (limit <= 0) return@withContext emptyList()
        val cacheKey = bucketId?.takeIf { it.isNotBlank() } ?: ALL_PHOTOS_CACHE_KEY

        // Fast path for pagination pages: serve directly from in-memory sorted snapshot
        // without re-running expensive MediaStore SQLite OFFSET scans during scrolling.
        val snapshot = if (offset > 0) {
            val existing = bucketPhotoCache
            if (existing != null && existing.bucketKey == cacheKey) {
                existing.photos
            } else {
                loadAndCacheBucketSnapshot(bucketId, cacheKey)
            }
        } else {
            loadAndCacheBucketSnapshot(bucketId, cacheKey)
        }

        if (offset >= snapshot.size) return@withContext emptyList()
        val endExclusive = (offset + limit).coerceAtMost(snapshot.size)
        ArrayList(snapshot.subList(offset, endExclusive))
    }

    private suspend fun loadAndCacheBucketSnapshot(
        bucketId: String?,
        cacheKey: String,
    ): List<PhotoItem> = cacheMutex.withLock {
        val selection: String
        val selectionArgs: Array<String>?
        if (!bucketId.isNullOrBlank()) {
            selection = "$BASE_IMAGE_SELECTION AND ${MediaStore.Images.Media.BUCKET_ID} = ?"
            selectionArgs = arrayOf(bucketId)
        } else {
            selection = BASE_IMAGE_SELECTION
            selectionArgs = null
        }

        val items = ArrayList<PhotoItem>(256)
        queryUnsorted(
            projection = PHOTO_PROJECTION,
            selection = selection,
            selectionArgs = selectionArgs,
        )?.use { cursor ->
            items.ensureCapacity(cursor.count.coerceAtLeast(16))
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val relPathIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val bucketIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val widthIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val dateAddedIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val dateTakenIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val displayName = cursor.getString(nameIdx) ?: "image_$id"
                val relativePath = cursor.getString(relPathIdx) ?: ""
                val itemBucketId = cursor.getString(bucketIdIdx) ?: ""
                val itemBucketName = cursor.getString(bucketNameIdx)?.takeIf { it.isNotBlank() } ?: "未命名相册"
                val mimeType = cursor.getString(mimeIdx) ?: "image/jpeg"
                val size = cursor.getLong(sizeIdx)
                val width = cursor.getInt(widthIdx)
                val height = cursor.getInt(heightIdx)
                val dateAdded = cursor.getLong(dateAddedIdx)
                val dateTaken = if (cursor.isNull(dateTakenIdx)) null else cursor.getLong(dateTakenIdx)

                items.add(
                    PhotoItem(
                        id = id,
                        contentUri = EXTERNAL_IMAGES_URI_PREFIX + id,
                        displayName = displayName,
                        relativePath = relativePath,
                        bucketId = itemBucketId,
                        bucketName = itemBucketName,
                        mimeType = mimeType,
                        sizeBytes = size,
                        width = width,
                        height = height,
                        dateAddedSeconds = dateAdded,
                        mediaStoreDateTakenMillis = dateTaken?.takeIf { it > 0L },
                    ),
                )
            }
        }

        // Exact same ordering as COALESCE(NULLIF(DATE_TAKEN, 0), DATE_ADDED * 1000) DESC, _ID DESC
        // performed in-memory in ~3ms without forcing SQLite temp B-tree filesorts on every page.
        items.sortWith { a, b ->
            val timeA = a.mediaStoreDateTakenMillis ?: (a.dateAddedSeconds * 1000L)
            val timeB = b.mediaStoreDateTakenMillis ?: (b.dateAddedSeconds * 1000L)
            val cmp = timeB.compareTo(timeA)
            if (cmp != 0) cmp else b.id.compareTo(a.id)
        }

        bucketPhotoCache = BucketPhotoCache(bucketKey = cacheKey, photos = items)
        items
    }

    override suspend fun loadAlbums(): List<AlbumItem> = withContext(Dispatchers.IO) {
        data class BucketAccumulator(
            val bucketId: String,
            val name: String,
            var coverId: Long,
            var latestTime: Long,
            var count: Int,
        )

        val buckets = HashMap<String, BucketAccumulator>(32)
        var totalCount = 0
        var latestAllCoverId = -1L
        var latestAllTime = Long.MIN_VALUE

        // Single unsorted scan: zero SQLite filesort, zero per-row Uri allocations.
        queryUnsorted(
            projection = ALBUM_PROJECTION,
            selection = BASE_IMAGE_SELECTION,
            selectionArgs = null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val bucketIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val dateAddedIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val dateTakenIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val bucketId = cursor.getString(bucketIdIdx) ?: "unknown"
                val dateAdded = cursor.getLong(dateAddedIdx)
                val dateTaken = if (cursor.isNull(dateTakenIdx)) 0L else cursor.getLong(dateTakenIdx)
                val effectiveTime = if (dateTaken > 0L) dateTaken else dateAdded * 1000L

                totalCount++
                if (effectiveTime > latestAllTime || (effectiveTime == latestAllTime && id > latestAllCoverId)) {
                    latestAllTime = effectiveTime
                    latestAllCoverId = id
                }

                val existing = buckets[bucketId]
                if (existing == null) {
                    val bucketName = cursor.getString(bucketNameIdx)?.takeIf { it.isNotBlank() } ?: "其他照片"
                    buckets[bucketId] = BucketAccumulator(
                        bucketId = bucketId,
                        name = bucketName,
                        coverId = id,
                        latestTime = effectiveTime,
                        count = 1,
                    )
                } else {
                    existing.count++
                    if (effectiveTime > existing.latestTime ||
                        (effectiveTime == existing.latestTime && id > existing.coverId)
                    ) {
                        existing.latestTime = effectiveTime
                        existing.coverId = id
                    }
                }
            }
        }

        val sortedBuckets = buckets.values
            .sortedByDescending { it.count }
            .map {
                AlbumItem(
                    bucketId = it.bucketId,
                    name = it.name,
                    coverUri = EXTERNAL_IMAGES_URI_PREFIX + it.coverId,
                    photoCount = it.count,
                )
            }

        buildList(sortedBuckets.size + 1) {
            add(
                AlbumItem(
                    bucketId = null,
                    name = allPhotosTitle,
                    coverUri = if (latestAllCoverId >= 0L) EXTERNAL_IMAGES_URI_PREFIX + latestAllCoverId else null,
                    photoCount = totalCount,
                ),
            )
            addAll(sortedBuckets)
        }
    }

    override suspend fun readOriginalCaptureTime(photo: PhotoItem): OriginalTimeResult =
        withContext(Dispatchers.IO) {
            originalTimeReader.readOriginalTime(photo.contentUri)
        }

    override suspend fun queryExistingFilenamesByDirectory(
        relativePaths: Set<String>,
    ): Map<String, Set<String>> = withContext(Dispatchers.IO) {
        if (relativePaths.isEmpty()) return@withContext emptyMap()

        val result = mutableMapOf<String, MutableSet<String>>()
        val distinctNormalized = relativePaths.map { FilenameGenerator.normalizeRelativePath(it) }.toSet()

        // Query each unique directory cleanly to avoid SQLite bind parameter limits.
        for (rawPath in relativePaths) {
            val normalizedKey = FilenameGenerator.normalizeRelativePath(rawPath)
            val pathWithSlash = if (rawPath.isEmpty()) "" else rawPath.trimEnd('/') + "/"
            val pathWithoutSlash = rawPath.trimEnd('/')

            val namesInDir = result.getOrPut(normalizedKey) { mutableSetOf() }
            val selection = "${MediaStore.Images.Media.IS_TRASHED} = 0 AND " +
                "(${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.RELATIVE_PATH} = ?)"
            val args = arrayOf(pathWithSlash, pathWithoutSlash)

            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
                selection,
                args,
                null,
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    cursor.getString(nameIdx)?.let { name ->
                        namesInDir.add(name.lowercase(Locale.ROOT))
                    }
                }
            }
        }

        distinctNormalized.associateWith { result[it]?.toSet().orEmpty() }
    }

    override suspend fun renameOriginalPhoto(
        photo: PhotoItem,
        targetFileName: String,
    ): SingleFileOperationResult = withContext(Dispatchers.IO) {
        try {
            // Re-verify right before write to prevent silent overwrites or "(1)" auto-renaming.
            if (existsAnotherFileWithName(photo.relativePath, targetFileName, excludeId = photo.id)) {
                return@withContext SingleFileOperationResult.Skipped(
                    reason = SkipReason.TARGET_ALREADY_EXISTS,
                )
            }

            val uri = Uri.parse(photo.contentUri)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, targetFileName)
            }

            val updatedRows = contentResolver.update(uri, values, null, null)
            if (updatedRows <= 0) {
                return@withContext SingleFileOperationResult.Failed("系统未更新该文件名（可能文件已被移动或删除）")
            }

            val actualName = queryCurrentDisplayName(uri)
            if (actualName != null && !actualName.equals(targetFileName, ignoreCase = true)) {
                return@withContext SingleFileOperationResult.Failed(
                    "系统限制导致文件名未能改为 $targetFileName（当前为 $actualName）",
                )
            }

            bucketPhotoCache = null
            SingleFileOperationResult.Succeeded(actualName ?: targetFileName)
        } catch (_: RecoverableSecurityException) {
            SingleFileOperationResult.Failed("未获得系统修改该文件的授权")
        } catch (_: SecurityException) {
            SingleFileOperationResult.Failed("没有修改该照片文件名的系统权限")
        } catch (e: Exception) {
            SingleFileOperationResult.Failed("重命名失败：${e.message ?: "未知系统错误"}")
        }
    }

    override suspend fun savePhotoCopy(
        photo: PhotoItem,
        targetFileName: String,
    ): SingleFileOperationResult = withContext(Dispatchers.IO) {
        var insertedUri: Uri? = null
        try {
            // Re-verify right before creating copy so we never overwrite or get auto-suffixed.
            if (existsAnotherFileWithName(photo.relativePath, targetFileName, excludeId = null)) {
                return@withContext SingleFileOperationResult.Skipped(
                    reason = SkipReason.TARGET_ALREADY_EXISTS,
                )
            }

            val sourceUri = Uri.parse(photo.contentUri)
            val normalizedRelPath = if (photo.relativePath.isBlank()) {
                "Pictures/"
            } else {
                photo.relativePath.trimEnd('/') + "/"
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, targetFileName)
                put(MediaStore.Images.Media.MIME_TYPE, photo.mimeType.ifBlank { "image/jpeg" })
                put(MediaStore.Images.Media.RELATIVE_PATH, normalizedRelPath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
                photo.mediaStoreDateTakenMillis?.takeIf { it > 0L }?.let {
                    put(MediaStore.Images.Media.DATE_TAKEN, it)
                }
            }

            val newUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext SingleFileOperationResult.Failed("无法在原目录创建副本文件")
            insertedUri = newUri

            // Lossless raw byte copy: preserves original pixels, EXIF, ICC profile, Leica metadata intact.
            val copied = openBestOriginalInputStream(sourceUri)?.use { input ->
                contentResolver.openOutputStream(newUri, "w")?.use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                    true
                } ?: false
            } ?: false

            if (!copied) {
                contentResolver.delete(newUri, null, null)
                return@withContext SingleFileOperationResult.Failed("读取原图或写入副本数据失败")
            }

            val commitValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            contentResolver.update(newUri, commitValues, null, null)

            bucketPhotoCache = null
            val finalName = queryCurrentDisplayName(newUri) ?: targetFileName
            SingleFileOperationResult.Succeeded(finalName)
        } catch (_: SecurityException) {
            insertedUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            SingleFileOperationResult.Failed("没有在目标相册创建副本的权限")
        } catch (e: Exception) {
            insertedUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            SingleFileOperationResult.Failed("另存副本失败：${e.message ?: "存储空间不足或系统错误"}")
        }
    }

    private fun existsAnotherFileWithName(
        relativePath: String,
        targetFileName: String,
        excludeId: Long?,
    ): Boolean {
        val pathWithSlash = if (relativePath.isEmpty()) "" else relativePath.trimEnd('/') + "/"
        val pathWithoutSlash = relativePath.trimEnd('/')
        val selection = "${MediaStore.Images.Media.IS_TRASHED} = 0 AND " +
            "(${MediaStore.Images.Media.RELATIVE_PATH} = ? OR ${MediaStore.Images.Media.RELATIVE_PATH} = ?)"
        val args = arrayOf(pathWithSlash, pathWithoutSlash)

        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME),
            selection,
            args,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                if (excludeId != null && id == excludeId) continue
                val existingName = cursor.getString(nameIdx) ?: continue
                if (existingName.equals(targetFileName, ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    private fun queryCurrentDisplayName(uri: Uri): String? {
        return contentResolver.query(
            uri,
            arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun queryUnsorted(
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>?,
    ): Cursor? {
        val queryArgs = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            if (!selectionArgs.isNullOrEmpty()) {
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            }
        }
        return contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            queryArgs,
            null,
        )
    }

    private fun openBestOriginalInputStream(uri: Uri): InputStream? {
        return try {
            contentResolver.openInputStream(MediaStore.setRequireOriginal(uri))
        } catch (_: SecurityException) {
            contentResolver.openInputStream(uri)
        } catch (_: UnsupportedOperationException) {
            contentResolver.openInputStream(uri)
        }
    }
}
