package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "page_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["_id"],
            childColumns = ["series_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["_id"],
            childColumns = ["chapter_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["series_id"],
            name = "page_bookmarks_series_id_index",
        ),
        Index(
            value = ["chapter_id"],
            name = "page_bookmarks_chapter_id_index",
        ),
        Index(
            value = ["created_at"],
            name = "page_bookmarks_created_at_index",
        ),
    ],
)
data class PageBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "series_id")
    val seriesId: Long,
    @ColumnInfo(name = "chapter_id")
    val chapterId: Long,
    @ColumnInfo(name = "page_index")
    val pageIndex: Int,
    @ColumnInfo(name = "scroll_offset_ratio", defaultValue = "0.0")
    val scrollOffsetRatio: Float = 0f,
    @ColumnInfo(name = "crop_x")
    val cropX: Float? = null,
    @ColumnInfo(name = "crop_y")
    val cropY: Float? = null,
    @ColumnInfo(name = "crop_w")
    val cropW: Float? = null,
    @ColumnInfo(name = "crop_h")
    val cropH: Float? = null,
    @ColumnInfo(name = "tag", defaultValue = "'favorite'")
    val tag: String = "favorite",
    @ColumnInfo(name = "note_markdown", defaultValue = "''")
    val noteMarkdown: String = "",
    @ColumnInfo(name = "color", defaultValue = "0")
    val color: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
