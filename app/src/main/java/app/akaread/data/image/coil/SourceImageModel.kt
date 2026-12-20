package app.akaread.data.image.coil

import androidx.compose.runtime.Immutable

@Immutable
data class SourceImage(
    val url: String,
    val sourceId: Long,
)
