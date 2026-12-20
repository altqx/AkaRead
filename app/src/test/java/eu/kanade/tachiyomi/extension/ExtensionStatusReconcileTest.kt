package eu.kanade.tachiyomi.extension

import eu.kanade.tachiyomi.extension.model.Extension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionStatusReconcileTest {
    private val baseInstalled =
        Extension.Installed(
            name = "Reader",
            pkgName = "eu.kanade.tachiyomi.extension.en.reader",
            versionName = "1.4.2",
            versionCode = 142L,
            libVersion = 1.4,
            lang = "en",
            pkgFactory = null,
            sources = emptyList(),
            icon = null,
            hasUpdate = false,
            isObsolete = false,
            isShared = true,
            repoUrl = "https://repo-a.example/index.min.json",
        )

    private fun available(
        versionCode: Long = 142L,
        libVersion: Double = 1.4,
        repoUrl: String = "https://repo-a.example/index.min.json",
    ) = Extension.Available(
        name = "Reader",
        pkgName = baseInstalled.pkgName,
        versionName = "1.4.2",
        versionCode = versionCode,
        libVersion = libVersion,
        lang = "en",
        apkName = "reader.apk",
        iconUrl = "https://repo-a.example/icon.png",
        sources = emptyList(),
        repoUrl = repoUrl,
    )

    @Test
    fun marksObsoleteWhenMissingAndClearsWhenAvailableAgainWithUpdate() {
        val obsolete = reconcileInstalledExtension(baseInstalled, null)
        assertTrue(obsolete.isObsolete)

        val restoredWithUpdate =
            reconcileInstalledExtension(
                obsolete,
                available(versionCode = 143L, repoUrl = "https://repo-b.example/index.min.json"),
            )
        assertFalse(restoredWithUpdate.isObsolete)
        assertTrue(restoredWithUpdate.hasUpdate)
        assertEquals("https://repo-b.example/index.min.json", restoredWithUpdate.repoUrl)
    }

    @Test
    fun clearsStaleUpdateFlagAndReturnsSameInstanceWhenUnchanged() {
        val staleUpdate = baseInstalled.copy(hasUpdate = true)
        val cleared = reconcileInstalledExtension(staleUpdate, available(versionCode = 142L))
        assertFalse(cleared.hasUpdate)
        assertFalse(cleared.isObsolete)

        assertSame(baseInstalled, reconcileInstalledExtension(baseInstalled, available()))
        val alreadyObsolete = baseInstalled.copy(isObsolete = true)
        assertSame(alreadyObsolete, reconcileInstalledExtension(alreadyObsolete, null))
    }
}
