package com.chrononame.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import com.chrononame.app.data.media.buildThumbnailImageRequest
import com.chrononame.app.data.media.prefetchThumbnailsIfMissing
import com.chrononame.app.domain.model.AlbumItem
import kotlinx.coroutines.flow.distinctUntilChanged

private val AlbumRowShape = RoundedCornerShape(14.dp)
private val AlbumCoverShape = RoundedCornerShape(10.dp)
private const val ALBUM_ROW_CONTENT_TYPE = 0
private const val ALBUM_PREFETCH_COUNT = 20

@Composable
fun AlbumDrawerContent(
    albums: List<AlbumItem>,
    currentAlbumBucketId: String?,
    isLoading: Boolean,
    onSelectAlbum: (AlbumItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { context.imageLoader }
    val listState = rememberLazyListState()

    // Warm the top album covers into GPU RAM as soon as the album list arrives
    LaunchedEffect(albums) {
        if (albums.isEmpty()) return@LaunchedEffect
        val initialUris = ArrayList<String>(minOf(albums.size, ALBUM_PREFETCH_COUNT))
        val end = minOf(albums.size, ALBUM_PREFETCH_COUNT)
        for (i in 0 until end) {
            albums[i].coverUri?.let { initialUris.add(it) }
        }
        if (initialUris.isNotEmpty()) {
            prefetchThumbnailsIfMissing(context, imageLoader, initialUris)
        }
    }

    // Look-ahead prefetch as the user scrolls through long album lists
    LaunchedEffect(listState, albums) {
        if (albums.size <= ALBUM_PREFETCH_COUNT) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val start = (lastVisible + 1).coerceAtLeast(0)
                val end = (lastVisible + 16).coerceAtMost(albums.lastIndex)
                if (start <= end) {
                    val uris = ArrayList<String>(end - start + 1)
                    for (i in start..end) {
                        albums[i].coverUri?.let { uris.add(it) }
                    }
                    if (uris.isNotEmpty()) {
                        prefetchThumbnailsIfMissing(context, imageLoader, uris)
                    }
                }
            }
    }

    ModalDrawerSheet(
        modifier = modifier
            .width(308.dp)
            .fillMaxHeight(),
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerTonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            // Drawer header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            ) {
                Text(
                    text = "相册",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "本地照片 · 仅修改文件名",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isLoading && albums.isEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(
                    items = albums,
                    key = { it.bucketId ?: "__all_photos__" },
                    contentType = { ALBUM_ROW_CONTENT_TYPE },
                ) { album ->
                    val isCurrent = album.bucketId == currentAlbumBucketId
                    AlbumDrawerRow(
                        album = album,
                        isSelected = isCurrent,
                        onSelectAlbum = onSelectAlbum,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumDrawerRow(
    album: AlbumItem,
    isSelected: Boolean,
    onSelectAlbum: (AlbumItem) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow
    val titleColor = if (isSelected) colors.onPrimaryContainer else colors.onSurface
    val subtitleColor = if (isSelected) {
        colors.onPrimaryContainer.copy(alpha = 0.78f)
    } else {
        colors.onSurfaceVariant
    }

    val context = LocalContext.current
    val coverRequest = remember(album.coverUri) {
        album.coverUri?.let { uri -> buildThumbnailImageRequest(context, uri) }
    }

    // Lightweight Row instead of Material Surface avoids per-row CompositionLocal / elevation overhead
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = isSelected }
            .clip(AlbumRowShape)
            .background(containerColor)
            .clickable { onSelectAlbum(album) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Album cover thumbnail (shares GPU RAM + F2FS disk cache with photo grid)
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(AlbumCoverShape)
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (coverRequest != null) {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            } else {
                Icon(
                    imageVector = AppIcons.PhotoLibrary,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                style = if (isSelected) {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.titleSmall
                },
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${album.photoCount} 张",
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
            )
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "当前相册",
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
