package com.chrononame.app.ui.state

import androidx.compose.runtime.Immutable
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenameExecutionReport
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.UserPreferences
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class MediaPermissionLevel {
    UNKNOWN,
    DENIED,
    PARTIAL,
    FULL,
}

@Immutable
sealed interface AppScreen {
    data object Gallery : AppScreen
    data class FullScreenViewer(val initialIndex: Int) : AppScreen
    data object RenamePreview : AppScreen
    data object RenameResult : AppScreen
    data object Settings : AppScreen
}

@Immutable
data class ExecutionProgress(
    val processed: Int = 0,
    val total: Int = 0,
)

@Immutable
sealed interface GalleryGridEntry {
    val gridKey: String

    @Immutable
    data class DateHeader(
        val date: LocalDate,
        val formattedTitle: String,
        val photoIds: List<Long>,
    ) : GalleryGridEntry {
        override val gridKey: String = "header_$date"
    }

    @Immutable
    data class PhotoTile(
        val photo: PhotoItem,
        val photoIndex: Int,
    ) : GalleryGridEntry {
        override val gridKey: String = "photo_${photo.id}"
    }
}

private val MONTH_DAY_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
private val SAME_YEAR_DAY_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
private val FULL_YEAR_DAY_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)

fun buildGalleryGridEntries(
    photos: List<PhotoItem>,
    browseMode: BrowseMode,
): List<GalleryGridEntry> {
    if (photos.isEmpty()) return emptyList()

    if (browseMode == BrowseMode.RECENT) {
        val entries = ArrayList<GalleryGridEntry>(photos.size)
        for (idx in photos.indices) {
            entries.add(GalleryGridEntry.PhotoTile(photo = photos[idx], photoIndex = idx))
        }
        return entries
    }

    val zoneId = ZoneId.systemDefault()
    val today = LocalDate.now(zoneId)
    val yesterday = today.minusDays(1)
    val currentYear = today.year

    // Group matching local calendar days while preserving original photoIndex
    val grouped = LinkedHashMap<LocalDate, MutableList<GalleryGridEntry.PhotoTile>>()
    for (idx in photos.indices) {
        val photo = photos[idx]
        val day = photo.galleryDisplayDate(zoneId)
        grouped.getOrPut(day) { ArrayList() }
            .add(GalleryGridEntry.PhotoTile(photo = photo, photoIndex = idx))
    }

    val entries = ArrayList<GalleryGridEntry>(photos.size + grouped.size)
    for ((date, dayTiles) in grouped) {
        val title = when (date) {
            today -> "今天 · ${date.format(MONTH_DAY_FORMATTER)}"
            yesterday -> "昨天 · ${date.format(MONTH_DAY_FORMATTER)}"
            else -> {
                val formatter = if (date.year == currentYear) {
                    SAME_YEAR_DAY_FORMATTER
                } else {
                    FULL_YEAR_DAY_FORMATTER
                }
                date.format(formatter)
            }
        }
        val photoIds = ArrayList<Long>(dayTiles.size)
        for (tile in dayTiles) {
            photoIds.add(tile.photo.id)
        }
        entries.add(
            GalleryGridEntry.DateHeader(
                date = date,
                formattedTitle = title,
                photoIds = photoIds,
            ),
        )
        entries.addAll(dayTiles)
    }
    return entries
}

@Immutable
data class MainUiState(
    val permissionLevel: MediaPermissionLevel = MediaPermissionLevel.UNKNOWN,
    val currentScreen: AppScreen = AppScreen.Gallery,
    val preferences: UserPreferences = UserPreferences(),

    // Albums (left drawer)
    val albums: List<AlbumItem> = emptyList(),
    val currentAlbum: AlbumItem = AlbumItem(
        bucketId = null,
        name = "全部照片",
        coverUri = null,
        photoCount = 0,
    ),
    val isAlbumsLoading: Boolean = false,

    // Gallery photos (loaded incrementally) and precomputed grid entries (built off main thread)
    val photos: List<PhotoItem> = emptyList(),
    val gridEntries: List<GalleryGridEntry> = emptyList(),
    val isInitialLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMorePhotos: Boolean = true,

    // Selection state
    val isSelectionMode: Boolean = false,
    val selectedPhotoIds: Set<Long> = emptySet(),

    // Full-screen viewer lazy EXIF cache
    val viewerTimeCache: Map<Long, OriginalTimeResult> = emptyMap(),

    // Rename preview state
    val isBuildingPlan: Boolean = false,
    val renamePlan: List<RenamePlanItem> = emptyList(),
    val previewBannerMessage: String? = null,

    // Rename execution & result state
    val isExecuting: Boolean = false,
    val executionProgress: ExecutionProgress = ExecutionProgress(),
    val executionReport: RenameExecutionReport? = null,
) {
    val selectedCount: Int get() = selectedPhotoIds.size
    val executablePlanCount: Int get() = renamePlan.count { it.isExecutable }
    val skippedPlanCount: Int get() = renamePlan.size - executablePlanCount
}
