package com.chrononame.app.domain.usecase

import com.chrononame.app.data.media.PhotoRepository
import com.chrononame.app.data.media.SingleFileOperationResult
import com.chrononame.app.domain.model.ExecutionOutcome
import com.chrononame.app.domain.model.RenameExecutionReport
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.RenamePlanStatus
import com.chrononame.app.domain.model.RenameResultItem
import com.chrononame.app.domain.model.SaveMode

/**
 * Executes a verified rename plan sequentially to avoid MediaStore write contention
 * and produces a report with failures and skipped items prioritized at the top.
 */
class ExecuteRenameUseCase(
    private val photoRepository: PhotoRepository,
) {
    suspend operator fun invoke(
        plan: List<RenamePlanItem>,
        saveMode: SaveMode,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> },
    ): RenameExecutionReport {
        val results = ArrayList<RenameResultItem>(plan.size)
        val total = plan.size

        plan.forEachIndexed { index, item ->
            val resultItem = when (val status = item.status) {
                is RenamePlanStatus.Skipped -> RenameResultItem(
                    photo = item.photo,
                    originalName = item.originalName,
                    targetName = item.proposedName,
                    outcome = ExecutionOutcome.SKIPPED,
                    reasonLabel = status.reason.shortLabel,
                    detailMessage = status.detail,
                )

                RenamePlanStatus.Ready -> {
                    val targetName = item.proposedName
                    if (targetName == null) {
                        RenameResultItem(
                            photo = item.photo,
                            originalName = item.originalName,
                            targetName = null,
                            outcome = ExecutionOutcome.FAILED,
                            reasonLabel = "目标文件名为空",
                            detailMessage = "无法生成有效的目标文件名",
                        )
                    } else {
                        val opResult = when (saveMode) {
                            SaveMode.RENAME_ORIGINAL -> photoRepository.renameOriginalPhoto(
                                photo = item.photo,
                                targetFileName = targetName,
                            )

                            SaveMode.SAVE_COPY -> photoRepository.savePhotoCopy(
                                photo = item.photo,
                                targetFileName = targetName,
                            )
                        }

                        when (opResult) {
                            is SingleFileOperationResult.Succeeded -> RenameResultItem(
                                photo = item.photo,
                                originalName = item.originalName,
                                targetName = opResult.finalDisplayName,
                                outcome = ExecutionOutcome.SUCCEEDED,
                                reasonLabel = if (saveMode == SaveMode.RENAME_ORIGINAL) "已重命名" else "已另存副本",
                                detailMessage = if (saveMode == SaveMode.RENAME_ORIGINAL) {
                                    "已按原始拍摄时间更新文件名"
                                } else {
                                    "已在原目录无损另存副本，原文件已保留"
                                },
                            )

                            is SingleFileOperationResult.Skipped -> RenameResultItem(
                                photo = item.photo,
                                originalName = item.originalName,
                                targetName = targetName,
                                outcome = ExecutionOutcome.SKIPPED,
                                reasonLabel = opResult.reason.shortLabel,
                                detailMessage = opResult.detail,
                            )

                            is SingleFileOperationResult.Failed -> RenameResultItem(
                                photo = item.photo,
                                originalName = item.originalName,
                                targetName = targetName,
                                outcome = ExecutionOutcome.FAILED,
                                reasonLabel = "执行失败",
                                detailMessage = opResult.detail,
                            )
                        }
                    }
                }
            }

            results.add(resultItem)
            onProgress(index + 1, total)
        }

        return RenameExecutionReport(
            saveMode = saveMode,
            items = results,
        )
    }
}
