package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "download_index",
    primaryKeys = ["source_id", "manga_dir", "chapter_dir"],
    indices = [
        Index(value = ["manga_id"], name = "download_index_manga_id_index"),
        Index(value = ["source_id"], name = "download_index_source_id_index"),
    ],
)
data class DownloadIndexEntity(
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "manga_id")
    val mangaId: Long? = null,
    @ColumnInfo(name = "source_dir")
    val sourceDir: String,
    @ColumnInfo(name = "manga_dir")
    val mangaDir: String,
    @ColumnInfo(name = "chapter_dir")
    val chapterDir: String,
    @ColumnInfo(name = "is_cbz", defaultValue = "0")
    val isCbz: Boolean = false,
    @ColumnInfo(name = "size_bytes", defaultValue = "0")
    val sizeBytes: Long = 0L,
    @ColumnInfo(name = "page_count", defaultValue = "0")
    val pageCount: Int = 0,
    @ColumnInfo(name = "updated_at", defaultValue = "0")
    val updatedAt: Long = 0L,
)
