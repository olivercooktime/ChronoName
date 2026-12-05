package com.chrononame.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import com.chrononame.app.ui.components.AppIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.ui.theme.FilenameTextStyle
import java.time.format.DateTimeFormatter
import java.util.Locale

private val VIEWER_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
private const val VIEWER_MAX_DECODE_PX = 2400

@Composable
fun FullScreenViewerScreen(
    photos: List<PhotoItem>,
    initialIndex: Int,
    selectedPhotoIds: Set<Long>,
    timeCache: Map<Long, OriginalTimeResult>,
    onInspectPhotoTime: (PhotoItem) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onLoadMore: () -> Unit,
    onBack: () -> Unit,
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { photos.size })
    var showOverlay by remember { mutableStateOf(true) }

    val currentPhoto = photos.getOrNull(pagerState.currentPage) ?: photos.first()
    val isCurrentSelected = currentPhoto.id in selectedPhotoIds

    // Lazily read embedded original EXIF time for the currently visible photo & trigger pagination near end
    LaunchedEffect(pagerState.currentPage, photos.size) {
        photos.getOrNull(pagerState.currentPage)?.let { photo ->
            onInspectPhotoTime(photo)
        }
        if (pagerState.currentPage >= photos.size - 8) {
            onLoadMore()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0C)),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            key = { page -> photos[page].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val photo = photos[page]
            val context = LocalContext.current
            val imageRequest = remember(photo.contentUri) {
                ImageRequest.Builder(context)
                    .data(photo.contentUri)
                    .size(VIEWER_MAX_DECODE_PX)
                    .precision(Precision.INEXACT)
                    .allowHardware(true)
                    .allowRgb565(true)
                    .crossfade(false)
                    .build()
            }
            var scale by remember(photo.id) { mutableFloatStateOf(1f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(photo.id) {
                        detectTapGestures(
                            onTap = { showOverlay = !showOverlay },
                            onDoubleTap = {
                                scale = if (scale > 1.05f) 1f else 2.25f
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
        }

        // Top translucent gradient bar
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                    )
                }

                Text(
                    text = "${pagerState.currentPage + 1} / ${photos.size}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.weight(1f),
                )

                // Quick selection pill from preview
                Surface(
                    color = if (isCurrentSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.White.copy(alpha = 0.16f)
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onToggleSelect(currentPhoto.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isCurrentSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = if (isCurrentSelected) "已选中" else "选中此图",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCurrentSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White
                            },
                        )
                    }
                }
            }
        }

        // Bottom translucent metadata bar
        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = currentPhoto.displayName,
                    style = FilenameTextStyle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                val timeResult = timeCache[currentPhoto.id]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when (timeResult) {
                        null -> {
                            Icon(
                                imageVector = AppIcons.Schedule,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "正在读取原始拍摄时间…",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }

                        is OriginalTimeResult.Found -> {
                            val formatted = remember(timeResult.capturedAt) {
                                timeResult.capturedAt.format(VIEWER_TIME_FORMATTER)
                            }
                            Icon(
                                imageVector = AppIcons.Schedule,
                                contentDescription = null,
                                tint = Color(0xFFEC9B5E),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "${timeResult.source.displayLabel}：$formatted",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                            )
                        }

                        is OriginalTimeResult.Missing,
                        is OriginalTimeResult.ReadError,
                        -> {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = Color(0xFFEAB958),
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "缺少原始拍摄时间（重命名时将自动跳过）",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFBE5B4),
                            )
                        }
                    }
                }

                if (currentPhoto.width > 0 && currentPhoto.height > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${currentPhoto.width} × ${currentPhoto.height} · ${currentPhoto.relativePath.ifBlank { currentPhoto.bucketName }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.58f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
