package app.akaread.data.backup

import app.akaread.core.preferences.NetworkPreferences
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.backup.models.BackupSourcePreferences
import app.akaread.data.backup.models.BooleanPreferenceValue
import app.akaread.data.backup.models.FloatPreferenceValue
import app.akaread.data.backup.models.IntPreferenceValue
import app.akaread.data.backup.models.LongPreferenceValue
import app.akaread.data.backup.models.StringPreferenceValue
import app.akaread.data.backup.models.StringSetPreferenceValue
import app.akaread.data.sync.SyncDeviceSkipList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupPreferenceCompatibilityTest {
    private val allPreferenceTypes =
        listOf(
            BackupPreference("int_pref", IntPreferenceValue(42)),
            BackupPreference("long_pref", LongPreferenceValue(1_700_000_000_000L)),
            BackupPreference("float_pref", FloatPreferenceValue(2.5f)),
            BackupPreference("string_pref", StringPreferenceValue("dark")),
            BackupPreference("boolean_pref", BooleanPreferenceValue(true)),
            BackupPreference("string_set_pref", StringSetPreferenceValue(setOf("en", "ja"))),
        )

    private val expectedWireDiscriminators =
        listOf(
            "eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue",
            "eu.kanade.tachiyomi.data.backup.models.LongPreferenceValue",
            "eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue",
            "eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue",
            "eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue",
            "eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue",
        )

    @Test
    fun roundtripEncodesEcosystemTachiyomiDiscriminatorsForAllPreferenceTypes() {
        val original =
            Backup(
                backupPreferences = allPreferenceTypes,
                backupSourcePreferences =
                    listOf(
                        BackupSourcePreferences(sourceKey = "source_1", prefs = allPreferenceTypes),
                    ),
            )

        val encoded = BackupProtoBuf.encodeToByteArray(original)
        val raw = ProtoBuf.decodeFromByteArray<RawBackup>(encoded)

        assertEquals(expectedWireDiscriminators, raw.backupPreferences.map { it.value.discriminator })
        assertEquals(
            expectedWireDiscriminators,
            raw.backupSourcePreferences.single().prefs.map { it.value.discriminator },
        )

        val decoded = BackupReader(Buffer().write(encoded), BackupProtoBuf).readMetadata()
        assertEquals(allPreferenceTypes, decoded.backupPreferences)
        assertEquals(original.backupSourcePreferences, decoded.backupSourcePreferences)
    }

    @Test
    fun decodesEcosystemTachiyomiPayloadForAllPreferenceTypes() {
        val prefs =
            listOf(
                TachiyomiBackupPreference("int_pref", TachiyomiPreferenceValue.IntVal(42)),
                TachiyomiBackupPreference("long_pref", TachiyomiPreferenceValue.LongVal(1_700_000_000_000L)),
                TachiyomiBackupPreference("float_pref", TachiyomiPreferenceValue.FloatVal(2.5f)),
                TachiyomiBackupPreference("string_pref", TachiyomiPreferenceValue.StringVal("dark")),
                TachiyomiBackupPreference("boolean_pref", TachiyomiPreferenceValue.BooleanVal(true)),
                TachiyomiBackupPreference("string_set_pref", TachiyomiPreferenceValue.StringSetVal(setOf("en", "ja"))),
            )
        val bytes =
            ProtoBuf.encodeToByteArray(
                TachiyomiBackup(
                    backupPreferences = prefs,
                    backupSourcePreferences = listOf(TachiyomiBackupSourcePreferences("source_1", prefs)),
                ),
            )

        val decoded = BackupReader(Buffer().write(bytes), BackupProtoBuf).readMetadata()

        assertEquals(allPreferenceTypes, decoded.backupPreferences)
        assertEquals(
            listOf(BackupSourcePreferences("source_1", allPreferenceTypes)),
            decoded.backupSourcePreferences,
        )
    }

    @Test
    fun decodesLegacyAkaRead010PayloadForAllPreferenceTypes() {
        val prefs =
            listOf(
                AkaRead010BackupPreference("int_pref", AkaRead010PreferenceValue.IntVal(42)),
                AkaRead010BackupPreference("long_pref", AkaRead010PreferenceValue.LongVal(1_700_000_000_000L)),
                AkaRead010BackupPreference("float_pref", AkaRead010PreferenceValue.FloatVal(2.5f)),
                AkaRead010BackupPreference("string_pref", AkaRead010PreferenceValue.StringVal("dark")),
                AkaRead010BackupPreference("boolean_pref", AkaRead010PreferenceValue.BooleanVal(true)),
                AkaRead010BackupPreference("string_set_pref", AkaRead010PreferenceValue.StringSetVal(setOf("en", "ja"))),
            )
        val bytes =
            ProtoBuf.encodeToByteArray(
                AkaRead010Backup(
                    backupPreferences = prefs,
                    backupSourcePreferences = listOf(AkaRead010BackupSourcePreferences("source_1", prefs)),
                ),
            )

        val raw = ProtoBuf.decodeFromByteArray<RawBackup>(bytes)
        assertEquals(
            listOf(
                "app.akaread.data.backup.models.IntPreferenceValue",
                "app.akaread.data.backup.models.LongPreferenceValue",
                "app.akaread.data.backup.models.FloatPreferenceValue",
                "app.akaread.data.backup.models.StringPreferenceValue",
                "app.akaread.data.backup.models.BooleanPreferenceValue",
                "app.akaread.data.backup.models.StringSetPreferenceValue",
            ),
            raw.backupPreferences.map { it.value.discriminator },
        )

        val decoded = BackupReader(Buffer().write(bytes), BackupProtoBuf).readMetadata()

        assertEquals(allPreferenceTypes, decoded.backupPreferences)
        assertEquals(
            listOf(BackupSourcePreferences("source_1", allPreferenceTypes)),
            decoded.backupSourcePreferences,
        )
    }

    @Test
    fun networkCredentialsCustomHostsAndPrivateUrlsAreExcludedFromBackupAndSync() {
        val deviceOnlyNetworkKeys =
            listOf(
                NetworkPreferences.KEY_PROXY_CREDENTIALS_ENC,
                NetworkPreferences.KEY_PROXY_GLOBAL_CONFIG,
                NetworkPreferences.KEY_PROXY_SOURCE_OVERRIDES,
                NetworkPreferences.KEY_PROXY_BYPASS_HOSTS,
                NetworkPreferences.KEY_CUSTOM_DNS_HOSTS,
            )
        for (key in deviceOnlyNetworkKeys) {
            assertFalse("Device-only key must be excluded from default backup: $key", BackupConst.shouldBackupAppPreference(key, includePrivate = false))
            assertFalse("Device-only key must be excluded even with includePrivate: $key", BackupConst.shouldBackupAppPreference(key, includePrivate = true))
            assertFalse("Device-only key must be excluded from sync: $key", SyncDeviceSkipList.shouldSyncPreference(key, includePrivate = true))
        }

        val privateNetworkKeys =
            listOf(
                NetworkPreferences.KEY_DOH_CUSTOM_URL,
                NetworkPreferences.KEY_DOH_CUSTOM_BOOTSTRAP_IPS,
                NetworkPreferences.KEY_SOURCE_BASE_URL_OVERRIDES,
            )
        for (key in privateNetworkKeys) {
            assertFalse("Private key must be excluded from default backup: $key", BackupConst.shouldBackupAppPreference(key, includePrivate = false))
            assertFalse("Private key must be excluded from default sync: $key", SyncDeviceSkipList.shouldSyncPreference(key, includePrivate = false))
        }
    }
}

