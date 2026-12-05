package com.chrononame.app.domain.usecase

import com.chrononame.app.data.media.PhotoRepository
import com.chrononame.app.data.media.SingleFileOperationResult
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.ExecutionOutcome
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.OriginalTimeSource
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.RenamePlanStatus
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.SkipReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ExecuteRenameUseCaseTest {

    private fun photo(id: Long, name: String) = PhotoItem(
        id = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = name,
        relativePath = "DCIM/Camera/",
        bucketId = "b1",
        bucketName = "Camera",
        mimeType = "image/jpeg",
        sizeBytes = 1024L,
        width = 1000,
        height = 1000,
        dateAddedSeconds = 1_796_000_000L,
        mediaStoreDateTakenMillis = null,
    )

    @Test
    fun execute_ordersFailedFirstThenSkippedThenSucceeded() = runTest {
        val fakeRepo = object : PhotoRepository {
            override suspend fun loadPhotosPage(
                bucketId: String?,
                browseMode: BrowseMode,
                offset: Int,
                limit: Int,
            ): List<PhotoItem> = emptyList()

            override suspend fun loadAlbums(): List<AlbumItem> = emptyList()

            override suspend fun readOriginalCaptureTime(photo: PhotoItem): OriginalTimeResult =
                OriginalTimeResult.Missing()

            override suspend fun queryExistingFilenamesByDirectory(relativePaths: Set<String>): Map<String, Set<String>> =
                emptyMap()

            override suspend fun renameOriginalPhoto(
                photo: PhotoItem,
                targetFileName: String,
            ): SingleFileOperationResult = when (photo.id) {
                1L -> SingleFileOperationResult.Succeeded(targetFileName)
                3L -> SingleFileOperationResult.Failed("系统拒绝写入")
                4L -> SingleFileOperationResult.Skipped(SkipReason.TARGET_ALREADY_EXISTS)
                else -> SingleFileOperationResult.Succeeded(targetFileName)
            }

            override suspend fun savePhotoCopy(
                photo: PhotoItem,
                targetFileName: String,
            ): SingleFileOperationResult = SingleFileOperationResult.Succeeded(targetFileName)
        }

        val captured = LocalDateTime.of(2026, 11, 28, 18, 42, 5)
        val plan = listOf(
            RenamePlanItem(
                photo = photo(1L, "ok.jpg"),
                originalName = "ok.jpg",
                proposedName = "IMG_20261128_184205.jpg",
                capturedAt = captured,
                timeSource = OriginalTimeSource.EXIF_DATETIME_ORIGINAL,
                status = RenamePlanStatus.Ready,
            ),
            RenamePlanItem(
                photo = photo(2L, "no_exif.jpg"),
                originalName = "no_exif.jpg",
                proposedName = null,
                capturedAt = null,
                timeSource = null,
                status = RenamePlanStatus.Skipped(SkipReason.MISSING_ORIGINAL_TIME),
            ),
            RenamePlanItem(
                photo = photo(3L, "fail.jpg"),
                originalName = "fail.jpg",
                proposedName = "IMG_20261128_184206.jpg",
                capturedAt = captured.plusSeconds(1),
                timeSource = OriginalTimeSource.EXIF_DATETIME_ORIGINAL,
                status = RenamePlanStatus.Ready,
            ),
            RenamePlanItem(
                photo = photo(4L, "late_collision.jpg"),
                originalName = "late_collision.jpg",
                proposedName = "IMG_20261128_184207.jpg",
                capturedAt = captured.plusSeconds(2),
                timeSource = OriginalTimeSource.EXIF_DATETIME_ORIGINAL,
                status = RenamePlanStatus.Ready,
            ),
        )

        val useCase = ExecuteRenameUseCase(fakeRepo)
        val report = useCase(plan, SaveMode.RENAME_ORIGINAL)

        assertEquals(1, report.failedCount)
        assertEquals(2, report.skippedCount)
        assertEquals(1, report.succeededCount)

        // Strictly: FAILED (id=3) -> SKIPPED (id=2, id=4) -> SUCCEEDED (id=1)
        val orderedOutcomes = report.orderedItems.map { it.outcome }
        assertEquals(
            listOf(
                ExecutionOutcome.FAILED,
                ExecutionOutcome.SKIPPED,
                ExecutionOutcome.SKIPPED,
                ExecutionOutcome.SUCCEEDED,
            ),
            orderedOutcomes,
        )
        assertEquals(3L, report.orderedItems[0].photo.id)
        assertEquals(1L, report.orderedItems[3].photo.id)
    }
}
