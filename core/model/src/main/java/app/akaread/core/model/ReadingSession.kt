package app.akaread.core.model

data class ReadingSession(
    val id: Long = 0L,
    val seriesId: Long,
    val chapterId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val pagesTurned: Int,
)
