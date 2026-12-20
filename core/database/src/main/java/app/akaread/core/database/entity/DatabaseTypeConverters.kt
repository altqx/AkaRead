package app.akaread.core.database.entity

import androidx.room.TypeConverter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import timber.log.Timber

class DatabaseTypeConverters {
    @TypeConverter
    fun fromJsonObject(value: JsonObject): String = value.toString()

    @TypeConverter
    fun toJsonObject(value: String): JsonObject {
        if (value.isEmpty() || value == "{}" || value.isBlank()) return EMPTY_JSON_OBJECT
        return try {
            Json.decodeFromString(JsonObject.serializer(), value)
        } catch (e: Exception) {
            Timber.w(e, "Failed to decode JsonObject column value; falling back to empty object")
            EMPTY_JSON_OBJECT
        }
    }

    companion object {
        private val EMPTY_JSON_OBJECT = JsonObject(emptyMap())
    }
}
