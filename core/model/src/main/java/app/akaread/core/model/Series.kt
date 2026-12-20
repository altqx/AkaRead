package app.akaread.core.model

import kotlinx.serialization.json.JsonObject

data class Series(
    val id: Long,
    val sourceId: Long,
    val url: String,
    val title: String,
    val artist: String? = null,
    val author: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: Int = SeriesStatus.UNKNOWN,
    val thumbnailUrl: String? = null,
    val favorite: Boolean = false,
    val lastUpdate: Long = 0L,
    val initialized: Boolean = false,
    val viewerFlags: Int = -1,
    val hideTitle: Boolean = false,
    val chapterFlags: Int = 0,
    val dateAdded: Long = 0L,
    val filteredScanlators: List<String> = emptyList(),
    val updateStrategy: Int = 0,
    val memo: JsonObject = JsonObject(emptyMap()),
    val notes: String = "",
    val fetchInterval: Int = 0,
    val nextUpdate: Long = 0L,
    val richMetadata: String = "{}",
    val sourceMigratorVersion: Int = 0,
)

object SeriesStatus {
    const val UNKNOWN = 0
    const val ONGOING = 1
    const val COMPLETED = 2
    const val LICENSED = 3
    const val PUBLISHING_FINISHED = 4
    const val CANCELLED = 5
    const val ON_HIATUS = 6
    const val DROPPED = 7
    const val UPCOMING = 8
}
