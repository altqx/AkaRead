package app.akaread.core.model

data class History(
    val id: Long,
    val chapterId: Long,
    val lastRead: Long = 0L,
    val timeRead: Long = 0L,
)
