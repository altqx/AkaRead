package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "manga_sync",
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["_id"],
            childColumns = ["manga_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["manga_id", "sync_id"],
            unique = true,
            name = "index_manga_sync_manga_id_sync_id",
        ),
    ],
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long = 0L,
    @ColumnInfo(name = "manga_id")
    val mangaId: Long,
    @ColumnInfo(name = "sync_id")
    val syncId: Int,
    @ColumnInfo(name = "remote_id")
    val remoteId: Long,
    @ColumnInfo(name = "library_id")
    val libraryId: Long? = null,
    @ColumnInfo(name = "title")
    val title: String = "",
    @ColumnInfo(name = "last_chapter_read")
    val lastChapterRead: Float = 0f,
    @ColumnInfo(name = "total_chapters")
    val totalChapters: Int = 0,
    @ColumnInfo(name = "status")
    val status: Int = 0,
    @ColumnInfo(name = "score")
    val score: Float = 0f,
    @ColumnInfo(name = "remote_url")
    val remoteUrl: String = "",
    @ColumnInfo(name = "start_date", defaultValue = "0")
    val startDate: Long = 0L,
    @ColumnInfo(name = "finish_date", defaultValue = "0")
    val finishDate: Long = 0L,
    @ColumnInfo(name = "private", defaultValue = "0")
    val private: Boolean = false,
)
