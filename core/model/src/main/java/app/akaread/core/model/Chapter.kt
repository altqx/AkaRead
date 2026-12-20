package app.akaread.core.model

import kotlinx.serialization.json.JsonObject

data class Chapter(
    val id: Long,
    val seriesId: Long,
    val url: String,
    val name: String,
    val scanlator: String? = null,
    val read: Boolean = false,
    val bookmark: Boolean = false,
    val lastPageRead: Int = 0,
    val pagesLeft: Int = 0,
    val chapterNumber: Float = 0f,
    val sourceOrder: Int = 0,
    val dateFetch: Long = 0L,
    val dateUpload: Long = 0L,
    val memo: JsonObject = JsonObject(emptyMap()),
    val thumbnailUrl: String? = null,
    val hasMusic: Boolean = false,
    val contentAccess: String = "open",
    val richMetadata: String = "{}",
)
