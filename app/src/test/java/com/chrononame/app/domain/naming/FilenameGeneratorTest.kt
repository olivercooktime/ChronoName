package com.chrononame.app.domain.naming

import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.OriginalTimeSource
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenamePlanStatus
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class FilenameGeneratorTest {

    private fun samplePhoto(
        id: Long,
        displayName: String,
        relativePath: String = "DCIM/Camera/",
    ): PhotoItem = PhotoItem(
        id = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = displayName,
        relativePath = relativePath,
        bucketId = "b1",
        bucketName = "Camera",
        mimeType = "image/jpeg",
        sizeBytes = 2_000_000L,
        width = 4096,
        height = 3072,
        dateAddedSeconds = 1_796_000_000L,
        mediaStoreDateTakenMillis = 1_795_000_000_000L,
    )

    @Test
    fun validateConfig_acceptsValidAndRejectsIllegalCharacters() {
        val valid = FilenameGenerator.validateConfig(
            NamingConfig(datePattern = "yyyy-MM-dd_HH-mm-ss", prefix = "XM14_", suffix = "_edit"),
        )
        assertTrue(valid.isValid)
        assertEquals("XM14_2026-11-28_18-42-05_edit.jpg", valid.sampleFilename)

        val colonDate = FilenameGenerator.validateConfig(
            NamingConfig(datePattern = "yyyy:MM:dd HH:mm:ss", prefix = "", suffix = ""),
        )
        assertFalse(colonDate.isValid)

        val slashPrefix = FilenameGenerator.validateConfig(
            NamingConfig(datePattern = "yyyyMMdd_HHmmss", prefix = "bad/prefix", suffix = ""),
        )
        assertFalse(slashPrefix.isValid)
    }

    @Test
    fun buildPlan_preservesOriginalExtensionCase() {
        val heicPhoto = samplePhoto(1L, "retouch_export_01.HEIC")
        val time = LocalDateTime.of(2026, 11, 28, 18, 42, 5)

        val plan = FilenameGenerator.buildPlan(
            photos = listOf(heicPhoto),
            timeResults = mapOf(
                1L to OriginalTimeResult.Found(time, OriginalTimeSource.EXIF_DATETIME_ORIGINAL),
            ),
            config = NamingConfig(datePattern = "yyyyMMdd_HHmmss", prefix = "IMG_", suffix = ""),
            saveMode = SaveMode.RENAME_ORIGINAL,
            existingFilesByDir = mapOf("dcim/camera" to setOf("retouch_export_01.heic")),
        )

        assertEquals(1, plan.size)
        assertTrue(plan[0].isExecutable)
        assertEquals("IMG_20261128_184205.HEIC", plan[0].proposedName)
    }

    @Test
    fun buildPlan_skipsMissingOriginalTimeWithoutFallbackToModifiedTime() {
        val noExifPhoto = samplePhoto(1L, "snapseed_01.jpg")

        val plan = FilenameGenerator.buildPlan(
            photos = listOf(noExifPhoto),
            timeResults = mapOf(1L to OriginalTimeResult.Missing()),
            config = NamingConfig(),
            saveMode = SaveMode.RENAME_ORIGINAL,
            existingFilesByDir = emptyMap(),
        )

        val status = plan.single().status as RenamePlanStatus.Skipped
        assertEquals(SkipReason.MISSING_ORIGINAL_TIME, status.reason)
        assertFalse(plan.single().isExecutable)
    }

    @Test
    fun buildPlan_skipsCaseInsensitiveExistingCollisionInSameDirectoryOnly() {
        val photoSameDir = samplePhoto(1L, "edit_1.jpg", "DCIM/Camera/")
        val photoOtherDir = samplePhoto(2L, "edit_2.jpg", "Pictures/Lightroom/")
        val time = LocalDateTime.of(2026, 11, 28, 18, 42, 5)

        val plan = FilenameGenerator.buildPlan(
            photos = listOf(photoSameDir, photoOtherDir),
            timeResults = mapOf(
                1L to OriginalTimeResult.Found(time, OriginalTimeSource.EXIF_DATETIME_ORIGINAL),
                2L to OriginalTimeResult.Found(time, OriginalTimeSource.EXIF_DATETIME_ORIGINAL),
            ),
            config = NamingConfig(datePattern = "yyyyMMdd_HHmmss", prefix = "IMG_", suffix = ""),
            saveMode = SaveMode.RENAME_ORIGINAL,
            existingFilesByDir = mapOf(
                "dcim/camera" to setOf("img_20261128_184205.jpg", "edit_1.jpg"),
                "pictures/lightroom" to setOf("edit_2.jpg"),
            ),
        )

        val firstStatus = plan[0].status as RenamePlanStatus.Skipped
        assertEquals(SkipReason.TARGET_ALREADY_EXISTS, firstStatus.reason)
        assertEquals(RenamePlanStatus.Ready, plan[1].status)
    }

    @Test
    fun buildPlan_skipsAllBatchCollisionsDeterministically() {
        val p1 = samplePhoto(1L, "color_edit.jpg", "Pictures/Lightroom/")
        val p2 = samplePhoto(2L, "bw_edit.jpg", "Pictures/Lightroom/")
        val sameSecond = LocalDateTime.of(2026, 11, 28, 18, 42, 5)

        val plan = FilenameGenerator.buildPlan(
            photos = listOf(p1, p2),
            timeResults = mapOf(
                1L to OriginalTimeResult.Found(sameSecond, OriginalTimeSource.EXIF_DATETIME_ORIGINAL),
                2L to OriginalTimeResult.Found(sameSecond, OriginalTimeSource.EXIF_DATETIME_ORIGINAL),
            ),
            config = NamingConfig(datePattern = "yyyyMMdd_HHmmss", prefix = "IMG_", suffix = ""),
            saveMode = SaveMode.RENAME_ORIGINAL,
            existingFilesByDir = mapOf("pictures/lightroom" to setOf("color_edit.jpg", "bw_edit.jpg")),
        )

        assertTrue(plan.all { (it.status as? RenamePlanStatus.Skipped)?.reason == SkipReason.DUPLICATE_IN_BATCH })
    }

    @Test
    fun buildPlan_unchangedNameSkippedAsUnchangedInRenameModeAndExistsInCopyMode() {
        val photo = samplePhoto(1L, "IMG_20261128_184205.jpg")
        val time = LocalDateTime.of(2026, 11, 28, 18, 42, 5)
        val times = mapOf(1L to OriginalTimeResult.Found(time, OriginalTimeSource.EXIF_DATETIME_ORIGINAL))

        val renamePlan = FilenameGenerator.buildPlan(
            photos = listOf(photo),
            timeResults = times,
            config = NamingConfig(),
            saveMode = SaveMode.RENAME_ORIGINAL,
            existingFilesByDir = mapOf("dcim/camera" to setOf("img_20261128_184205.jpg")),
        )
        assertEquals(
            SkipReason.UNCHANGED_NAME,
            (renamePlan.single().status as RenamePlanStatus.Skipped).reason,
        )

        val copyPlan = FilenameGenerator.buildPlan(
            photos = listOf(photo),
            timeResults = times,
            config = NamingConfig(),
            saveMode = SaveMode.SAVE_COPY,
            existingFilesByDir = mapOf("dcim/camera" to setOf("img_20261128_184205.jpg")),
        )
        assertEquals(
            SkipReason.TARGET_ALREADY_EXISTS,
            (copyPlan.single().status as RenamePlanStatus.Skipped).reason,
        )
    }
}
