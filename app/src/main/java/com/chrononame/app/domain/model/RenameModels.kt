package com.chrononame.app.domain.model

import androidx.compose.runtime.Immutable
import java.time.LocalDateTime

enum class SkipReason(val shortLabel: String, val explanation: String) {
    MISSING_ORIGINAL_TIME(
        shortLabel = "缺少拍摄时间",
        explanation = "照片内缺少原始拍摄时间（不使用修改时间代替）",
    ),
    READ_METADATA_FAILED(
        shortLabel = "无法读取元数据",
        explanation = "无法读取照片原始元数据，已跳过以保证安全",
    ),
    INVALID_FILENAME_RULE(
        shortLabel = "命名规则无效",
        explanation = "当前命名规则生成的目标文件名不合法，请在设置中调整",
    ),
    UNCHANGED_NAME(
        shortLabel = "文件名未变化",
        explanation = "原文件名已符合当前命名规则，无需重复修改",
    ),
    TARGET_ALREADY_EXISTS(
        shortLabel = "目标文件已存在",
        explanation = "同目录已存在同名文件，已跳过以防覆盖其他照片",
    ),
    DUPLICATE_IN_BATCH(
        shortLabel = "批内重名冲突",
        explanation = "与本次选中的其他照片生成了相同文件名，已跳过以防覆盖",
    ),
}

@Immutable
sealed interface RenamePlanStatus {
    data object Ready : RenamePlanStatus
    data class Skipped(val reason: SkipReason, val detail: String = reason.explanation) : RenamePlanStatus
}

@Immutable
data class RenamePlanItem(
    val photo: PhotoItem,
    val originalName: String,
    val proposedName: String?,
    val capturedAt: LocalDateTime?,
    val timeSource: OriginalTimeSource?,
    val status: RenamePlanStatus,
) {
    val isExecutable: Boolean get() = status is RenamePlanStatus.Ready && proposedName != null
}

enum class ExecutionOutcome(val sortPriority: Int) {
    /** Highest priority on result screen: failures shown first. */
    FAILED(0),

    /** Second priority on result screen: skipped items shown before successes. */
    SKIPPED(1),

    /** Lowest priority on result screen: successful items shown last. */
    SUCCEEDED(2),
}

@Immutable
data class RenameResultItem(
    val photo: PhotoItem,
    val originalName: String,
    val targetName: String?,
    val outcome: ExecutionOutcome,
    val reasonLabel: String,
    val detailMessage: String,
)

@Immutable
data class RenameExecutionReport(
    val saveMode: SaveMode,
    val items: List<RenameResultItem>,
) {
    /** Sorted strictly with FAILED first, then SKIPPED, then SUCCEEDED. */
    val orderedItems: List<RenameResultItem> = items.sortedBy { it.outcome.sortPriority }

    val failedCount: Int = items.count { it.outcome == ExecutionOutcome.FAILED }
    val skippedCount: Int = items.count { it.outcome == ExecutionOutcome.SKIPPED }
    val succeededCount: Int = items.count { it.outcome == ExecutionOutcome.SUCCEEDED }
    val totalCount: Int = items.size
}
