package app.akaread.data.database

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import timber.log.Timber

object updateStrategyAdapter {
    private val enumValues by lazy { UpdateStrategy.entries }

    fun decode(databaseValue: Int): UpdateStrategy = enumValues.getOrElse(databaseValue) { UpdateStrategy.ALWAYS_UPDATE }

    fun encode(value: UpdateStrategy): Int = value.ordinal
}

private val EMPTY_JSON_OBJECT = JsonObject(emptyMap())

object memoAdapter {
    fun decode(databaseValue: String): JsonObject =
        if (databaseValue.isEmpty() || databaseValue == "{}") {
            EMPTY_JSON_OBJECT
        } else {
            try {
                Json.decodeFromString(JsonObject.serializer(), databaseValue)
            } catch (e: Exception) {
                Timber.e(e, "Failed to decode manga/chapter memo")
                EMPTY_JSON_OBJECT
            }
        }

    fun encode(value: JsonObject): String = value.toString()
}
