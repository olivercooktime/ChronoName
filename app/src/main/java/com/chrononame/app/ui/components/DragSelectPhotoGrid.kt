package com.chrononame.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import com.chrononame.app.data.media.buildThumbnailImageRequest
import com.chrononame.app.data.media.prefetchThumbnailsIfMissing
import com.chrononame.app.domain.model.NamingDefaults
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.ui.state.GalleryGridEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive

private val SelectedTileShape = RoundedCornerShape(10.dp)
private val DayPillShape = RoundedCornerShape(999.dp)
private val UnselectedBadgeScrim = Color.Black.copy(alpha = 0.35f)
private val UnselectedBadgeBorder = Color.White.copy(alpha = 0.9f)

private const val CONTENT_TYPE_DATE_HEADER = 0
private const val CONTENT_TYPE_PHOTO_TILE = 1
private const val PREFETCH_AHEAD_TILES = 36
private const val PREFETCH_BEHIND_TILES = 12
private const val LOAD_MORE_THRESHOLD_ENTRIES = 80

/**
 * High-framerate (120Hz) photo gallery grid with:
 * - Hard maximum of 5 columns per row ("每行最多 5 张")
 * - Precomputed grid entries (built off the main thread in ViewModel)
 * - Directional look-ahead thumbnail prefetching into GPU RAM cache
 * - Zero per-cell animation/clip overhead during normal browsing
 * - Tap for full-screen preview; long-press to enter multi-select + smooth drag-to-select with edge auto-scroll
 */
