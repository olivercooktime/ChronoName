package com.chrononame.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chrononame.app.data.exif.MediaOriginalTimeReader
import com.chrononame.app.data.media.MediaStorePhotoRepository
import com.chrononame.app.data.preferences.PreferencesRepository
import com.chrononame.app.ui.screens.FullScreenViewerScreen
import com.chrononame.app.ui.screens.GalleryScreen
import com.chrononame.app.ui.screens.RenamePreviewScreen
import com.chrononame.app.ui.screens.RenameResultScreen
import com.chrononame.app.ui.screens.SettingsScreen
import com.chrononame.app.ui.state.AppScreen
import com.chrononame.app.ui.state.MainViewModel
import com.chrononame.app.ui.state.MainViewModelFactory
import com.chrononame.app.ui.state.MediaPermissionLevel
import com.chrononame.app.ui.theme.ChronoNameTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val resolver = applicationContext.contentResolver
        val photoRepo = MediaStorePhotoRepository(
            contentResolver = resolver,
            originalTimeReader = MediaOriginalTimeReader(resolver),
            allPhotosTitle = getString(R.string.all_photos_album),
        )
        val prefsRepo = PreferencesRepository(applicationContext)
        MainViewModelFactory(photoRepo, prefsRepo)
    }

    private var hasAutoRequestedPermissions = false

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        syncPermissionStatus()
    }

    private val writeRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.executeCurrentPlan()
        } else {
            viewModel.onWriteAuthorizationDenied()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialLevel = evaluateMediaPermissionLevel()
        viewModel.onPermissionStatusChanged(initialLevel)
        if (initialLevel == MediaPermissionLevel.DENIED && !hasAutoRequestedPermissions) {
            hasAutoRequestedPermissions = true
            requestMediaPermissions()
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkSurfaceScreen = state.currentScreen is AppScreen.FullScreenViewer

            // Adjust status bar & navigation bar icon luminance dynamically (Xiaomi 14 edge-to-edge)
            DisposableEffect(systemDark, isDarkSurfaceScreen) {
                val useLightContent = systemDark || isDarkSurfaceScreen
                enableEdgeToEdge(
                    statusBarStyle = if (useLightContent) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                    navigationBarStyle = if (useLightContent) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                )
                onDispose {}
            }

            ChronoNameTheme(darkTheme = systemDark) {
                val interceptBack = state.currentScreen !is AppScreen.Gallery || state.isSelectionMode
                BackHandler(enabled = interceptBack) {
                    viewModel.navigateBack()
                }

                Crossfade(
                    targetState = state.currentScreen,
                    label = "screen_transition",
                ) { screen ->
                    when (screen) {
                        AppScreen.Gallery -> {
                            GalleryScreen(
                                state = state,
                                onRequestPermission = { requestMediaPermissions() },
                                onOpenSystemSettings = { openAppSystemSettings() },
                                onSelectAlbum = { viewModel.selectAlbum(it) },
                                onDrawerOpened = { viewModel.refreshAlbums() },
                                onOpenSettings = { viewModel.openSettings() },
                                onPhotoTap = { photoIndex, photoId ->
                                    if (state.isSelectionMode) {
                                        viewModel.togglePhotoSelection(photoId)
                                    } else {
                                        viewModel.openFullScreenViewer(photoIndex)
                                    }
                                },
                                onApplyDragSelection = { viewModel.applyDragSelection(it) },
                                onToggleDaySelection = { viewModel.toggleDaySelection(it) },
                                onClearSelection = { viewModel.clearSelection() },
                                onLoadMore = { viewModel.loadMorePhotosIfNeeded() },
                                onPreviewRename = { viewModel.openRenamePreview() },
                            )
                        }

                        is AppScreen.FullScreenViewer -> {
                            FullScreenViewerScreen(
                                photos = state.photos,
                                initialIndex = screen.initialIndex,
                                selectedPhotoIds = state.selectedPhotoIds,
                                timeCache = state.viewerTimeCache,
                                onInspectPhotoTime = { viewModel.loadOriginalTimeForViewer(it) },
                                onToggleSelect = { viewModel.togglePhotoSelection(it) },
                                onLoadMore = { viewModel.loadMorePhotosIfNeeded() },
                                onBack = { viewModel.navigateBack() },
                            )
                        }

                        AppScreen.RenamePreview -> {
                            RenamePreviewScreen(
                                state = state,
                                onBack = { viewModel.navigateBack() },
                                onConfirmExecute = { triggerConfirmExecution() },
                            )
                        }

                        AppScreen.RenameResult -> {
                            val report = state.executionReport
                            if (report != null) {
                                RenameResultScreen(
                                    report = report,
                                    onDone = { viewModel.finishResultAndReturn() },
                                )
                            }
                        }

                        AppScreen.Settings -> {
                            SettingsScreen(
                                preferences = state.preferences,
                                onUpdateNamingConfig = { viewModel.updateNamingConfig(it) },
                                onUpdateBrowseMode = { viewModel.updateBrowseMode(it) },
                                onUpdateSaveMode = { viewModel.updateSaveMode(it) },
                                onUpdateGridColumns = { viewModel.updateGridColumns(it) },
                                onBack = { viewModel.navigateBack() },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncPermissionStatus()
    }

    private fun evaluateMediaPermissionLevel(): MediaPermissionLevel {
        val fullGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_MEDIA_IMAGES,
        ) == PackageManager.PERMISSION_GRANTED
        if (fullGranted) return MediaPermissionLevel.FULL

        val partialGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ) == PackageManager.PERMISSION_GRANTED
        if (partialGranted) return MediaPermissionLevel.PARTIAL

        return MediaPermissionLevel.DENIED
    }

    private fun syncPermissionStatus() {
        viewModel.onPermissionStatusChanged(evaluateMediaPermissionLevel())
    }

    private fun requestMediaPermissions() {
        mediaPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
                Manifest.permission.ACCESS_MEDIA_LOCATION,
            ),
        )
    }

    private fun openAppSystemSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startActivity(intent)
    }

    private fun triggerConfirmExecution() {
        val urisNeedingPermission = viewModel.getUrisRequiringWritePermission()
        if (urisNeedingPermission.isEmpty()) {
            // SAVE_COPY mode or no write-request needed: execute immediately without extra dialog
            viewModel.executeCurrentPlan()
            return
        }

        try {
            val uris = urisNeedingPermission.map { Uri.parse(it) }
            val pendingIntent = MediaStore.createWriteRequest(contentResolver, uris)
            val request = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
            writeRequestLauncher.launch(request)
        } catch (_: Exception) {
            viewModel.onWriteAuthorizationDenied()
        }
    }
}
