package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.json.JsonObject

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["_id"],
            childColumns = ["manga_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["manga_id"], name = "chapters_manga_id_index"),
        Index(value = ["url"], name = "chapters_url_index"),
        Index(value = ["date_fetch"], name = "chapters_date_fetch_index"),
    ],
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long = 0L,
    @ColumnInfo(name = "manga_id")
    val mangaId: Long,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "scanlator")
    val scanlator: String? = null,
    @ColumnInfo(name = "read")
    val read: Boolean = false,
    @ColumnInfo(name = "bookmark")
    val bookmark: Boolean = false,
    @ColumnInfo(name = "last_page_read")
    val lastPageRead: Int = 0,
    @ColumnInfo(name = "pages_left")
    val pagesLeft: Int = 0,
    @ColumnInfo(name = "chapter_number")
    val chapterNumber: Float = 0f,
    @ColumnInfo(name = "source_order")
    val sourceOrder: Int = 0,
    @ColumnInfo(name = "date_fetch")
    val dateFetch: Long = 0L,
    @ColumnInfo(name = "date_upload")
    val dateUpload: Long = 0L,
    @ColumnInfo(name = "memo", defaultValue = "'{}'")
    val memo: JsonObject = JsonObject(emptyMap()),
    @ColumnInfo(name = "chapter_thumbnail_url")
    val thumbnailUrl: String? = null,
    @ColumnInfo(name = "has_music", defaultValue = "0")
    val hasMusic: Boolean = false,
    @ColumnInfo(name = "content_access", defaultValue = "'open'")
    val contentAccess: String = "open",
    @ColumnInfo(name = "rich_metadata", defaultValue = "'{}'")
    val richMetadata: String = "{}",
)
