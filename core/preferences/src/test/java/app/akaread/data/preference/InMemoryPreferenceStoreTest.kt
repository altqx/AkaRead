package app.akaread.data.preference

import app.akaread.core.preferences.BackupPreferences
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.core.preferences.PreferenceBackupMetadata
import app.akaread.core.preferences.SecurityPreferences
import app.akaread.core.preferences.StoragePreferences
import app.akaread.core.preferences.UpdatePreferences
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryPreferenceStoreTest {
    private enum class SampleMode { ALPHA, BETA }

    @Test
    fun primitiveGetSetDeleteAndGetAll() {
        val store = InMemoryPreferenceStore()
        val strPref = store.getString("str", "default")
        val longPref = store.getLong("lng", 10L)
        val intPref = store.getInt("num", 42)
        val floatPref = store.getFloat("flt", 1.5f)
        val boolPref = store.getBoolean("flag", true)
        val setPref = store.getStringSet("tags", setOf("seed"))

        assertFalse(strPref.isSet())
        assertEquals("default", strPref.get())
        assertEquals("default", strPref.defaultValue())
        assertEquals(10L, longPref.get())
        assertEquals(42, intPref.get())
        assertEquals(1.5f, floatPref.get(), 0f)
        assertTrue(boolPref.get())
        assertEquals(setOf("seed"), setPref.get())

        val mutableTags = mutableSetOf("a", "b")
        strPref.set("updated")
        longPref.set(99L)
        intPref.set(7)
        floatPref.set(3.25f)
        boolPref.set(false)
        setPref.set(mutableTags)
        mutableTags.add("mutated")

        assertTrue(strPref.isSet())
        assertEquals("updated", strPref.get())
        assertEquals(99L, longPref.get())
        assertEquals(7, intPref.get())
        assertEquals(3.25f, floatPref.get(), 0f)
        assertFalse(boolPref.get())
        assertEquals(setOf("a", "b"), setPref.get())

        val all = store.getAll()
        assertEquals("updated", all["str"])
        assertEquals(99L, all["lng"])
        assertEquals(7, all["num"])
        assertEquals(3.25f, all["flt"])
        assertEquals(false, all["flag"])
        assertEquals(setOf("a", "b"), all["tags"])

        strPref.delete()
        assertFalse(strPref.isSet())
        assertEquals("default", strPref.get())
        assertNull(store.getAll()["str"])
    }

    @Test
    fun typeMismatchResetsAndObjectAndEnumRoundtrip() {
        val store =
            InMemoryPreferenceStore(
                initialValues =
                    mapOf(
                        "wrong_int" to "not-an-int",
                        "wrong_set" to setOf(1, 2),
                        "bad_enum" to "UNKNOWN",
                        "bad_obj" to "corrupt",
                    ),
            )

        val wrongInt = store.getInt("wrong_int", 5)
        assertEquals(5, wrongInt.get())
        assertFalse(wrongInt.isSet())
        assertNull(store.getAll()["wrong_int"])

        val wrongSet = store.getStringSet("wrong_set", setOf("fallback"))
        assertEquals(setOf("fallback"), wrongSet.get())
        assertFalse(wrongSet.isSet())

        val modePref = store.getEnum("mode", SampleMode.ALPHA)
        modePref.set(SampleMode.BETA)
        assertEquals(SampleMode.BETA, modePref.get())
        assertEquals("BETA", store.getAll()["mode"])
        assertEquals(SampleMode.ALPHA, store.getEnum("bad_enum", SampleMode.ALPHA).get())

        val objPref =
            store.getObject(
                key = "bad_obj",
                defaultValue = 100,
                serializer = Int::toString,
                deserializer = String::toInt,
            )
        assertEquals(100, objPref.get())
        objPref.set(250)
        assertEquals(250, objPref.get())
        assertEquals("250", store.getAll()["bad_obj"])
    }

    @Test
    fun changesAndStateInEmitDistinctUpdates() =
        runTest {
            val store = InMemoryPreferenceStore()
            val pref = store.getString("theme", "light")
            val other = store.getInt("unrelated", 0)
            val state = pref.stateIn(backgroundScope)

            val emissionsDeferred = async { pref.changes().take(3).toList() }
            testScheduler.runCurrent()

            other.set(1)
            pref.set("light")
            testScheduler.runCurrent()
            pref.set("dark")
            testScheduler.runCurrent()
            pref.delete()
            testScheduler.runCurrent()

            val emissions = emissionsDeferred.await()
            assertEquals(listOf("light", "dark", "light"), emissions)
            assertEquals("light", state.value)
        }

    @Test
    fun privateKeyAndSliceBackupExclusionContracts() {
        val store = InMemoryPreferenceStore()
        val privateKey = Preference.privateKey("secret_token")
        val privatePref = store.getString(privateKey, "")
        privatePref.set("tok-123")

        assertTrue(privatePref.isPrivate)
        assertTrue(Preference.isPrivate(privateKey))
        assertFalse(Preference.isPrivate("public_key"))

        val network = NetworkPreferences(store)
        val security = SecurityPreferences(store)
        val storage = StoragePreferences(store)
        val backup = BackupPreferences(store)
        val update = UpdatePreferences(store)

        assertEquals("verbose_logging", network.verboseLogging().key())
        assertEquals("redact_sensitive_headers", network.redactSensitiveHeaders().key())
        assertEquals("doh_provider", network.dohProvider().key())
        assertEquals("default_user_agent", network.defaultUserAgent().key())
        assertTrue(NetworkPreferences.resolveDefaultUserAgent(null).contains("Chrome/149.0.0.0"))
        assertTrue(NetworkPreferences.resolveDefaultUserAgent(134).contains("Chrome/149.0.0.0"))
        assertTrue(NetworkPreferences.resolveDefaultUserAgent(160).contains("Chrome/160.0.0.0"))
        assertEquals("__PRIVATE_use_flaresolverr", network.useFlareSolverr().key())
        assertEquals("__PRIVATE_flaresolverr_url", network.flareSolverrUrl().key())
        assertTrue(network.useFlareSolverr().isPrivate)
        assertTrue(network.flareSolverrUrl().isPrivate)

        assertEquals("acra.enable", security.crashReportsEnabled().key())
        assertTrue(security.crashReportsEnabled().defaultValue())
        assertEquals("enable_analytics", security.analyticsEnabled().key())
        assertTrue(security.analyticsEnabled().defaultValue())
        assertEquals("incognito_mode", security.incognitoMode().key())
        assertEquals("incognito_extensions", security.incognitoExtensions().key())
        assertEquals("lock_after", security.lockAfter().key())
        assertEquals("use_biometrics", security.useAuthenticator().key())

        assertEquals("pref_storage_location", storage.baseStorageDirectory().key())
        assertEquals("auto_clear_chapter_cache", storage.autoClearChapterCache().key())
        assertEquals("save_comic_info", storage.saveComicInfo().key())
        assertEquals("pref_download_only_over_wifi_key", storage.downloadOnlyOverWifi().key())

        assertEquals("backup_interval", backup.backupInterval().key())
        assertEquals("backup_slots", backup.numberOfBackups().key())
        assertEquals("backup_flags", backup.backupFlags().key())
        assertEquals(0x57F, backup.backupFlags().defaultValue())

        assertEquals("should_auto_update", update.appShouldAutoUpdate().key())
        assertEquals("pref_skip_update_version", update.skippedAppUpdateVersion().key())
        assertEquals("auto_update_extensions", update.autoUpdateExtensions().key())
        assertEquals("last_ext_check", update.lastExtCheck().key())

        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(network.useFlareSolverr().key()))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(network.useFlareSolverr().key(), includePrivate = true))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(network.flareSolverrUrl().key(), includePrivate = true))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(storage.baseStorageDirectory().key()))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(update.skippedAppUpdateVersion().key()))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(privateKey))
        assertFalse(PreferenceBackupMetadata.isExcludedFromBackup(privateKey, includePrivate = true))
        assertFalse(PreferenceBackupMetadata.isExcludedFromBackup(security.incognitoMode().key()))
    }
}
