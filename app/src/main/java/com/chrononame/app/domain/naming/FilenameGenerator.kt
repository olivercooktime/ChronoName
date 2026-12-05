package com.chrononame.app.domain.naming

import com.chrononame.app.domain.model.NamingConfig
import com.chrononame.app.domain.model.OriginalTimeResult
import com.chrononame.app.domain.model.PhotoItem
import com.chrononame.app.domain.model.RenamePlanItem
import com.chrononame.app.domain.model.RenamePlanStatus
import com.chrononame.app.domain.model.SaveMode
import com.chrononame.app.domain.model.SkipReason
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NamingValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val sampleFilename: String? = null,
)

/**
 * Pure filename generation, validation, and conflict-free batch planning logic.
 * Guarantees:
 * 1. Never uses file modification time when original capture time is missing.
 * 2. Never overwrites existing files or colliding batch outputs (skips with clear reason).
 * 3. Preserves original file extension untouched.
 */
object FilenameGenerator {

    private val FORBIDDEN_FILENAME_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\u0000')
    private const val MAX_BASE_NAME_LENGTH = 180

    val SAMPLE_CAPTURE_TIME: LocalDateTime = LocalDateTime.of(2026, 11, 28, 18, 42, 5, 340_000_000)

    fun validateConfig(
        config: NamingConfig,
        sampleExtension: String = ".jpg",
        sampleTime: LocalDateTime = SAMPLE_CAPTURE_TIME,
    ): NamingValidationResult {
        if (config.datePattern.isBlank()) {
            return NamingValidationResult(isValid = false, errorMessage = "日期格式不能为空")
        }
        if (hasIllegalFilenameChars(config.prefix)) {
            return NamingValidationResult(
                isValid = false,
                errorMessage = "前缀包含不支持的字符（/ \\ : * ? \" < > |）",
            )
        }
        if (hasIllegalFilenameChars(config.suffix)) {
            return NamingValidationResult(
                isValid = false,
                errorMessage = "后缀包含不支持的字符（/ \\ : * ? \" < > |）",
            )
        }

        val formatter = try {
            DateTimeFormatter.ofPattern(config.datePattern, Locale.US)
        } catch (_: IllegalArgumentException) {
            return NamingValidationResult(
                isValid = false,
                errorMessage = "日期格式语法无效，例如 yyyyMMdd_HHmmss",
            )
        }

        val formattedDate = try {
            sampleTime.format(formatter)
        } catch (_: Exception) {
            return NamingValidationResult(
                isValid = false,
                errorMessage = "日期格式包含当前时间不支持的字段（如时区符号）",
            )
        }

        if (formattedDate.isBlank()) {
            return NamingValidationResult(isValid = false, errorMessage = "日期格式不能输出空内容")
        }
        if (hasIllegalFilenameChars(formattedDate)) {
            return NamingValidationResult(
                isValid = false,
                errorMessage = "日期格式输出了文件名非法字符（请避免使用冒号 : 或斜杠 /）",
            )
        }

        val baseName = "${config.prefix}$formattedDate${config.suffix}".trim()
        if (baseName.isEmpty() || baseName == "." || baseName == "..") {
            return NamingValidationResult(isValid = false, errorMessage = "生成的文件名不能为空或纯点号")
        }
        if (baseName.length > MAX_BASE_NAME_LENGTH) {
            return NamingValidationResult(isValid = false, errorMessage = "生成的文件名过长")
        }

        return NamingValidationResult(
            isValid = true,
            sampleFilename = "$baseName$sampleExtension",
        )
    }

    fun generateFilename(
        originalDisplayName: String,
        capturedAt: LocalDateTime,
        config: NamingConfig,
    ): String? {
        val formatter = try {
            DateTimeFormatter.ofPattern(config.datePattern, Locale.US)
        } catch (_: Exception) {
            return null
        }

        val formattedDate = try {
            capturedAt.format(formatter)
        } catch (_: Exception) {
            return null
        }

        val baseName = "${config.prefix}$formattedDate${config.suffix}".trim()
        if (
            baseName.isEmpty() ||
            baseName == "." ||
            baseName == ".." ||
            baseName.length > MAX_BASE_NAME_LENGTH ||
            hasIllegalFilenameChars(baseName)
        ) {
            return null
        }

        val extension = extractExtension(originalDisplayName)
        return "$baseName$extension"
    }

