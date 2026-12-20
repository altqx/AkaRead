package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.json.JsonObject

@Entity(
    tableName = "mangas",
    indices = [
        Index(value = ["url"], name = "mangas_url_index"),
        Index(value = ["source"], name = "mangas_source_index"),
    ],
)
data class MangaEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Long = 0L,
    @ColumnInfo(name = "source")
    val source: Long,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "artist")
    val artist: String? = null,
    @ColumnInfo(name = "author")
    val author: String? = null,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "genre")
    val genre: String? = null,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "status")
    val status: Int,
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String? = null,
    @ColumnInfo(name = "favorite")
    val favorite: Boolean,
    @ColumnInfo(name = "last_update", defaultValue = "0")
    val lastUpdate: Long = 0L,
    @ColumnInfo(name = "initialized")
    val initialized: Boolean = false,
    @ColumnInfo(name = "viewer")
    val viewer: Int = -1,
    @ColumnInfo(name = "hideTitle", defaultValue = "0")
    val hideTitle: Boolean = false,
    @ColumnInfo(name = "chapter_flags")
    val chapterFlags: Int = 0,
    @ColumnInfo(name = "date_added", defaultValue = "0")
    val dateAdded: Long = 0L,
    @ColumnInfo(name = "filtered_scanlators")
    val filteredScanlators: String? = null,
    @ColumnInfo(name = "update_strategy", defaultValue = "0")
    val updateStrategy: Int = 0,
    @ColumnInfo(name = "memo", defaultValue = "'{}'")
    val memo: JsonObject = JsonObject(emptyMap()),
    @ColumnInfo(name = "notes", defaultValue = "''")
    val notes: String = "",
    @ColumnInfo(name = "fetch_interval", defaultValue = "0")
    val fetchInterval: Int = 0,
    @ColumnInfo(name = "next_update", defaultValue = "0")
    val nextUpdate: Long = 0L,
    @ColumnInfo(name = "rich_metadata", defaultValue = "'{}'")
    val richMetadata: String = "{}",
    @ColumnInfo(name = "source_migrator_version", defaultValue = "0")
    val sourceMigratorVersion: Int = 0,
)
