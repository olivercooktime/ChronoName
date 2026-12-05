package com.chrononame.app.domain.model

import androidx.compose.runtime.Immutable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Represents an image entry loaded from Android MediaStore.
 * Note: [mediaStoreDateTakenMillis] is only used for fast initial gallery sorting/grouping.
 * Actual renaming strictly verifies the original capture timestamp stored inside the photo file
 * (EXIF DateTimeOriginal / DateTimeDigitized / XMP DateTimeOriginal) and never falls back to
 * file modification time.
 */
@Immutable
data class PhotoItem(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val bucketId: String,
    val bucketName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSeconds: Long,
    val mediaStoreDateTakenMillis: Long?,
) {
    /**
     * Grouping date used in "按日期" (By Date) browsing mode.
     * Uses MediaStore DATE_TAKEN when valid, otherwise falls back to DATE_ADDED purely for
     * visual gallery timeline placement (never used as rename timestamp).
     */
    fun galleryDisplayDate(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        val epochMillis = mediaStoreDateTakenMillis?.takeIf { it > 0L }
            ?: (dateAddedSeconds * 1000L)
        return Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
    }
}
