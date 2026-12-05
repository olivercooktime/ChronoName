package com.chrononame.app.domain.model

import androidx.compose.runtime.Immutable

enum class BrowseMode {
    /** Continuous grid of most recent photos, loaded incrementally. */
    RECENT,

    /** Grouped by local calendar date with one-tap select-all-for-day headers. */
    BY_DATE,
}

enum class SaveMode {
    /** Default: rename the original file in-place via MediaStore DISPLAY_NAME update. */
    RENAME_ORIGINAL,

    /** Losslessly copy original bytes into a new file in the same directory. */
    SAVE_COPY,
}

@Immutable
data class DateFormatPreset(
    val id: String,
    val label: String,
    val pattern: String,
)

object NamingDefaults {
    const val DEFAULT_DATE_PATTERN = "yyyyMMdd_HHmmss"
    const val DEFAULT_PREFIX = "IMG_"
    const val DEFAULT_SUFFIX = ""
    const val DEFAULT_GRID_COLUMNS = 4
    const val MIN_GRID_COLUMNS = 3
    const val MAX_GRID_COLUMNS = 5

    val PRESETS: List<DateFormatPreset> = listOf(
        DateFormatPreset(
            id = "compact_underscore",
            label = "紧凑下划线",
            pattern = "yyyyMMdd_HHmmss",
        ),
        DateFormatPreset(
            id = "iso_dash",
            label = "标准短横线",
            pattern = "yyyy-MM-dd_HH-mm-ss",
        ),
        DateFormatPreset(
            id = "compact_dash",
            label = "日期连字符",
            pattern = "yyyyMMdd-HHmmss",
        ),
        DateFormatPreset(
            id = "subsec",
            label = "含毫秒（防连拍重名）",
            pattern = "yyyyMMdd_HHmmss_SSS",
        ),
        DateFormatPreset(
            id = "cn_readable",
            label = "中文日期",
            pattern = "yyyy年MM月dd日_HHmmss",
        ),
    )
}

@Immutable
data class NamingConfig(
    val datePattern: String = NamingDefaults.DEFAULT_DATE_PATTERN,
    val prefix: String = NamingDefaults.DEFAULT_PREFIX,
    val suffix: String = NamingDefaults.DEFAULT_SUFFIX,
)

@Immutable
data class UserPreferences(
    val naming: NamingConfig = NamingConfig(),
    val browseMode: BrowseMode = BrowseMode.RECENT,
    val saveMode: SaveMode = SaveMode.RENAME_ORIGINAL,
    val gridColumns: Int = NamingDefaults.DEFAULT_GRID_COLUMNS,
) {
    /** Hard cap at 5 columns per product specification ("每行最多 5 张"). */
    val safeGridColumns: Int
        get() = gridColumns.coerceIn(NamingDefaults.MIN_GRID_COLUMNS, NamingDefaults.MAX_GRID_COLUMNS)
}
