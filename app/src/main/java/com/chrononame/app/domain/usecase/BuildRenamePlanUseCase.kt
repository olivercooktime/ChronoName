package com.chrononame.app.domain.usecase

import com.chrononame.app.data.media.PhotoRepository
import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.naming.FilenameGenerator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Inspects selected photos' embedded original capture timestamps and directory contents
 * to produce a complete preview plan before any file operation occurs.
 */
class BuildRenamePlanUseCase(
    private val photoRepository: PhotoRepository,
) {
    suspend operator fun invoke(
        selectedPhotos: List<PhotoItem>,
        namingConfig: NamingConfig,
        saveMode: SaveMode,
    ): List<RenamePlanItem> = coroutineScope {
        if (selectedPhotos.isEmpty()) return@coroutineScope emptyList()

        // Limit concurrent InputStream / ExifInterface handles to stay gentle on memory & FDs.
        val ioSemaphore = Semaphore(permits = 6)

        val relativePaths = selectedPhotos.map { it.relativePath }.toSet()
        val existingByDirDeferred = async {
            photoRepository.queryExistingFilenamesByDirectory(relativePaths)
        }

        val timeResultPairs = selectedPhotos.map { photo ->
            async {
                ioSemaphore.withPermit {
                    photo.id to photoRepository.readOriginalCaptureTime(photo)
                }
            }
        }.awaitAll()

        val timeMap: Map<Long, OriginalTimeResult> = timeResultPairs.toMap()
        val existingByDir = existingByDirDeferred.await()

        FilenameGenerator.buildPlan(
            photos = selectedPhotos,
            timeResults = timeMap,
            config = namingConfig,
            saveMode = saveMode,
            existingFilesByDir = existingByDir,
        )
    }
}