@Serializable
private class RawBackup(
    @ProtoNumber(104) val backupPreferences: List<RawBackupPreference> = emptyList(),
    @ProtoNumber(105) val backupSourcePreferences: List<RawBackupSourcePreferences> = emptyList(),
)

@Serializable
private class RawBackupSourcePreferences(
    @ProtoNumber(1) val sourceKey: String,
    @ProtoNumber(2) val prefs: List<RawBackupPreference>,
)

@Serializable
private class RawBackupPreference(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val value: RawPreferenceValue,
)

@Serializable
private class RawPreferenceValue(
    @ProtoNumber(1) val discriminator: String,
    @ProtoNumber(2) val payload: ByteArray = byteArrayOf(),
)

@Serializable
private class TachiyomiBackup(
    @ProtoNumber(104) val backupPreferences: List<TachiyomiBackupPreference> = emptyList(),
    @ProtoNumber(105) val backupSourcePreferences: List<TachiyomiBackupSourcePreferences> = emptyList(),
)

@Serializable
private class TachiyomiBackupSourcePreferences(
    @ProtoNumber(1) val sourceKey: String,
    @ProtoNumber(2) val prefs: List<TachiyomiBackupPreference>,
)

@Serializable
private class TachiyomiBackupPreference(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val value: TachiyomiPreferenceValue,
)

