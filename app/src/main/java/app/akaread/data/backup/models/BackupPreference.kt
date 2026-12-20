package app.akaread.data.backup.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class BackupPreference(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val value: PreferenceValue,
)

@Serializable
data class BackupSourcePreferences(
    @ProtoNumber(1) val sourceKey: String,
    @ProtoNumber(2) val prefs: List<BackupPreference>,
)

@Serializable
sealed class PreferenceValue

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue")
data class IntPreferenceValue(
    val value: Int,
) : PreferenceValue()

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.LongPreferenceValue")
data class LongPreferenceValue(
    val value: Long,
) : PreferenceValue()

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue")
data class FloatPreferenceValue(
    val value: Float,
) : PreferenceValue()

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue")
data class StringPreferenceValue(
    val value: String,
) : PreferenceValue()

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue")
data class BooleanPreferenceValue(
    val value: Boolean,
) : PreferenceValue()

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue")
data class StringSetPreferenceValue(
    val value: Set<String>,
) : PreferenceValue()

// Encodes ecosystem eu.kanade.tachiyomi.* discriminators while still decoding
// app.akaread.* discriminators written by AkaRead 0.1.0-0.1.4 backups.
val BackupProtoBuf: ProtoBuf =
    ProtoBuf {
        serializersModule =
            SerializersModule {
                polymorphicDefaultDeserializer(PreferenceValue::class) { className ->
                    when (className) {
                        "app.akaread.data.backup.models.IntPreferenceValue" -> IntPreferenceValue.serializer()
                        "app.akaread.data.backup.models.LongPreferenceValue" -> LongPreferenceValue.serializer()
                        "app.akaread.data.backup.models.FloatPreferenceValue" -> FloatPreferenceValue.serializer()
                        "app.akaread.data.backup.models.StringPreferenceValue" -> StringPreferenceValue.serializer()
                        "app.akaread.data.backup.models.BooleanPreferenceValue" -> BooleanPreferenceValue.serializer()
                        "app.akaread.data.backup.models.StringSetPreferenceValue" -> StringSetPreferenceValue.serializer()
                        else -> null
                    }
                }
            }
    }
