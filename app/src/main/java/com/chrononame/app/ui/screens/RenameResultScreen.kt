package com.chrononame.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import com.chrononame.app.ui.components.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.chrononame.app.data.media.buildThumbnailImageRequest
import com.chrononame.app.domain.model.ExecutionOutcome
import com.chrononame.app.domain.model.RenameExecutionReport
import com.chrononame.app.domain.model.RenameResultItem
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.ui.theme.FilenameTextStyle
import com.chrononame.app.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenameResultScreen(
    report: RenameExecutionReport,
    onDone: () -> Unit,
) {
    val semanticColors = LocalSemanticColors.current

    // Strictly prioritized order: FAILED first, SKIPPED second, SUCCEEDED last.
    val (failedItems, skippedItems, succeededItems) = remember(report) {
        Triple(
            report.orderedItems.filter { it.outcome == ExecutionOutcome.FAILED },
            report.orderedItems.filter { it.outcome == ExecutionOutcome.SKIPPED },
            report.orderedItems.filter { it.outcome == ExecutionOutcome.SUCCEEDED },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Text(
                        text = "处理结果",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onDone,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(50.dp),
                ) {
                    Text(
                        text = "完成并返回照片墙",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary_card") {
                ResultSummaryCard(
                    report = report,
                    failedColor = semanticColors.failed,
                    skippedColor = semanticColors.warning,
                    succeededColor = semanticColors.success,
                )
            }

            if (failedItems.isNotEmpty()) {
                item(key = "section_failed") {
                    ResultSectionHeader(
                        title = "执行失败（${failedItems.size}）",
                        accentColor = semanticColors.failed,
                    )
                }
                items(
                    items = failedItems,
                    key = { "failed_${it.photo.id}" },
                ) { item ->
                    ResultItemCard(item = item)
                }
            }

            if (skippedItems.isNotEmpty()) {
                item(key = "section_skipped") {
                    ResultSectionHeader(
                        title = "已跳过（${skippedItems.size}）",
                        accentColor = semanticColors.warning,
                    )
                }
                items(
                    items = skippedItems,
                    key = { "skipped_${it.photo.id}" },
                ) { item ->
                    ResultItemCard(item = item)
                }
            }

            if (succeededItems.isNotEmpty()) {
                item(key = "section_succeeded") {
                    ResultSectionHeader(
                        title = if (report.saveMode == SaveMode.RENAME_ORIGINAL) {
                            "重命名成功（${succeededItems.size}）"
                        } else {
                            "另存副本成功（${succeededItems.size}）"
                        },
                        accentColor = semanticColors.success,
                    )
                }
                items(
                    items = succeededItems,
                    key = { "succeeded_${it.photo.id}" },
                ) { item ->
                    ResultItemCard(item = item)
                }
            }
        }
    }
}

@Composable
private fun ResultSummaryCard(
    report: RenameExecutionReport,
    failedColor: Color,
    skippedColor: Color,
    succeededColor: Color,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                SummaryMetric(
                    count = report.failedCount,
                    label = "失败",
                    valueColor = if (report.failedCount > 0) failedColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                SummaryMetric(
                    count = report.skippedCount,
                    label = "跳过",
                    valueColor = if (report.skippedCount > 0) skippedColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                SummaryMetric(
                    count = report.succeededCount,
                    label = "成功",
                    valueColor = if (report.succeededCount > 0) succeededColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = when (report.saveMode) {
                    SaveMode.RENAME_ORIGINAL -> "仅更新文件名，未修改照片内容与拍摄时间"
                    SaveMode.SAVE_COPY -> "已在原目录无损另存副本，原文件完整保留"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun SummaryMetric(
    count: Int,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ResultSectionHeader(
    title: String,
    accentColor: Color,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = accentColor,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 2.dp),
    )
}

@Composable
private fun ResultItemCard(item: RenameResultItem) {
    val semanticColors = LocalSemanticColors.current

    val (badgeBg, badgeFg, icon) = when (item.outcome) {
        ExecutionOutcome.FAILED -> Triple(
            semanticColors.failedContainer,
            semanticColors.onFailedContainer,
            AppIcons.ErrorOutline,
        )

        ExecutionOutcome.SKIPPED -> Triple(
            semanticColors.warningContainer,
            semanticColors.onWarningContainer,
            Icons.Rounded.Warning,
        )

        ExecutionOutcome.SUCCEEDED -> Triple(
            semanticColors.successContainer,
            semanticColors.onSuccessContainer,
            Icons.Rounded.CheckCircle,
        )
    }

    val iconTint = when (item.outcome) {
        ExecutionOutcome.FAILED -> semanticColors.failed
        ExecutionOutcome.SKIPPED -> semanticColors.warning
        ExecutionOutcome.SUCCEEDED -> semanticColors.success
    }

    val context = LocalContext.current
    val thumbnailRequest = remember(item.photo.contentUri) {
        buildThumbnailImageRequest(context, item.photo.contentUri)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AsyncImage(
                model = thumbnailRequest,
                contentDescription = item.originalName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = item.reasonLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeFg,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = item.originalName,
                    style = FilenameTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!item.targetName.isNullOrBlank() && item.outcome == ExecutionOutcome.SUCCEEDED) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = AppIcons.ArrowDown,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = item.targetName,
                            style = FilenameTextStyle.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (!item.targetName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "目标名：${item.targetName}",
                        style = FilenameTextStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.outcome != ExecutionOutcome.SUCCEEDED) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = item.detailMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
