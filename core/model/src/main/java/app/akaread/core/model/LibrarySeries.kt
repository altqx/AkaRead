package app.akaread.core.model

data class LibrarySeries(
    val series: Series,
    val categoryId: Int,
    val unreadCount: Int = 0,
    val readCount: Int = 0,
    val bookmarkCount: Int = 0,
    val latestUpload: Long = 0L,
)
