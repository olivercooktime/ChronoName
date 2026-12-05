package com.chrononame.app.domain.usecase

import com.chrononame.app.data.media.PhotoRepository
import com.chrononame.app.data.media.SingleFileOperationResult
import com.chrononame.app.domain.model.AlbumItem
import com.chrononame.app.domain.model.BrowseMode
import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.OriginalTimeSource
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenamePlanStatus
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.SkipReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class BuildRenamePlanUseCaseTest {

    private fun photo(id: Long, name: String, dir: String = "DCIM/Camera/") = PhotoItem(
        id = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = name,
        relativePath = dir,
        bucketId = "camera",
        bucketName = "Camera",
        mimeType = "image/jpeg",
        sizeBytes = 4096L,
        width = 4096,
        height = 3072,
        dateAddedSeconds = 1_796_000_000L,
        mediaStoreDateTakenMillis = 1_795_000_000_000L,
    )

    @Test
    fun invoke_combinesExifReadAndDirectoryCollisionCheckIntoPlan() = runTest {
        val capturedAt = LocalDateTime.of(2026, 11, 28, 19, 15, 30)
        val fakeRepo = object : PhotoRepository {
            override suspend fun loadPhotosPage(
                bucketId: String?,
                browseMode: BrowseMode,
                offset: Int,
                limit: Int,
            ): List<PhotoItem> = emptyList()

            override suspend fun loadAlbums(): List<AlbumItem> = emptyList()

            override suspend fun readOriginalCaptureTime(photo: PhotoItem): OriginalTimeResult =
                when (photo.id) {
                    1L -> OriginalTimeResult.Found(capturedAt, OriginalTimeSource.EXIF_DATETIME_ORIGINAL)
                    2L -> OriginalTimeResult.Missing()
                    else -> OriginalTimeResult.ReadError("流读取异常")
                }

            override suspend fun queryExistingFilenamesByDirectory(
                relativePaths: Set<String>,
            ): Map<String, Set<String>> = mapOf(
                "dcim/camera" to setOf("lr_export_1.jpg", "no_exif.jpg", "corrupt.jpg"),
            )

            override suspend fun renameOriginalPhoto(
                photo: PhotoItem,
                targetFileName: String,
            ): SingleFileOperationResult = SingleFileOperationResult.Succeeded(targetFileName)

            override suspend fun savePhotoCopy(
                photo: PhotoItem,
                targetFileName: String,
            ): SingleFileOperationResult = SingleFileOperationResult.Succeeded(targetFileName)
        }

        val useCase = BuildRenamePlanUseCase(fakeRepo)
        val plan = useCase(
            selectedPhotos = listOf(
                photo(1L, "lr_export_1.jpg"),
                photo(2L, "no_exif.jpg"),
                photo(3L, "corrupt.jpg"),
            ),
            namingConfig = NamingConfig(datePattern = "yyyyMMdd_HHmmss", prefix = "XM14_", suffix = ""),
            saveMode = SaveMode.RENAME_ORIGINAL,
        )

        assertEquals(3, plan.size)
        assertTrue(plan[0].isExecutable)
        assertEquals("XM14_20261128_191530.jpg", plan[0].proposedName)
        assertEquals(
            SkipReason.MISSING_ORIGINAL_TIME,
            (plan[1].status as RenamePlanStatus.Skipped).reason,
        )
        assertEquals(
            SkipReason.READ_METADATA_FAILED,
            (plan[2].status as RenamePlanStatus.Skipped).reason,
        )
    }
}
