package eu.kanade.tachiyomi.extension

import eu.kanade.tachiyomi.extension.api.ExtensionIndexReader
import eu.kanade.tachiyomi.extension.model.ContentFilterState
import eu.kanade.tachiyomi.extension.model.ContentRating
import eu.kanade.tachiyomi.extension.model.ContentWarning
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.allowsNsfw
import eu.kanade.tachiyomi.extension.model.isContentWarningAllowed
import eu.kanade.tachiyomi.extension.model.isExtensionAllowed
import eu.kanade.tachiyomi.extension.model.migrateLegacyShowNsfwSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentRatingFilterTest {
    private val json = Json { explicitNulls = false }
    private val root = "https://example.org"

    @Test
    fun ratingHierarchyCapsExtensionsAtOrBelowMaxRating() {
        val safe = availableExt("safe", ContentWarning.SAFE)
        val mixed = installedExt("mixed", ContentWarning.MIXED)
        val nsfw = availableExt("nsfw", ContentWarning.NSFW)

        assertTrue(isExtensionAllowed(safe, ContentRating.Everyone, ContentWarning.ALL))
        assertFalse(isExtensionAllowed(mixed, ContentRating.Everyone, ContentWarning.ALL))
        assertFalse(isExtensionAllowed(nsfw, ContentRating.Everyone, ContentWarning.ALL))

        assertTrue(isExtensionAllowed(safe, ContentRating.Teen, ContentWarning.ALL))
        assertFalse(isExtensionAllowed(mixed, ContentRating.Teen, ContentWarning.ALL))
        assertFalse(isExtensionAllowed(nsfw, ContentRating.Teen, ContentWarning.ALL))

        assertTrue(isExtensionAllowed(safe, ContentRating.Mature, ContentWarning.ALL))
        assertTrue(isExtensionAllowed(mixed, ContentRating.Mature, ContentWarning.ALL))
        assertFalse(isExtensionAllowed(nsfw, ContentRating.Mature, ContentWarning.ALL))

        assertTrue(isExtensionAllowed(safe, ContentRating.Adults, ContentWarning.ALL))
        assertTrue(isExtensionAllowed(mixed, ContentRating.Adults, ContentWarning.ALL))
        assertTrue(isExtensionAllowed(nsfw, ContentRating.Adults, ContentWarning.ALL))
    }

    @Test
    fun individualWarningTogglesFilterIndependentlyOfMaxRating() {
        val warningsWithoutMixed = setOf(ContentWarning.SAFE, ContentWarning.NSFW)
        assertTrue(isContentWarningAllowed(ContentWarning.SAFE, ContentRating.Adults, warningsWithoutMixed))
        assertFalse(isContentWarningAllowed(ContentWarning.MIXED, ContentRating.Adults, warningsWithoutMixed))
        assertTrue(isContentWarningAllowed(ContentWarning.NSFW, ContentRating.Adults, warningsWithoutMixed))

        val onlyMixed = setOf(ContentWarning.MIXED)
        assertFalse(isContentWarningAllowed(ContentWarning.SAFE, ContentRating.Adults, onlyMixed))
        assertTrue(isContentWarningAllowed(ContentWarning.MIXED, ContentRating.Mature, onlyMixed))
        assertFalse(isContentWarningAllowed(ContentWarning.MIXED, ContentRating.Teen, onlyMixed))

        assertFalse(isContentWarningAllowed(ContentWarning.SAFE, ContentRating.Adults, emptySet()))
        assertFalse(isContentWarningAllowed(ContentWarning.MIXED, ContentRating.Adults, emptySet()))
        assertFalse(isContentWarningAllowed(ContentWarning.NSFW, ContentRating.Adults, emptySet()))
    }

    @Test
    fun legacyShowNsfwSourceMigratesWithoutLooseningOrTightening() {
        val capped = migrateLegacyShowNsfwSource(showNsfwSource = false)
        assertEquals(ContentRating.Everyone, capped.maxContentRating)
        assertEquals(setOf(ContentWarning.SAFE), capped.enabledContentWarnings)
        assertFalse(capped.allowsNsfw())

        val uncapped = migrateLegacyShowNsfwSource(showNsfwSource = true)
        assertEquals(ContentRating.Adults, uncapped.maxContentRating)
        assertEquals(ContentWarning.ALL, uncapped.enabledContentWarnings)
        assertTrue(uncapped.allowsNsfw())

        assertFalse(
            ContentFilterState(ContentRating.Mature, ContentWarning.ALL).allowsNsfw(),
        )
        assertFalse(
            ContentFilterState(ContentRating.Adults, setOf(ContentWarning.SAFE, ContentWarning.MIXED)).allowsNsfw(),
        )
    }

    @Test
    fun mapsContentRatingCodesWarningNamesAndApkMetadata() {
        assertEquals(ContentRating.Everyone, ContentRating.fromCode(0))
        assertEquals(ContentRating.Teen, ContentRating.fromCode(1))
        assertEquals(ContentRating.Mature, ContentRating.fromCode(2))
        assertEquals(ContentRating.Adults, ContentRating.fromCode(3))
        assertNull(ContentRating.fromCode(99))

        assertEquals(ContentWarning.ALL, ContentWarning.fromNames(ContentWarning.ALL_NAMES))
        assertEquals(setOf(ContentWarning.SAFE, ContentWarning.NSFW), ContentWarning.fromNames(setOf("SAFE", "UNKNOWN", "NSFW")))
        assertEquals(emptySet<ContentWarning>(), ContentWarning.fromNames(emptySet()))

        assertEquals(ContentWarning.SAFE, ContentWarning.fromIndexProtoCode(0))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromIndexProtoCode(1))
        assertEquals(ContentWarning.MIXED, ContentWarning.fromIndexProtoCode(2))
        assertEquals(ContentWarning.NSFW, ContentWarning.fromIndexProtoCode(3))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromIndexProtoCode(42))

        assertEquals(ContentWarning.SAFE, ContentWarning.fromMetadata(contentWarningCode = 0, legacyNsfwFlag = 1))
        assertEquals(ContentWarning.MIXED, ContentWarning.fromMetadata(contentWarningCode = 1, legacyNsfwFlag = 0))
        assertEquals(ContentWarning.NSFW, ContentWarning.fromMetadata(contentWarningCode = 2, legacyNsfwFlag = 0))
        assertEquals(ContentWarning.NSFW, ContentWarning.fromMetadata(contentWarningCode = null, legacyNsfwFlag = 1))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromMetadata(contentWarningCode = null, legacyNsfwFlag = 0))
        assertEquals(ContentWarning.SAFE, ContentWarning.fromMetadata(contentWarningCode = null, legacyNsfwFlag = null))
    }

    @Test
    fun indexReaderPreservesContentWarningAndComputedFieldsAcrossLegacyAndV2() =
        runBlocking {
            val legacyJson =
                """
                [
                    {"name":"Safe","pkg":"app.safe","apk":"safe.apk","lang":"en","code":1,"version":"1.5.1","nsfw":0},
                    {"name":"Adult","pkg":"app.adult","apk":"adult.apk","lang":"en","code":1,"version":"1.5.1","nsfw":1}
                ]
                """.encodeToByteArray()
            val v2Json =
                """
                {
                    "name": "Demo Store",
                    "contact": {"website": "$root"},
                    "extensionList": {
                        "extensions": [
                            {
                                "name": "Unset",
                                "packageName": "app.unset",
                                "resources": {"apkUrl": "$root/u.apk", "iconUrl": "$root/u.png"},
                                "extensionLib": "1.6",
                                "versionCode": 1,
                                "versionName": "1.6.1",
                                "contentWarning": "CONTENT_WARNING_UNSPECIFIED"
                            },
                            {
                                "name": "Safe",
                                "packageName": "app.safe",
                                "resources": {"apkUrl": "$root/s.apk", "iconUrl": "$root/s.png"},
                                "extensionLib": "1.6",
                                "versionCode": 1,
                                "versionName": "1.6.1",
                                "contentWarning": "CONTENT_WARNING_SAFE"
                            },
                            {
                                "name": "Mixed",
                                "packageName": "app.mixed",
                                "resources": {"apkUrl": "$root/m.apk", "iconUrl": "$root/m.png"},
                                "extensionLib": "1.6",
                                "versionCode": 1,
                                "versionName": "1.6.1",
                                "contentWarning": "CONTENT_WARNING_MIXED"
                            },
                            {
                                "name": "Nsfw",
                                "packageName": "app.nsfw",
                                "resources": {"apkUrl": "$root/n.apk", "iconUrl": "$root/n.png"},
                                "extensionLib": "1.6",
                                "versionCode": 1,
                                "versionName": "1.6.1",
                                "contentWarning": "CONTENT_WARNING_NSFW"
                            }
                        ]
                    }
                }
                """.encodeToByteArray()

            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    when (url) {
                        "$root/index.min.json" -> legacyJson
                        "$root/store.json" -> v2Json
                        else -> error("Unexpected url: $url")
                    }
                }

            val legacyByPkg = reader.resolve("$root/index.min.json").extensions.associateBy { it.pkgName }
            assertEquals(ContentWarning.SAFE, legacyByPkg.getValue("app.safe").contentWarning)
            assertEquals(ContentRating.Everyone, legacyByPkg.getValue("app.safe").contentRating)
            assertFalse(legacyByPkg.getValue("app.safe").isNsfw)
            assertEquals(ContentWarning.NSFW, legacyByPkg.getValue("app.adult").contentWarning)
            assertEquals(ContentRating.Adults, legacyByPkg.getValue("app.adult").contentRating)
            assertTrue(legacyByPkg.getValue("app.adult").isNsfw)

            val v2ByPkg = reader.resolve("$root/store.json").extensions.associateBy { it.pkgName }
            assertEquals(ContentWarning.SAFE, v2ByPkg.getValue("app.unset").contentWarning)
            assertFalse(v2ByPkg.getValue("app.unset").isNsfw)
            assertEquals(ContentWarning.SAFE, v2ByPkg.getValue("app.safe").contentWarning)
            assertEquals(ContentWarning.MIXED, v2ByPkg.getValue("app.mixed").contentWarning)
            assertEquals(ContentRating.Mature, v2ByPkg.getValue("app.mixed").contentRating)
            assertTrue(v2ByPkg.getValue("app.mixed").isNsfw)
            assertEquals(ContentWarning.NSFW, v2ByPkg.getValue("app.nsfw").contentWarning)
            assertEquals(ContentRating.Adults, v2ByPkg.getValue("app.nsfw").contentRating)
            assertTrue(v2ByPkg.getValue("app.nsfw").isNsfw)
        }

    private fun availableExt(
        pkg: String,
        contentWarning: ContentWarning,
    ) = Extension.Available(
        name = pkg,
        pkgName = "app.$pkg",
        versionName = "1.6.1",
        versionCode = 1L,
        libVersion = 1.6,
        lang = "en",
        contentWarning = contentWarning,
        apkName = "$pkg.apk",
        iconUrl = "$root/$pkg.png",
        sources = emptyList(),
        repoUrl = root,
    )

    private fun installedExt(
        pkg: String,
        contentWarning: ContentWarning,
    ) = Extension.Installed(
        name = pkg,
        pkgName = "app.$pkg",
        versionName = "1.6.1",
        versionCode = 1L,
        libVersion = 1.6,
        lang = "en",
        contentWarning = contentWarning,
        pkgFactory = null,
        sources = emptyList(),
        icon = null,
        isShared = true,
    )
}
