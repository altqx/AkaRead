package app.akaread.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "_id")
    val id: Int = 0,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "sort")
    val sort: Int = 0,
    @ColumnInfo(name = "flags")
    val flags: Int = 0,
    @ColumnInfo(name = "manga_order")
    val mangaOrder: String = "",
)
