package com.chrononame.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Represents a photo album shown in the left navigation drawer.
 * [bucketId] == null represents the synthetic "全部照片" (All Photos) album.
 */
@Immutable
data class AlbumItem(
    val bucketId: String?,
    val name: String,
    val coverUri: String?,
    val photoCount: Int,
) {
    val isAllPhotos: Boolean get() = bucketId == null
}
