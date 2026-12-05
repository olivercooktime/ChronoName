package com.chrononame.app.data.media

import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.SkipReason

sealed interface SingleFileOperationResult {
    data class Succeeded(val finalDisplayName: String) : SingleFileOperationResult
    data class Skipped(val reason: SkipReason, val detail: String = reason.explanation) : SingleFileOperationResult
    data class Failed(val detail: String) : SingleFileOperationResult
}

interface PhotoRepository {
    /**
     * Loads a single page of photos without scanning the entire gallery.
     * Both RECENT and BY_DATE sort by capture time (DATE_TAKEN DESC, falling back to
     * DATE_ADDED when DATE_TAKEN is missing) so the newest captured photos always appear first.
     */
    suspend fun loadPhotosPage(
        bucketId: String?,
        browseMode: BrowseMode,
        offset: Int,
        limit: Int,
    ): List<PhotoItem>

    /**
     * Loads the list of albums (starting with "全部照片") with cover URI and photo counts.
     */
    suspend fun loadAlbums(): List<AlbumItem>

    /**
     * Reads the embedded original capture timestamp from the photo file itself (EXIF/XMP).
     * Never falls back to file modification time.
     */
    suspend fun readOriginalCaptureTime(photo: PhotoItem): OriginalTimeResult

    /**
     * Queries existing filenames (lowercased) inside the given relative directories
     * to detect case-insensitive filename collisions before execution.
     */
    suspend fun queryExistingFilenamesByDirectory(relativePaths: Set<String>): Map<String, Set<String>>

    /**
     * Renames an existing MediaStore photo in-place by updating DISPLAY_NAME only.
     * Does not modify photo pixel content or capture timestamp.
     */
    suspend fun renameOriginalPhoto(
        photo: PhotoItem,
        targetFileName: String,
    ): SingleFileOperationResult

    /**
     * Losslessly copies the original photo bytes to a new file with [targetFileName]
     * inside the same directory. Does not re-encode or alter EXIF data.
     */
    suspend fun savePhotoCopy(
        photo: PhotoItem,
        targetFileName: String,
    ): SingleFileOperationResult
}