    fun extractExtension(displayName: String): String {
        val lastDot = displayName.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == displayName.lastIndex) return ""
        return displayName.substring(lastDot)
    }

    fun normalizeRelativePath(relativePath: String): String {
        return relativePath.trim().replace('\\', '/').trimEnd('/').lowercase(Locale.ROOT)
    }

    fun hasIllegalFilenameChars(value: String): Boolean {
        return value.any { ch -> ch in FORBIDDEN_FILENAME_CHARS || ch.code < 32 }
    }

    /**
     * Builds a deterministic rename plan for a batch of selected photos.
     *
     * @param existingFilesByDir Map of [normalizeRelativePath] -> Set of lowercased filenames currently in that directory.
     */
    fun buildPlan(
        photos: List<PhotoItem>,
        timeResults: Map<Long, OriginalTimeResult>,
        config: NamingConfig,
        saveMode: SaveMode,
        existingFilesByDir: Map<String, Set<String>>,
    ): List<RenamePlanItem> {
        val configValidation = validateConfig(config)

        // Pass 1: resolve timestamps and candidate names
        data class Candidate(
            val photo: PhotoItem,
            val proposedName: String?,
            val capturedAt: LocalDateTime?,
            val timeSource: com.chrononame.app.domain.model.OriginalTimeSource?,
            val preliminarySkip: RenamePlanStatus.Skipped?,
        )

        val candidates = photos.map { photo ->
            if (!configValidation.isValid) {
                return@map Candidate(
                    photo = photo,
                    proposedName = null,
                    capturedAt = null,
                    timeSource = null,
                    preliminarySkip = RenamePlanStatus.Skipped(
                        reason = SkipReason.INVALID_FILENAME_RULE,
                        detail = configValidation.errorMessage ?: SkipReason.INVALID_FILENAME_RULE.explanation,
                    ),
                )
            }

            when (val timeResult = timeResults[photo.id] ?: OriginalTimeResult.Missing()) {
                is OriginalTimeResult.Missing -> Candidate(
                    photo = photo,
                    proposedName = null,
                    capturedAt = null,
                    timeSource = null,
                    preliminarySkip = RenamePlanStatus.Skipped(
                        reason = SkipReason.MISSING_ORIGINAL_TIME,
                        detail = SkipReason.MISSING_ORIGINAL_TIME.explanation,
                    ),
                )

                is OriginalTimeResult.ReadError -> Candidate(
                    photo = photo,
                    proposedName = null,
                    capturedAt = null,
                    timeSource = null,
                    preliminarySkip = RenamePlanStatus.Skipped(
                        reason = SkipReason.READ_METADATA_FAILED,
                        detail = timeResult.detail.ifBlank { SkipReason.READ_METADATA_FAILED.explanation },
                    ),
                )

                is OriginalTimeResult.Found -> {
                    val proposed = generateFilename(photo.displayName, timeResult.capturedAt, config)
                    if (proposed == null) {
                        Candidate(
                            photo = photo,
                            proposedName = null,
                            capturedAt = timeResult.capturedAt,
                            timeSource = timeResult.source,
                            preliminarySkip = RenamePlanStatus.Skipped(SkipReason.INVALID_FILENAME_RULE),
                        )
                    } else if (proposed.equals(photo.displayName, ignoreCase = true)) {
                        val skipReason = if (saveMode == SaveMode.RENAME_ORIGINAL) {
                            SkipReason.UNCHANGED_NAME
                        } else {
                            SkipReason.TARGET_ALREADY_EXISTS
                        }
                        Candidate(
                            photo = photo,
                            proposedName = proposed,
                            capturedAt = timeResult.capturedAt,
                            timeSource = timeResult.source,
                            preliminarySkip = RenamePlanStatus.Skipped(skipReason),
                        )
                    } else {
                        Candidate(
                            photo = photo,
                            proposedName = proposed,
                            capturedAt = timeResult.capturedAt,
                            timeSource = timeResult.source,
                            preliminarySkip = null,
                        )
                    }
                }
            }
        }

        // Pass 2: detect target collisions within the same batch & same directory (case-insensitive)
        // Deterministic & safe: if >= 2 photos in the same directory resolve to the exact same target name,
        // skip all colliding photos rather than arbitrarily overwriting or racing.
        val targetFrequency = mutableMapOf<Pair<String, String>, Int>()
        for (candidate in candidates) {
            if (candidate.preliminarySkip != null || candidate.proposedName == null) continue
            val key = normalizeRelativePath(candidate.photo.relativePath) to
                candidate.proposedName.lowercase(Locale.ROOT)
            targetFrequency[key] = (targetFrequency[key] ?: 0) + 1
        }

        // Pass 3: check existing directory files & batch duplicates
        return candidates.map { candidate ->
            if (candidate.preliminarySkip != null || candidate.proposedName == null) {
                return@map RenamePlanItem(
                    photo = candidate.photo,
                    originalName = candidate.photo.displayName,
                    proposedName = candidate.proposedName,
                    capturedAt = candidate.capturedAt,
                    timeSource = candidate.timeSource,
                    status = candidate.preliminarySkip ?: RenamePlanStatus.Skipped(SkipReason.INVALID_FILENAME_RULE),
                )
            }

            val dirKey = normalizeRelativePath(candidate.photo.relativePath)
            val proposedLower = candidate.proposedName.lowercase(Locale.ROOT)
            val existingInDir = existingFilesByDir[dirKey].orEmpty()

            val finalStatus = when {
                (targetFrequency[dirKey to proposedLower] ?: 0) > 1 -> {
                    RenamePlanStatus.Skipped(SkipReason.DUPLICATE_IN_BATCH)
                }

                proposedLower in existingInDir -> {
                    RenamePlanStatus.Skipped(SkipReason.TARGET_ALREADY_EXISTS)
                }

                else -> RenamePlanStatus.Ready
            }

            RenamePlanItem(
                photo = candidate.photo,
                originalName = candidate.photo.displayName,
                proposedName = candidate.proposedName,
                capturedAt = candidate.capturedAt,
                timeSource = candidate.timeSource,
                status = finalStatus,
            )
        }
    }
}