@Composable
fun DragSelectPhotoGrid(
    photos: List<PhotoItem>,
    entries: List<GalleryGridEntry>,
    columns: Int,
    isSelectionMode: Boolean,
    selectedPhotoIds: Set<Long>,
    isLoadingMore: Boolean,
    hasMorePhotos: Boolean,
    contentBottomPadding: Dp,
    onPhotoTap: (photoIndex: Int, photoId: Long) -> Unit,
    onApplyDragSelection: (Set<Long>) -> Unit,
    onToggleDaySelection: (List<Long>) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val safeColumns = columns.coerceIn(NamingDefaults.MIN_GRID_COLUMNS, NamingDefaults.MAX_GRID_COLUMNS)
    val context = LocalContext.current
    val imageLoader = remember(context) { context.imageLoader }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // Keep latest lambdas and state accessible inside long-lived pointerInput gesture detector
    val latestEntries by rememberUpdatedState(entries)
    val latestPhotos by rememberUpdatedState(photos)
    val latestSelectedIds by rememberUpdatedState(selectedPhotoIds)
    val latestIsSelectionMode by rememberUpdatedState(isSelectionMode)
    val latestOnApplyDragSelection by rememberUpdatedState(onApplyDragSelection)

    var autoScrollSpeedPx by remember { mutableFloatStateOf(0f) }

    // Smooth auto-scroll while user drags selection near top/bottom viewport edges
    LaunchedEffect(autoScrollSpeedPx) {
        if (autoScrollSpeedPx == 0f) return@LaunchedEffect
        while (isActive && autoScrollSpeedPx != 0f) {
            gridState.scrollBy(autoScrollSpeedPx)
            delay(16L)
        }
    }

    // Proactive directional thumbnail prefetch: warms GPU MemoryCache 8-10 rows ahead of scroll
    LaunchedEffect(gridState, entries, safeColumns) {
        if (entries.isEmpty()) return@LaunchedEffect
        var lastFirstIndex = 0
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                0 to minOf(entries.lastIndex, PREFETCH_AHEAD_TILES)
            } else {
                val first = visible.first().index
                val last = visible.last().index
                // Quantize by row to avoid redundant work within the same row
                (first / safeColumns) to (last / safeColumns)
            }
        }
            .distinctUntilChanged()
            .collect { (firstRow, lastRow) ->
                val firstVisible = firstRow * safeColumns
                val lastVisible = ((lastRow + 1) * safeColumns).coerceAtMost(entries.lastIndex)
                val scrollingDown = firstVisible >= lastFirstIndex
                lastFirstIndex = firstVisible

                val prefetchStart: Int
                val prefetchEnd: Int
                if (scrollingDown) {
                    prefetchStart = (lastVisible + 1).coerceAtLeast(0)
                    prefetchEnd = (lastVisible + PREFETCH_AHEAD_TILES).coerceAtMost(entries.lastIndex)
                } else {
                    prefetchStart = (firstVisible - PREFETCH_AHEAD_TILES).coerceAtLeast(0)
                    prefetchEnd = (firstVisible - 1).coerceAtMost(entries.lastIndex)
                }

                val urisToPrefetch = ArrayList<String>(PREFETCH_AHEAD_TILES + PREFETCH_BEHIND_TILES)
                if (prefetchStart <= prefetchEnd) {
                    for (i in prefetchStart..prefetchEnd) {
                        val tile = entries[i] as? GalleryGridEntry.PhotoTile ?: continue
                        urisToPrefetch.add(tile.photo.contentUri)
                    }
                }
                // Also warm a smaller buffer in the opposite direction for quick reversals
                val reverseStart: Int
                val reverseEnd: Int
                if (scrollingDown) {
                    reverseStart = (firstVisible - PREFETCH_BEHIND_TILES).coerceAtLeast(0)
                    reverseEnd = (firstVisible - 1).coerceAtMost(entries.lastIndex)
                } else {
                    reverseStart = (lastVisible + 1).coerceAtLeast(0)
                    reverseEnd = (lastVisible + PREFETCH_BEHIND_TILES).coerceAtMost(entries.lastIndex)
                }
                if (reverseStart <= reverseEnd) {
                    for (i in reverseStart..reverseEnd) {
                        val tile = entries[i] as? GalleryGridEntry.PhotoTile ?: continue
                        urisToPrefetch.add(tile.photo.contentUri)
                    }
                }

                if (urisToPrefetch.isNotEmpty()) {
                    prefetchThumbnailsIfMissing(context, imageLoader, urisToPrefetch)
                }
            }
    }

    // Trigger incremental pagination well before reaching the end of loaded photos
    val shouldLoadMore by remember(hasMorePhotos, isLoadingMore, entries.size) {
        derivedStateOf {
            if (!hasMorePhotos || isLoadingMore || entries.isEmpty()) return@derivedStateOf false
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= entries.size - LOAD_MORE_THRESHOLD_ENTRIES
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    val edgeZonePx = with(density) { 72.dp.toPx() }
    val maxAutoScrollStepPx = with(density) { 18.dp.toPx() }

    val hasAnySelection = selectedPhotoIds.isNotEmpty()

    LazyVerticalGrid(
        columns = GridCells.Fixed(safeColumns),
        state = gridState,
        contentPadding = PaddingValues(
            start = 2.dp,
            end = 2.dp,
            top = 4.dp,
            bottom = contentBottomPadding + 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxSize()
            .pointerInput(gridState) {
                var anchorPhotoIndex: Int? = null
                var targetSelectState = true
                var baseSelection: Set<Long> = emptySet()
                var lastAppliedIndex: Int? = null

                fun findPhotoIndexAt(x: Float, y: Float): Int? {
                    val visible = gridState.layoutInfo.visibleItemsInfo
                    for (i in visible.indices) {
                        val itemInfo = visible[i]
                        val left = itemInfo.offset.x.toFloat()
                        val top = itemInfo.offset.y.toFloat()
                        val right = left + itemInfo.size.width
                        val bottom = top + itemInfo.size.height
                        if (x in left..right && y in top..bottom) {
                            val entry = latestEntries.getOrNull(itemInfo.index)
                            return (entry as? GalleryGridEntry.PhotoTile)?.photoIndex
                        }
                    }
                    return null
                }

                fun updateRangeSelection(currentIndex: Int) {
                    val anchor = anchorPhotoIndex ?: return
                    if (lastAppliedIndex == currentIndex) return
                    lastAppliedIndex = currentIndex

                    val start = minOf(anchor, currentIndex).coerceAtLeast(0)
                    val end = maxOf(anchor, currentIndex).coerceAtMost(latestPhotos.lastIndex)
                    val rangeIds = HashSet<Long>(end - start + 1)
                    for (idx in start..end) {
                        rangeIds.add(latestPhotos[idx].id)
                    }

                    val updated = if (targetSelectState) {
                        baseSelection + rangeIds
                    } else {
                        baseSelection - rangeIds
                    }
                    latestOnApplyDragSelection(updated)
                }

                detectDragGesturesAfterLongPress(
                    onDragStart = { startOffset ->
                        val hitPhotoIndex = findPhotoIndexAt(startOffset.x, startOffset.y) ?: return@detectDragGesturesAfterLongPress
                        val hitPhoto = latestPhotos.getOrNull(hitPhotoIndex) ?: return@detectDragGesturesAfterLongPress

                        anchorPhotoIndex = hitPhotoIndex
                        baseSelection = latestSelectedIds
                        // If not yet in selection mode, always select; if already selecting, toggle from anchor state
                        targetSelectState = if (!latestIsSelectionMode) {
                            true
                        } else {
                            hitPhoto.id !in latestSelectedIds
                        }
                        lastAppliedIndex = null
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        updateRangeSelection(hitPhotoIndex)
                    },
                    onDrag = { change, _ ->
                        if (anchorPhotoIndex == null) return@detectDragGesturesAfterLongPress
                        change.consume()

                        val y = change.position.y
                        val viewportHeight = gridState.layoutInfo.viewportSize.height.toFloat()
                        autoScrollSpeedPx = when {
                            y < edgeZonePx -> {
                                val ratio = ((edgeZonePx - y) / edgeZonePx).coerceIn(0f, 1f)
                                -maxAutoScrollStepPx * ratio
                            }

                            y > viewportHeight - edgeZonePx -> {
                                val ratio = ((y - (viewportHeight - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                                maxAutoScrollStepPx * ratio
                            }

                            else -> 0f
                        }

                        val hitIndex = findPhotoIndexAt(change.position.x, y)
                        if (hitIndex != null) {
                            updateRangeSelection(hitIndex)
                        }
                    },
                    onDragEnd = {
                        anchorPhotoIndex = null
                        lastAppliedIndex = null
                        autoScrollSpeedPx = 0f
                    },
                    onDragCancel = {
                        anchorPhotoIndex = null
                        lastAppliedIndex = null
                        autoScrollSpeedPx = 0f
                    },
                )
            },
    ) {
        itemsIndexed(
            items = entries,
            key = { _, entry -> entry.gridKey },
            span = { _, entry ->
                when (entry) {
                    is GalleryGridEntry.DateHeader -> GridItemSpan(maxLineSpan)
                    is GalleryGridEntry.PhotoTile -> GridItemSpan(1)
                }
            },
            contentType = { _, entry ->
                when (entry) {
                    is GalleryGridEntry.DateHeader -> CONTENT_TYPE_DATE_HEADER
                    is GalleryGridEntry.PhotoTile -> CONTENT_TYPE_PHOTO_TILE
                }
            },
        ) { _, entry ->
            when (entry) {
                is GalleryGridEntry.DateHeader -> {
                    val selectedInDay = if (!hasAnySelection) {
                        0
                    } else {
                        var count = 0
                        val ids = entry.photoIds
                        for (i in ids.indices) {
                            if (ids[i] in selectedPhotoIds) count++
                        }
                        count
                    }
                    DateGroupHeader(
                        title = entry.formattedTitle,
                        totalInDay = entry.photoIds.size,
                        selectedInDay = selectedInDay,
                        dayPhotoIds = entry.photoIds,
                        onToggleDaySelection = onToggleDaySelection,
                    )
                }

                is GalleryGridEntry.PhotoTile -> {
                    val photoId = entry.photo.id
                    val isSelected = hasAnySelection && photoId in selectedPhotoIds
                    PhotoGridCell(
                        photoId = photoId,
                        contentUri = entry.photo.contentUri,
                        photoIndex = entry.photoIndex,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onPhotoTap = onPhotoTap,
                    )
                }
            }
        }

        if (isLoadingMore) {
            item(
                span = { GridItemSpan(maxLineSpan) },
                key = "loading_more_footer",
                contentType = "loading_footer",
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DateGroupHeader(
    title: String,
    totalInDay: Int,
    selectedInDay: Int,
    dayPhotoIds: List<Long>,
    onToggleDaySelection: (List<Long>) -> Unit,
) {
    val allSelected = totalInDay > 0 && selectedInDay == totalInDay
    val partiallySelected = selectedInDay > 0 && selectedInDay < totalInDay
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$totalInDay 张",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.weight(1f))

        // Lightweight one-tap select/deselect entire day pill (avoids nested Material Surface overhead)
        val pillBg = if (allSelected) colors.primaryContainer else colors.surfaceContainerLow
        val pillBorder = if (allSelected || partiallySelected) {
            colors.primary.copy(alpha = 0.6f)
        } else {
            colors.outlineVariant
        }

        Row(
            modifier = Modifier
                .clip(DayPillShape)
                .background(pillBg)
                .border(width = 1.dp, color = pillBorder, shape = DayPillShape)
                .clickable { onToggleDaySelection(dayPhotoIds) }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (allSelected || partiallySelected) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(colors.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (allSelected) Icons.Rounded.Check else AppIcons.Remove,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .border(1.5.dp, colors.onSurfaceVariant, CircleShape),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (allSelected) "已选当天" else "选当天",
                style = MaterialTheme.typography.labelMedium,
                color = if (allSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PhotoGridCell(
    photoId: Long,
    contentUri: String,
    photoIndex: Int,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onPhotoTap: (photoIndex: Int, photoId: Long) -> Unit,
) {
    val context = LocalContext.current
    val request = remember(contentUri) {
        buildThumbnailImageRequest(context, contentUri)
    }

    val tileBackground = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(tileBackground)
            .clickable { onPhotoTap(photoIndex, photoId) },
    ) {
        // Zero clip / graphicsLayer / animation overhead during normal scrolling;
        // inset + rounded clip applied exclusively when a tile is selected.
        val imageModifier = if (isSelected) {
            Modifier
                .fillMaxSize()
                .padding(5.dp)
                .clip(SelectedTileShape)
        } else {
            Modifier.fillMaxSize()
        }

        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = imageModifier,
        )

        // Selection badge composed strictly when in selection mode or selected
        if (isSelectionMode || isSelected) {
            val badgeBg = if (isSelected) MaterialTheme.colorScheme.primary else UnselectedBadgeScrim
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .background(badgeBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(1.5.dp, UnselectedBadgeBorder, CircleShape),
                    )
                }
            }
        }
    }
}
