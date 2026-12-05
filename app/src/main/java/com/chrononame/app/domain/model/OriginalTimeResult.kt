package com.chrononame.app.domain.model

import androidx.compose.runtime.Immutable
import java.time.LocalDateTime

enum class OriginalTimeSource(val displayLabel: String) {
    EXIF_DATETIME_ORIGINAL("EXIF 原始拍摄时间"),
    EXIF_DATETIME_DIGITIZED("EXIF 数字化拍摄时间"),
    XMP_DATETIME_ORIGINAL("XMP 原始拍摄时间"),
}

@Immutable
sealed interface OriginalTimeResult {
    data class Found(
        val capturedAt: LocalDateTime,
        val source: OriginalTimeSource,
    ) : OriginalTimeResult

    data class Missing(
        val detail: String = "照片内未记录原始拍摄时间",
    ) : OriginalTimeResult

    data class ReadError(
        val detail: String,
    ) : OriginalTimeResult
}
