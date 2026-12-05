package com.chrononame.app.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chrononame.app.data.media.PhotoRepository
import com.chrononame.app.data.preferences.PreferencesRepository
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.usecase.BuildRenamePlanUseCase
import com.chrononame.app.domain.usecase.ExecuteRenameUseCase
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(
    private val photoRepository: PhotoRepository,
    private val preferencesRepository: PreferencesRepository,
    private val buildRenamePlanUseCase: BuildRenamePlanUseCase,
    private val executeRenameUseCase: ExecuteRenameUseCase,
) : ViewModel() {

    companion object {
        private const val FIRST_PAGE_SIZE = 150
        private const val NEXT_PAGE_SIZE = 300
        private const val ALBUM_REFRESH_COOLDOWN_MS = 30_000L
    }

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var photoLoadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var albumLoadJob: Job? = null
    private var planBuildJob: Job? = null
    private var executeJob: Job? = null
    private var lastLoadedBrowseMode: BrowseMode? = null
    private var hasInitializedPreferences = false
    private var lastAlbumsLoadedAtMs = 0L

    init {
        viewModelScope.launch {
            preferencesRepository.preferencesFlow.collect { prefs ->
                val previousBrowseMode = lastLoadedBrowseMode
                _uiState.update { it.copy(preferences = prefs) }

                val shouldRebuildForBrowseModeChange = hasInitializedPreferences &&
                    previousBrowseMode != null &&
                    previousBrowseMode != prefs.browseMode &&
                    hasMediaAccess(_uiState.value.permissionLevel)

                hasInitializedPreferences = true
                lastLoadedBrowseMode = prefs.browseMode

                if (shouldRebuildForBrowseModeChange) {
                    val currentPhotos = _uiState.value.photos
                    if (currentPhotos.isNotEmpty()) {
                        val rebuiltEntries = withContext(Dispatchers.Default) {
                            buildGalleryGridEntries(currentPhotos, prefs.browseMode)
                        }
                        _uiState.update { current ->
                            if (current.preferences.browseMode == prefs.browseMode && current.photos === currentPhotos) {
                                current.copy(gridEntries = rebuiltEntries)
                            } else {
                                current
                            }
                        }
                    } else {
                        reloadCurrentAlbumPhotos()
                    }
                }
            }
        }
    }

    fun onPermissionStatusChanged(level: MediaPermissionLevel) {
        val previous = _uiState.value.permissionLevel
        if (previous == level && level != MediaPermissionLevel.PARTIAL) return
        _uiState.update { it.copy(permissionLevel = level) }

        if (hasMediaAccess(level)) {
            if (!hasMediaAccess(previous) || _uiState.value.photos.isEmpty()) {
                reloadCurrentAlbumPhotos()
                refreshAlbums(force = true)
            } else if (level == MediaPermissionLevel.PARTIAL && previous == MediaPermissionLevel.PARTIAL) {
                // User may have updated selected photos in Android 14 partial picker
                reloadCurrentAlbumPhotos()
                refreshAlbums(force = true)
            }
        }
    }

    fun reloadCurrentAlbumPhotos() {
        val state = _uiState.value
        if (!hasMediaAccess(state.permissionLevel)) return

        photoLoadJob?.cancel()
        loadMoreJob?.cancel()
        val bucketId = state.currentAlbum.bucketId
        val browseMode = state.preferences.browseMode
        lastLoadedBrowseMode = browseMode

        photoLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInitialLoading = true,
                    isLoadingMore = false,
                    hasMorePhotos = true,
                )
            }

            val firstPage = runCatching {
                photoRepository.loadPhotosPage(
                    bucketId = bucketId,
                    browseMode = browseMode,
                    offset = 0,
                    limit = FIRST_PAGE_SIZE,
                )
            }.getOrDefault(emptyList())

            val entries = withContext(Dispatchers.Default) {
                buildGalleryGridEntries(firstPage, browseMode)
            }

            _uiState.update { current ->
                // Prune selection IDs that are no longer in the active album after reload
                val retainedSelection = if (current.selectedPhotoIds.isEmpty()) {
                    emptySet()
                } else {
                    val validIds = firstPage.mapTo(HashSet(firstPage.size)) { it.id }
                    current.selectedPhotoIds.intersect(validIds)
                }
                current.copy(
                    photos = firstPage,
                    gridEntries = entries,
                    isInitialLoading = false,
                    hasMorePhotos = firstPage.size >= FIRST_PAGE_SIZE,
                    selectedPhotoIds = retainedSelection,
                    isSelectionMode = current.isSelectionMode && retainedSelection.isNotEmpty(),
                )
            }
        }
    }

    fun loadMorePhotosIfNeeded() {
        val state = _uiState.value
        if (
            !hasMediaAccess(state.permissionLevel) ||
            state.isInitialLoading ||
            state.isLoadingMore ||
            !state.hasMorePhotos
        ) {
            return
        }

        val currentPhotos = state.photos
        val currentOffset = currentPhotos.size
        val bucketId = state.currentAlbum.bucketId
        val browseMode = state.preferences.browseMode

        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }

            val nextPage = runCatching {
                photoRepository.loadPhotosPage(
                    bucketId = bucketId,
                    browseMode = browseMode,
                    offset = currentOffset,
                    limit = NEXT_PAGE_SIZE,
                )
            }.getOrDefault(emptyList())

            val (mergedPhotos, mergedEntries) = withContext(Dispatchers.Default) {
                val existingIds = currentPhotos.mapTo(HashSet(currentPhotos.size)) { it.id }
                val uniqueNext = nextPage.filter { it.id !in existingIds }
                val combined = ArrayList<PhotoItem>(currentPhotos.size + uniqueNext.size).apply {
                    addAll(currentPhotos)
                    addAll(uniqueNext)
                }
                combined to buildGalleryGridEntries(combined, browseMode)
            }

            _uiState.update { current ->
                // Guard against race if user switched album/mode while page was loading
                if (current.currentAlbum.bucketId != bucketId || current.preferences.browseMode != browseMode) {
                    return@update current.copy(isLoadingMore = false)
                }
                current.copy(
                    photos = mergedPhotos,
                    gridEntries = mergedEntries,
                    isLoadingMore = false,
                    hasMorePhotos = nextPage.size >= NEXT_PAGE_SIZE,
                )
            }
        }
    }

    fun refreshAlbums(force: Boolean = false) {
        val currentState = _uiState.value
        if (!hasMediaAccess(currentState.permissionLevel)) return

        val now = SystemClock.elapsedRealtime()
        if (!force && currentState.albums.isNotEmpty() && (now - lastAlbumsLoadedAtMs) < ALBUM_REFRESH_COOLDOWN_MS) {
            return
        }

        albumLoadJob?.cancel()
        albumLoadJob = viewModelScope.launch {
            if (currentState.albums.isEmpty()) {
                _uiState.update { it.copy(isAlbumsLoading = true) }
            }
            val loadedAlbums = runCatching { photoRepository.loadAlbums() }.getOrDefault(emptyList())
            lastAlbumsLoadedAtMs = SystemClock.elapsedRealtime()

            _uiState.update { current ->
                val updatedCurrent = loadedAlbums.firstOrNull { it.bucketId == current.currentAlbum.bucketId }
                    ?: loadedAlbums.firstOrNull()
                    ?: current.currentAlbum
                if (loadedAlbums == current.albums &&
                    updatedCurrent == current.currentAlbum &&
                    !current.isAlbumsLoading
                ) {
                    current
                } else {
                    current.copy(
                        albums = loadedAlbums,
                        currentAlbum = updatedCurrent,
                        isAlbumsLoading = false,
                    )
                }
            }
        }
    }

    fun selectAlbum(album: AlbumItem) {
        if (_uiState.value.currentAlbum.bucketId == album.bucketId) return
        _uiState.update {
            it.copy(
                currentAlbum = album,
                photos = emptyList(),
                gridEntries = emptyList(),
                isSelectionMode = false,
                selectedPhotoIds = emptySet(),
            )
        }
        reloadCurrentAlbumPhotos()
    }

    // --- Selection operations ---

    fun enterSelectionAndSelect(photoId: Long) {
        _uiState.update { current ->
            current.copy(
                isSelectionMode = true,
                selectedPhotoIds = current.selectedPhotoIds + photoId,
            )
        }
    }

    fun togglePhotoSelection(photoId: Long) {
        _uiState.update { current ->
            val updated = if (photoId in current.selectedPhotoIds) {
                current.selectedPhotoIds - photoId
            } else {
                current.selectedPhotoIds + photoId
            }
            current.copy(
                isSelectionMode = updated.isNotEmpty(),
                selectedPhotoIds = updated,
            )
        }
    }

    fun applyDragSelection(newSelectedIds: Set<Long>) {
        _uiState.update { current ->
            current.copy(
                isSelectionMode = true,
                selectedPhotoIds = newSelectedIds,
            )
        }
    }

    fun toggleDaySelection(dayPhotoIds: List<Long>) {
        if (dayPhotoIds.isEmpty()) return
        _uiState.update { current ->
            val allSelected = dayPhotoIds.all { it in current.selectedPhotoIds }
            val updated = if (allSelected) {
                current.selectedPhotoIds - dayPhotoIds.toSet()
            } else {
                current.selectedPhotoIds + dayPhotoIds
            }
            current.copy(
                isSelectionMode = updated.isNotEmpty(),
                selectedPhotoIds = updated,
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                isSelectionMode = false,
                selectedPhotoIds = emptySet(),
            )
        }
    }

    // --- Navigation ---

    fun openFullScreenViewer(photoIndex: Int) {
        val safeIndex = photoIndex.coerceIn(0, (_uiState.value.photos.lastIndex).coerceAtLeast(0))
        _uiState.update { it.copy(currentScreen = AppScreen.FullScreenViewer(safeIndex)) }
    }

    fun loadOriginalTimeForViewer(photo: PhotoItem) {
        if (_uiState.value.viewerTimeCache.containsKey(photo.id)) return
        viewModelScope.launch {
            val result = photoRepository.readOriginalCaptureTime(photo)
            _uiState.update { current ->
                current.copy(viewerTimeCache = current.viewerTimeCache + (photo.id to result))
            }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(currentScreen = AppScreen.Settings) }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        return when (state.currentScreen) {
            AppScreen.Gallery -> {
                if (state.isSelectionMode) {
                    clearSelection()
                    true
                } else {
                    false
                }
            }

            is AppScreen.FullScreenViewer -> {
                _uiState.update { it.copy(currentScreen = AppScreen.Gallery) }
                true
            }

            AppScreen.Settings -> {
                _uiState.update { it.copy(currentScreen = AppScreen.Gallery) }
                true
            }

            AppScreen.RenamePreview -> {
                if (state.isExecuting) {
                    true // Ignore back while write operation is actively running
                } else {
                    planBuildJob?.cancel()
                    _uiState.update {
                        it.copy(
                            currentScreen = AppScreen.Gallery,
                            previewBannerMessage = null,
                        )
                    }
                    true
                }
            }

            AppScreen.RenameResult -> {
                finishResultAndReturn()
                true
            }
        }
    }

    // --- Rename Preview & Execution ---

    fun openRenamePreview() {
        val state = _uiState.value
        val selectedPhotos = state.photos.filter { it.id in state.selectedPhotoIds }
        if (selectedPhotos.isEmpty()) return

        planBuildJob?.cancel()
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.RenamePreview,
                isBuildingPlan = true,
                renamePlan = emptyList(),
                previewBannerMessage = null,
            )
        }

        planBuildJob = viewModelScope.launch {
            val plan = buildRenamePlanUseCase(
                selectedPhotos = selectedPhotos,
                namingConfig = state.preferences.naming,
                saveMode = state.preferences.saveMode,
            )
            _uiState.update {
                it.copy(
                    isBuildingPlan = false,
                    renamePlan = plan,
                )
            }
        }
    }

    /**
     * Returns the list of content URIs requiring Android 14+ MediaStore.createWriteRequest
     * authorization, or empty list if direct execution can proceed (e.g., SAVE_COPY mode).
     */
    fun getUrisRequiringWritePermission(): List<String> {
        val state = _uiState.value
        if (state.preferences.saveMode != SaveMode.RENAME_ORIGINAL) return emptyList()
        return state.renamePlan
            .filter { it.isExecutable }
            .map { it.photo.contentUri }
    }

    fun onWriteAuthorizationDenied() {
        _uiState.update {
            it.copy(
                previewBannerMessage = "未获得系统文件修改授权，未对任何照片进行更改",
            )
        }
    }

    fun executeCurrentPlan() {
        val state = _uiState.value
        if (state.isExecuting || state.renamePlan.isEmpty()) return

        val planSnapshot = state.renamePlan
        val saveMode = state.preferences.saveMode

        executeJob?.cancel()
        executeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExecuting = true,
                    previewBannerMessage = null,
                    executionProgress = ExecutionProgress(processed = 0, total = planSnapshot.size),
                )
            }

            val report = executeRenameUseCase(
                plan = planSnapshot,
                saveMode = saveMode,
                onProgress = { processed, total ->
                    _uiState.update {
                        it.copy(executionProgress = ExecutionProgress(processed, total))
                    }
                },
            )

            _uiState.update {
                it.copy(
                    isExecuting = false,
                    executionReport = report,
                    currentScreen = AppScreen.RenameResult,
                )
            }
        }
    }

    fun finishResultAndReturn() {
        _uiState.update {
            it.copy(
                currentScreen = AppScreen.Gallery,
                isSelectionMode = false,
                selectedPhotoIds = emptySet(),
                renamePlan = emptyList(),
                executionReport = null,
                previewBannerMessage = null,
                viewerTimeCache = emptyMap(),
            )
        }
        reloadCurrentAlbumPhotos()
        refreshAlbums(force = true)
    }

    // --- Settings updates ---

    fun updateNamingConfig(config: NamingConfig) {
        viewModelScope.launch {
            preferencesRepository.updateNamingConfig(config)
        }
    }

    fun updateBrowseMode(mode: BrowseMode) {
        viewModelScope.launch {
            preferencesRepository.updateBrowseMode(mode)
        }
    }

    fun updateSaveMode(mode: SaveMode) {
        viewModelScope.launch {
            preferencesRepository.updateSaveMode(mode)
        }
    }

    fun updateGridColumns(columns: Int) {
        viewModelScope.launch {
            preferencesRepository.updateGridColumns(columns)
        }
    }

    private fun hasMediaAccess(level: MediaPermissionLevel): Boolean {
        return level == MediaPermissionLevel.FULL || level == MediaPermissionLevel.PARTIAL
    }
}

class MainViewModelFactory(
    private val photoRepository: PhotoRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MainViewModel(
            photoRepository = photoRepository,
            preferencesRepository = preferencesRepository,
            buildRenamePlanUseCase = BuildRenamePlanUseCase(photoRepository),
            executeRenameUseCase = ExecuteRenameUseCase(photoRepository),
        ) as T
    }
}
