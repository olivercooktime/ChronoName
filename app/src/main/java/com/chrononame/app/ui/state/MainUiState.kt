package com.chrononame.app.ui.state

import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenameExecutionReport
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.UserPreferences

enum class MediaPermissionLevel {
    UNKNOWN,
    DENIED,
    PARTIAL,
    FULL,
}

sealed interface AppScreen {
    data object Gallery : AppScreen
    data class FullScreenViewer(val initialIndex: Int) : AppScreen
    data object RenamePreview : AppScreen
    data object RenameResult : AppScreen
    data object Settings : AppScreen
}

data class ExecutionProgress(
    val processed: Int = 0,
    val total: Int = 0,
)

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

    // Gallery photos (loaded incrementally)
    val photos: List<PhotoItem> = emptyList(),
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
