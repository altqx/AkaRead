package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "history",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["_id"],
            childColumns = ["history_chapter_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["history_chapter_id"],
            unique = true,
            name = "index_history_history_chapter_id",
        ),
        Index(
            value = ["history_last_read"],
            name = "history_history_last_read_index",
        ),
    ],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "history_id")
    val id: Long = 0L,
    @ColumnInfo(name = "history_chapter_id")
    val chapterId: Long,
    @ColumnInfo(name = "history_last_read", defaultValue = "0")
    val lastRead: Long = 0L,
    @ColumnInfo(name = "history_time_read", defaultValue = "0")
    val timeRead: Long = 0L,
)
