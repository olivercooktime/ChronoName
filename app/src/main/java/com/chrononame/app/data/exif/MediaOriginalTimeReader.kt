package com.chrononame.app.data.exif

import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.OriginalTimeSource
import com.chrononame.app.domain.naming.ExifDateParser
import java.io.InputStream

/**
 * Reads the embedded original capture timestamp from a MediaStore photo URI.
 *
 * Strict compliance with product rules:
 * - Only trusts EXIF DateTimeOriginal, EXIF DateTimeDigitized, or XMP DateTimeOriginal/DateCreated.
 * - Deliberately NEVER uses EXIF TAG_DATETIME (file modification time), MediaStore DATE_MODIFIED,
 *   or filesystem lastModified().
 * - Uses MediaStore.setRequireOriginal(uri) on Android 14+ when ACCESS_MEDIA_LOCATION is available
 *   to read unredacted original headers (important on Xiaomi HyperOS).
 */
class MediaOriginalTimeReader(
    private val contentResolver: ContentResolver,
) {
    fun readOriginalTime(contentUriString: String): OriginalTimeResult {
        val uri = Uri.parse(contentUriString)
        return try {
            openBestOriginalStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)

                // 1. Primary: EXIF DateTimeOriginal (+ SubSecTimeOriginal)
                val dtOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                val subSecOriginal = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)
                ExifDateParser.parseExifDateTime(dtOriginal, subSecOriginal)?.let { parsed ->
                    return OriginalTimeResult.Found(
                        capturedAt = parsed,
                        source = OriginalTimeSource.EXIF_DATETIME_ORIGINAL,
                    )
                }

                // 2. Secondary: EXIF DateTimeDigitized (+ SubSecTimeDigitized)
                // Note: Intentionally skipping TAG_DATETIME because in EXIF spec it is modification time.
                val dtDigitized = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                val subSecDigitized = exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED)
                ExifDateParser.parseExifDateTime(dtDigitized, subSecDigitized)?.let { parsed ->
                    return OriginalTimeResult.Found(
                        capturedAt = parsed,
                        source = OriginalTimeSource.EXIF_DATETIME_DIGITIZED,
                    )
                }

                // 3. Tertiary: XMP original capture timestamp (common in Lightroom / Snapseed / PNG exports)
                val xmpRaw = exif.getAttribute(ExifInterface.TAG_XMP)
                ExifDateParser.parseXmpOriginalDateTime(xmpRaw)?.let { parsed ->
                    return OriginalTimeResult.Found(
                        capturedAt = parsed,
                        source = OriginalTimeSource.XMP_DATETIME_ORIGINAL,
                    )
                }

                OriginalTimeResult.Missing()
            } ?: OriginalTimeResult.ReadError("无法打开照片文件流")
        } catch (se: SecurityException) {
            OriginalTimeResult.ReadError("没有读取该照片的权限")
        } catch (e: Exception) {
            OriginalTimeResult.ReadError("读取照片元数据失败：${e.message ?: "文件格式不受支持"}")
        }
    }

    private fun openBestOriginalStream(uri: Uri): InputStream? {
        return try {
            val originalUri = MediaStore.setRequireOriginal(uri)
            contentResolver.openInputStream(originalUri)
        } catch (_: SecurityException) {
            contentResolver.openInputStream(uri)
        } catch (_: UnsupportedOperationException) {
            contentResolver.openInputStream(uri)
        }
    }
}
