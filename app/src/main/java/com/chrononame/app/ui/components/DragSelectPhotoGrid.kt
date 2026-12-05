package com.chrononame.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.NamingDefaults
import com.chrononame.app.domain.model.PhotoItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private sealed interface GalleryGridEntry {
    val gridKey: String

    data class DateHeader(
        val date: LocalDate,
        val photoIds: List<Long>,
    ) : GalleryGridEntry {
        override val gridKey: String = "header_$date"
    }

    data class PhotoTile(
        val photo: PhotoItem,
        val photoIndex: Int,
    ) : GalleryGridEntry {
        override val gridKey: String = "photo_${photo.id}"
    }
}

/**
 * Photo gallery grid with:
 * - Hard maximum of 5 columns per row ("每行最多 5 张")
 * - Incremental pagination trigger when approaching bottom
 * - RECENT continuous grid or BY_DATE grouped grid with one-tap select-all-for-day
 * - Tap for full-screen preview; long-press to enter multi-select + smooth drag-to-select with edge auto-scroll
 */
@Composable
fun DragSelectPhotoGrid(
    photos: List<PhotoItem>,
    browseMode: BrowseMode,
    columns: Int,
    isSelectionMode: Boolean,
    selectedPhotoIds: Set<Long>,
    isLoadingMore: Boolean,
    hasMorePhotos: Boolean,
    contentBottomPadding: androidx.compose.ui.unit.Dp,
    onPhotoTap: (photoIndex: Int, photoId: Long) -> Unit,
    onApplyDragSelection: (Set<Long>) -> Unit,
    onToggleDaySelection: (List<Long>) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val safeColumns = columns.coerceIn(NamingDefaults.MIN_GRID_COLUMNS, NamingDefaults.MAX_GRID_COLUMNS)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val entries: List<GalleryGridEntry> = remember(photos, browseMode) {
        buildGridEntries(photos, browseMode)
    }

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

    // Trigger incremental pagination when nearing the end of loaded photos
    val shouldLoadMore by remember(hasMorePhotos, isLoadingMore, entries.size) {
        derivedStateOf {
            if (!hasMorePhotos || isLoadingMore || entries.isEmpty()) return@derivedStateOf false
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= entries.size - 24
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    val edgeZonePx = with(density) { 72.dp.toPx() }
    val maxAutoScrollStepPx = with(density) { 18.dp.toPx() }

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
                    val hitItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { itemInfo ->
                        val left = itemInfo.offset.x.toFloat()
                        val top = itemInfo.offset.y.toFloat()
                        val right = left + itemInfo.size.width
                        val bottom = top + itemInfo.size.height
                        x in left..right && y in top..bottom
                    } ?: return null

                    val entry = latestEntries.getOrNull(hitItem.index)
                    return (entry as? GalleryGridEntry.PhotoTile)?.photoIndex
                }

                fun updateRangeSelection(currentIndex: Int) {
                    val anchor = anchorPhotoIndex ?: return
                    if (lastAppliedIndex == currentIndex) return
                    lastAppliedIndex = currentIndex

                    val start = minOf(anchor, currentIndex).coerceAtLeast(0)
                    val end = maxOf(anchor, currentIndex).coerceAtMost(latestPhotos.lastIndex)
                    val rangeIds = buildSet(end - start + 1) {
                        for (idx in start..end) {
                            add(latestPhotos[idx].id)
                        }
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
                    is GalleryGridEntry.DateHeader -> "date_header"
                    is GalleryGridEntry.PhotoTile -> "photo_tile"
                }
            },
        ) { _, entry ->
            when (entry) {
                is GalleryGridEntry.DateHeader -> {
                    val selectedInDay = entry.photoIds.count { it in selectedPhotoIds }
                    DateGroupHeader(
                        date = entry.date,
                        totalInDay = entry.photoIds.size,
                        selectedInDay = selectedInDay,
                        onToggleSelectDay = { onToggleDaySelection(entry.photoIds) },
                    )
                }

                is GalleryGridEntry.PhotoTile -> {
                    val isSelected = entry.photo.id in selectedPhotoIds
                    PhotoGridCell(
                        photo = entry.photo,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onClick = { onPhotoTap(entry.photoIndex, entry.photo.id) },
                    )
                }
            }
        }

        if (isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "loading_more_footer") {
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
    date: LocalDate,
    totalInDay: Int,
    selectedInDay: Int,
    onToggleSelectDay: () -> Unit,
) {
    val allSelected = totalInDay > 0 && selectedInDay == totalInDay
    val partiallySelected = selectedInDay > 0 && selectedInDay < totalInDay

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatGalleryDayHeader(date),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$totalInDay 张",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.weight(1f))

        // One-tap select/deselect entire day
        Surface(
            color = if (allSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (allSelected || partiallySelected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onToggleSelectDay),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                allSelected || partiallySelected -> MaterialTheme.colorScheme.primary
                                else -> Color.Transparent
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        allSelected -> Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )

                        partiallySelected -> Icon(
                            imageVector = AppIcons.Remove,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )

                        else -> Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.size(14.dp),
                            content = {},
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (allSelected) "已选当天" else "选当天",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (allSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun PhotoGridCell(
    photo: PhotoItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 0.87f else 1f,
        label = "tile_scale",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isSelected) 10.dp else 2.dp,
        label = "tile_corner",
    )

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(photo.contentUri)
                .size(280)
                .crossfade(false)
                .build(),
            contentDescription = photo.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(cornerRadius)),
        )

        // Subtle selection badge only when in selection mode or selected
        if (isSelectionMode || isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Black.copy(alpha = 0.35f)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选中",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.9f)),
                        modifier = Modifier.size(18.dp),
                        content = {},
                    )
                }
            }
        }
    }
}

private fun buildGridEntries(
    photos: List<PhotoItem>,
    browseMode: BrowseMode,
): List<GalleryGridEntry> {
    if (photos.isEmpty()) return emptyList()

    if (browseMode == BrowseMode.RECENT) {
        return photos.mapIndexed { idx, photo ->
            GalleryGridEntry.PhotoTile(photo = photo, photoIndex = idx)
        }
    }

    // Group contiguous / matching local calendar days cleanly while preserving original photoIndex
    val grouped = LinkedHashMap<LocalDate, MutableList<Pair<Int, PhotoItem>>>()
    photos.forEachIndexed { idx, photo ->
        val day = photo.galleryDisplayDate()
        grouped.getOrPut(day) { mutableListOf() }.add(idx to photo)
    }

    val entries = ArrayList<GalleryGridEntry>(photos.size + grouped.size)
    for ((date, dayItems) in grouped) {
        entries.add(
            GalleryGridEntry.DateHeader(
                date = date,
                photoIds = dayItems.map { it.second.id },
            ),
        )
        for ((idx, photo) in dayItems) {
            entries.add(GalleryGridEntry.PhotoTile(photo = photo, photoIndex = idx))
        }
    }
    return entries
}

private fun formatGalleryDayHeader(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "今天 · ${date.format(DateTimeFormatter.ofPattern("M月d日", Locale.CHINA))}"
        today.minusDays(1) -> "昨天 · ${date.format(DateTimeFormatter.ofPattern("M月d日", Locale.CHINA))}"
        else -> {
            val pattern = if (date.year == today.year) "M月d日 EEEE" else "yyyy年M月d日"
            date.format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA))
        }
    }
}
