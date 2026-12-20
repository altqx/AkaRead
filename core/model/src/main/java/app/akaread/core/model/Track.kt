package app.akaread.core.model

data class Track(
    val id: Long? = null,
    val seriesId: Long,
    val syncId: Int,
    val remoteId: Long,
    val libraryId: Long? = null,
    val title: String = "",
    val lastChapterRead: Float = 0f,
    val totalChapters: Int = 0,
    val status: Int = 0,
    val score: Float = 0f,
    val trackingUrl: String = "",
    val startedReadingDate: Long = 0L,
    val finishedReadingDate: Long = 0L,
    val private: Boolean = false,
)
