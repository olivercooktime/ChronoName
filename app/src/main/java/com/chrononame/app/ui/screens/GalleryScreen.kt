package com.chrononame.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import com.chrononame.app.ui.components.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.ui.components.AlbumDrawerContent
import com.chrononame.app.ui.components.DragSelectPhotoGrid
import com.chrononame.app.ui.components.MediaPermissionEmptyState
import com.chrononame.app.ui.components.PartialAccessStrip
import com.chrononame.app.ui.state.MainUiState
import com.chrononame.app.ui.state.MediaPermissionLevel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    state: MainUiState,
    onRequestPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onSelectAlbum: (AlbumItem) -> Unit,
    onDrawerOpened: () -> Unit,
    onOpenSettings: () -> Unit,
    onPhotoTap: (photoIndex: Int, photoId: Long) -> Unit,
    onApplyDragSelection: (Set<Long>) -> Unit,
    onToggleDaySelection: (List<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onLoadMore: () -> Unit,
    onPreviewRename: () -> Unit,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val hasMediaAccess = state.permissionLevel == MediaPermissionLevel.FULL ||
        state.permissionLevel == MediaPermissionLevel.PARTIAL

    val handleSelectAlbum: (AlbumItem) -> Unit = remember(onSelectAlbum, scope, drawerState) {
        { album ->
            onSelectAlbum(album)
            scope.launch { drawerState.close() }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = hasMediaAccess && !state.isSelectionMode,
        drawerContent = {
            AlbumDrawerContent(
                albums = state.albums,
                currentAlbumBucketId = state.currentAlbum.bucketId,
                isLoading = state.isAlbumsLoading,
                onSelectAlbum = handleSelectAlbum,
            )
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (state.isSelectionMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        navigationIcon = {
                            IconButton(onClick = onClearSelection) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "退出多选",
                                )
                            }
                        },
                        title = {
                            Text(
                                text = "已选 ${state.selectedCount} 张",
                                style = MaterialTheme.typography.titleLarge,
                            )
                        },
                        actions = {
                            if (state.selectedCount > 0) {
                                TextButton(onClick = onClearSelection) {
                                    Text(text = "清空")
                                }
                            }
                        },
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        navigationIcon = {
                            IconButton(
                                enabled = hasMediaAccess,
                                onClick = {
                                    onDrawerOpened()
                                    scope.launch { drawerState.open() }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = "切换相册",
                                )
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = hasMediaAccess) {
                                        onDrawerOpened()
                                        scope.launch { drawerState.open() }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = state.currentAlbum.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            // Intentionally NO browse-mode or save-mode toggles on Home screen;
                            // those preferences live exclusively in Settings.
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "设置",
                                )
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (state.permissionLevel) {
                    MediaPermissionLevel.UNKNOWN -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp)
                        }
                    }

                    MediaPermissionLevel.DENIED -> {
                        MediaPermissionEmptyState(
                            onRequestPermission = onRequestPermission,
                            onOpenAppSettings = onOpenSystemSettings,
                        )
                    }

                    MediaPermissionLevel.PARTIAL,
                    MediaPermissionLevel.FULL,
                    -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (state.permissionLevel == MediaPermissionLevel.PARTIAL) {
                                PartialAccessStrip(onManageSelection = onRequestPermission)
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                when {
                                    state.isInitialLoading && state.photos.isEmpty() -> {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(strokeWidth = 2.5.dp)
                                        }
                                    }

                                    state.photos.isEmpty() -> {
                                        EmptyAlbumPlaceholder(albumName = state.currentAlbum.name)
                                    }

                                    else -> {
                                        DragSelectPhotoGrid(
                                            photos = state.photos,
                                            entries = state.gridEntries,
                                            columns = state.preferences.safeGridColumns,
                                            isSelectionMode = state.isSelectionMode,
                                            selectedPhotoIds = state.selectedPhotoIds,
                                            isLoadingMore = state.isLoadingMore,
                                            hasMorePhotos = state.hasMorePhotos,
                                            contentBottomPadding = if (state.selectedCount > 0) 92.dp else 16.dp,
                                            onPhotoTap = onPhotoTap,
                                            onApplyDragSelection = onApplyDragSelection,
                                            onToggleDaySelection = onToggleDaySelection,
                                            onLoadMore = onLoadMore,
                                            gridState = gridState,
                                        )
                                    }
                                }

                                // Floating thumb-friendly bottom bar during selection
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = state.selectedCount > 0,
                                    enter = slideInVertically { it } + fadeIn(),
                                    exit = slideOutVertically { it } + fadeOut(),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = RoundedCornerShape(20.dp),
                                        shadowElevation = 6.dp,
                                        tonalElevation = 2.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.padding(start = 6.dp)) {
                                                Text(
                                                    text = "已选 ${state.selectedCount} 张照片",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = "长按拖动可继续连选",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }

                                            Button(
                                                onClick = onPreviewRename,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.height(44.dp),
                                            ) {
                                                Text(text = "预览新文件名")
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAlbumPlaceholder(albumName: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = AppIcons.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "「$albumName」暂无照片",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "点击左上角可切换到其他相册",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
