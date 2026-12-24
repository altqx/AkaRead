package app.akaread.core.model

data class PageBookmark(
    val id: Long = 0L,
    val seriesId: Long,
    val chapterId: Long,
    val pageIndex: Int,
    val scrollOffsetRatio: Float = 0f,
    val cropX: Float? = null,
    val cropY: Float? = null,
    val cropW: Float? = null,
    val cropH: Float? = null,
    val tag: String = "favorite",
    val noteMarkdown: String = "",
    val color: Int = 0,
    val createdAt: Long = 0L,
)