@Serializable
private sealed class TachiyomiPreferenceValue {
    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue")
    class IntVal(
        val value: Int,
    ) : TachiyomiPreferenceValue()

    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.LongPreferenceValue")
    class LongVal(
        val value: Long,
    ) : TachiyomiPreferenceValue()

    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue")
    class FloatVal(
        val value: Float,
    ) : TachiyomiPreferenceValue()

    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue")
    class StringVal(
        val value: String,
    ) : TachiyomiPreferenceValue()

    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue")
    class BooleanVal(
        val value: Boolean,
    ) : TachiyomiPreferenceValue()

    @Serializable
    @SerialName("eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue")
    class StringSetVal(
        val value: Set<String>,
    ) : TachiyomiPreferenceValue()
}

@Serializable
private class AkaRead010Backup(
    @ProtoNumber(104) val backupPreferences: List<AkaRead010BackupPreference> = emptyList(),
    @ProtoNumber(105) val backupSourcePreferences: List<AkaRead010BackupSourcePreferences> = emptyList(),
)

@Serializable
private class AkaRead010BackupSourcePreferences(
    @ProtoNumber(1) val sourceKey: String,
    @ProtoNumber(2) val prefs: List<AkaRead010BackupPreference>,
)

@Serializable
private class AkaRead010BackupPreference(
    @ProtoNumber(1) val key: String,
    @ProtoNumber(2) val value: AkaRead010PreferenceValue,
)

@Serializable
private sealed class AkaRead010PreferenceValue {
    @Serializable
    @SerialName("app.akaread.data.backup.models.IntPreferenceValue")
    class IntVal(
        val value: Int,
    ) : AkaRead010PreferenceValue()

    @Serializable
    @SerialName("app.akaread.data.backup.models.LongPreferenceValue")
    class LongVal(
        val value: Long,
    ) : AkaRead010PreferenceValue()

    @Serializable
    @SerialName("app.akaread.data.backup.models.FloatPreferenceValue")
    class FloatVal(
        val value: Float,
    ) : AkaRead010PreferenceValue()

    @Serializable
    @SerialName("app.akaread.data.backup.models.StringPreferenceValue")
    class StringVal(
        val value: String,
    ) : AkaRead010PreferenceValue()

    @Serializable
    @SerialName("app.akaread.data.backup.models.BooleanPreferenceValue")
    class BooleanVal(
        val value: Boolean,
    ) : AkaRead010PreferenceValue()

    @Serializable
    @SerialName("app.akaread.data.backup.models.StringSetPreferenceValue")
    class StringSetVal(
        val value: Set<String>,
    ) : AkaRead010PreferenceValue()
}
