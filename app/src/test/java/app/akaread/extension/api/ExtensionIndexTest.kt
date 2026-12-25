package app.akaread.extension.api

import app.akaread.extension.model.RepoMetadata
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.cancellation.CancellationException

class ExtensionIndexTest {
    private val json = Json { explicitNulls = false }
    private val root = "https://example.org"
    private val legacy =
        """
        [
            {"name":"Reader","pkg":"app.reader","apk":"reader.apk","lang":"en","code":4,"version":"1.5.4","nsfw":0},
            {"name":"Future","pkg":"app.next","apk":"next.apk","lang":"en","code":5,"version":"1.8.5","nsfw":0}
        ]
        """.encodeToByteArray()

    @Test
    fun migratesBareHostsWithOnlyALegacyIndex() =
        runBlocking {
            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    if (url == "$root/index.min.json") legacy else error("No file")
                }
            val index = reader.resolve(root)
            assertEquals("$root/index.min.json", index.url)
            val entry = index.extensions.single()
            assertEquals("$root/icon/app.reader.png", entry.iconUrl)
            assertEquals(root, entry.repoUrl)
        }

    @Test
    fun followsPointersToCompressedStoresAndSelectsTheNewestPackage() =
        runBlocking {
            // Independent wire fixture with field 101 containing app.reader (API 1.6, version code 9).
            val bytes =
                Base64.getDecoder().decode(
                    "qgZcCloKBlJlYWRlchIKYXBwLnJlYWRlcho2ChlodHRwczovL2V4YW1wbGUub3JnL2EuYXBr" +
                        "EhlodHRwczovL2V4YW1wbGUub3JnL2EucG5nIgMxLjYoCTIFMS42Ljk=",
                )
            val compressed = ByteArrayOutputStream()
            GZIPOutputStream(compressed).use { it.write(bytes) }
            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    when (url) {
                        "$root/repo.json" ->
                            """{"index_v2":"$root/store","meta":{"name":"Demo","website":"$root"}}""".encodeToByteArray()
                        "$root/store" -> compressed.toByteArray()
                        "$root/old/index.min.json" -> legacy
                        else -> error("No file")
                    }
                }
            val store = reader.resolve("$root/repo.json")
            val older = reader.resolve("$root/old/index.min.json")
            assertEquals("Demo", store.metadata?.name)
            assertEquals("$root/store", store.url)
            val newest = (older.extensions + store.extensions).newestByPackage().single()
            assertEquals(9L, newest.versionCode)
            assertEquals("$root/a.apk", newest.apkName)
            assertEquals(newest, (store.extensions + older.extensions).newestByPackage().single())
        }

    @Test
    fun rejectsCyclesAndDoesNotRetryCancellation() {
        var calls = 0
        val reader =
            ExtensionIndexReader(json, ProtoBuf) { url ->
                calls++
                """{"index_v2":"$url"}""".encodeToByteArray()
            }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { reader.resolve("$root/repo.json") } }
        assertEquals(1, calls)
        val cancelled =
            ExtensionIndexReader(json, ProtoBuf) {
                calls++
                throw CancellationException()
            }
        assertThrows(CancellationException::class.java) { runBlocking { cancelled.resolve(root) } }
        assertEquals(2, calls)
    }

    @Test
    fun abortsDirectoryProbesOnTransportFailuresWhileContinuingOn404403AndParseMisses() =
        runBlocking {
            val timeoutAttempts = mutableListOf<String>()
            val stalledReader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    timeoutAttempts += url
                    throw java.io.IOException("connect failed", java.net.SocketTimeoutException("timed out"))
                }
            assertThrows(java.io.IOException::class.java) { runBlocking { stalledReader.resolve("$root/dir") } }
            assertEquals(listOf("$root/dir"), timeoutAttempts)

            val serverErrorAttempts = mutableListOf<String>()
            val unavailableReader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    serverErrorAttempts += url
                    throw HttpException(503)
                }
            assertThrows(HttpException::class.java) { runBlocking { unavailableReader.resolve("$root/dir") } }
            assertEquals(listOf("$root/dir"), serverErrorAttempts)

            val fallbackAttempts = mutableListOf<String>()
            val fallbackReader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    fallbackAttempts += url
                    when (url) {
                        "$root/dir" -> "<html>directory listing</html>".encodeToByteArray()
                        "$root/dir/repo.json" -> throw HttpException(404)
                        "$root/dir/index.min.json" -> legacy
                        else -> throw HttpException(403)
                    }
                }
            val resolved = fallbackReader.resolve("$root/dir")
            assertEquals("$root/dir/index.min.json", resolved.url)
            assertEquals(listOf("$root/dir", "$root/dir/repo.json", "$root/dir/index.min.json"), fallbackAttempts)
        }

    @Test
    fun decodesProtobufV2MetadataAndExternalExtensionLists() =
        runBlocking {
            val extMsg =
                protoMessage {
                    writeString(1, "Reader")
                    writeString(2, "app.reader")
                    writeBytes(
                        3,
                        protoMessage {
                            writeString(1, "$root/reader.apk")
                            writeString(2, "$root/reader.png")
                        },
                    )
                    writeString(4, "1.6")
                    writeVarintField(5, 11L)
                    writeString(6, "1.6.11")
                    writeVarintField(7, 2L)
                    writeBytes(
                        8,
                        protoMessage {
                            writeVarintField(1, 42L)
                            writeString(2, "ReaderSrc")
                            writeString(3, "en")
                            writeString(4, "$root/src")
                        },
                    )
                }
            val listProto = protoMessage { writeBytes(1, extMsg) }
            val inlineStore =
                protoMessage {
                    writeString(1, "Official Store")
                    writeString(2, "Official")
                    writeString(3, "sha256:deadbeef")
                    writeBytes(
                        4,
                        protoMessage {
                            writeString(1, "$root/home")
                            writeString(2, "https://discord.gg/demo")
                        },
                    )
                    writeString(5, "$root/icon.png")
                    writeBytes(101, listProto)
                }
            val externalPbStore =
                protoMessage {
                    writeString(1, "External PB")
                    writeString(2, "ExtPB")
                    writeString(3, "sha256:cafebabe")
                    writeBytes(4, protoMessage { writeString(1, "$root/pb") })
                    writeString(5, "$root/pb-icon.png")
                    writeString(102, "$root/list.pb.gz")
                }
            val externalJsonStore =
                protoMessage {
                    writeString(1, "External JSON")
                    writeBytes(4, protoMessage { writeString(1, "$root/json") })
                    writeString(102, "$root/list.json.gz")
                }
            val loopStore =
                protoMessage {
                    writeString(1, "Loop")
                    writeBytes(4, protoMessage { writeString(1, "$root/loop") })
                    writeString(102, "$root/loop.pb")
                }
            val jsonList =
                """
                {
                    "extensions": [
                        {
                            "name": "JsonExt",
                            "packageName": "app.json",
                            "resources": {
                                "apkUrl": "$root/json.apk",
                                "iconUrl": "$root/json.png"
                            },
                            "extensionLib": "1.6",
                            "versionCode": 3,
                            "versionName": "1.6.3",
                            "contentWarning": "CONTENT_WARNING_SAFE",
                            "sources": [
                                {
                                    "id": 99,
                                    "name": "JsonSrc",
                                    "language": "ja",
                                    "homeUrl": "$root/j"
                                }
                            ]
                        }
                    ]
                }
                """.encodeToByteArray()

            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    when (url) {
                        "$root/inline.pb" -> inlineStore
                        "$root/ext-pb.pb" -> externalPbStore
                        "$root/list.pb.gz" -> listProto.gzip()
                        "$root/ext-json.pb" -> externalJsonStore
                        "$root/list.json.gz" -> jsonList.gzip()
                        "$root/loop.pb" -> loopStore
                        else -> error("Unexpected url: $url")
                    }
                }

            val inline = reader.resolve("$root/inline.pb")
            assertEquals("Official Store", inline.metadata?.name)
            assertEquals("Official", inline.metadata?.badgeLabel)
            assertEquals("sha256:deadbeef", inline.metadata?.signingKey)
            assertEquals("$root/home", inline.metadata?.website)
            assertEquals("https://discord.gg/demo", inline.metadata?.discordUrl)
            assertEquals("$root/icon.png", inline.metadata?.iconUrl)
            val inlineExt = inline.extensions.single()
            assertEquals("app.reader", inlineExt.pkgName)
            assertEquals(11L, inlineExt.versionCode)
            assertTrue(inlineExt.isNsfw)
            assertEquals("en", inlineExt.lang)
            assertEquals(42L, inlineExt.sources.single().id)

            val extPb = reader.resolve("$root/ext-pb.pb")
            assertEquals("$root/ext-pb.pb", extPb.url)
            assertEquals("External PB", extPb.metadata?.name)
            assertEquals("ExtPB", extPb.metadata?.badgeLabel)
            assertEquals("sha256:cafebabe", extPb.metadata?.signingKey)
            assertEquals("$root/pb-icon.png", extPb.metadata?.iconUrl)
            assertEquals("app.reader", extPb.extensions.single().pkgName)

            val extJson = reader.resolve("$root/ext-json.pb")
            assertEquals("$root/ext-json.pb", extJson.url)
            val jsonExt = extJson.extensions.single()
            assertEquals("app.json", jsonExt.pkgName)
            assertEquals("ja", jsonExt.lang)
            assertFalse(jsonExt.isNsfw)

            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { reader.resolve("$root/loop.pb") }
            }
            Unit
        }

    @Test
    fun decodesJsonV2StoresAndGzippedPayloads() =
        runBlocking {
            val inlineV2Json =
                """
                {
                    "name": "Json Store",
                    "badgeLabel": "Verified",
                    "signingKey": "sha256:1234",
                    "contact": {
                        "website": "$root/site",
                        "discord": "https://discord.gg/json"
                    },
                    "iconUrl": "$root/store.png",
                    "extensionList": {
                        "extensions": [
                            {
                                "name": "Tachiyomi: Mixed",
                                "packageName": "app.mixed",
                                "resources": {
                                    "apkUrl": "$root/mixed.apk",
                                    "iconUrl": "$root/mixed.png"
                                },
                                "extensionLib": "1.6",
                                "versionCode": 7,
                                "versionName": "1.6.7",
                                "contentWarning": "CONTENT_WARNING_MIXED",
                                "sources": [
                                    {"id": 1, "name": "One", "language": "en", "homeUrl": "$root/1"},
                                    {"id": 2, "name": "Two", "language": "es", "homeUrl": "$root/2"}
                                ]
                            }
                        ]
                    }
                }
                """.encodeToByteArray()
            val pointerV2Json =
                """
                {
                    "name": "Pointer Store",
                    "badgeLabel": "Mirror",
                    "signingKey": "sha256:5678",
                    "contact": {"website": "$root/mirror"},
                    "extensionListUrl": "$root/ext-list.json"
                }
                """.encodeToByteArray()
            val externalList =
                """
                {
                    "extensions": [
                        {
                            "name": "SafeExt",
                            "packageName": "app.safe",
                            "resources": {
                                "apkUrl": "$root/safe.apk",
                                "iconUrl": "$root/safe.png"
                            },
                            "extensionLib": "1.6",
                            "versionCode": 2,
                            "versionName": "1.6.2",
                            "contentWarning": "CONTENT_WARNING_SAFE",
                            "sources": [
                                {"id": 5, "name": "Safe", "language": "en", "homeUrl": "$root/s"}
                            ]
                        }
                    ]
                }
                """.encodeToByteArray()

            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    when (url) {
                        "$root/store.json" -> inlineV2Json
                        "$root/pointer.json.gz" -> pointerV2Json.gzip()
                        "$root/ext-list.json" -> externalList
                        else -> error("Unexpected url: $url")
                    }
                }

            val inline = reader.resolve("$root/store.json")
            assertEquals("Json Store", inline.metadata?.name)
            assertEquals("Verified", inline.metadata?.badgeLabel)
            assertEquals("sha256:1234", inline.metadata?.signingKey)
            assertEquals("$root/store.png", inline.metadata?.iconUrl)
            assertEquals("https://discord.gg/json", inline.metadata?.discordUrl)
            val ext = inline.extensions.single()
            assertEquals("Mixed", ext.name)
            assertEquals("all", ext.lang)
            assertTrue(ext.isNsfw)

            val pointer = reader.resolve("$root/pointer.json.gz")
            assertEquals("$root/pointer.json.gz", pointer.url)
            assertEquals("Pointer Store", pointer.metadata?.name)
            assertEquals("Mirror", pointer.metadata?.badgeLabel)
            assertEquals("sha256:5678", pointer.metadata?.signingKey)
            assertFalse(pointer.extensions.single().isNsfw)
            assertEquals("app.safe", pointer.extensions.single().pkgName)
        }

    @Test
    fun deserializesLegacyRepoMetadataWithDefaultsAndRoundTripsNewFields() {
        val defaultJson = Json
        val legacyMap =
            defaultJson.decodeFromString<Map<String, RepoMetadata>>(
                """{"$root/repo.json":{"name":"Legacy","website":"$root"}}""",
            )
        val legacyMeta = legacyMap.getValue("$root/repo.json")
        assertEquals("Legacy", legacyMeta.name)
        assertEquals(root, legacyMeta.website)
        assertNull(legacyMeta.discordUrl)
        assertNull(legacyMeta.iconUrl)
        assertEquals("", legacyMeta.badgeLabel)
        assertEquals("", legacyMeta.signingKey)

        val fullMeta =
            RepoMetadata(
                name = "Modern",
                website = "$root/modern",
                discordUrl = "https://discord.gg/modern",
                iconUrl = "$root/icon.png",
                badgeLabel = "Official",
                signingKey = "sha256:abcd",
            )
        val encoded = defaultJson.encodeToString(mapOf("$root/store" to fullMeta))
        val decoded = defaultJson.decodeFromString<Map<String, RepoMetadata>>(encoded)
        assertEquals(fullMeta, decoded.getValue("$root/store"))
    }

    @Test
    fun retainsSigningKeyMetadataWithoutWebsiteNormalizesV2LanguagesAndResolvesRelativeUrls() =
        runBlocking {
            val v2StoreJson =
                """
                {
                    "signingKey": "sha256:0123456789abcdef",
                    "extensionListUrl": "lists/ext.json"
                }
                """.encodeToByteArray()
            val v2ListJson =
                """
                {
                    "extensions": [
                        {
                            "name": "MultiLang",
                            "packageName": "app.multi",
                            "resources": {
                                "apkUrl": "apk/multi.apk",
                                "iconUrl": "/icons/multi.png"
                            },
                            "extensionLib": "1.7",
                            "versionCode": 10,
                            "versionName": "1.7.10",
                            "sources": [
                                {"id": 1, "name": "AllSrc", "language": "mul", "homeUrl": "$root/all"}
                            ]
                        },
                        {
                            "name": "Undetermined",
                            "packageName": "app.und",
                            "resources": {
                                "apkUrl": "../shared/und.apk",
                                "iconUrl": ""
                            },
                            "extensionLib": "1.7",
                            "versionCode": 2,
                            "versionName": "1.7.2",
                            "sources": [
                                {"id": 2, "name": "UndSrc", "language": "und", "homeUrl": "$root/und"},
                                {"id": 3, "name": "BlankSrc", "language": "", "homeUrl": "$root/blank"}
                            ]
                        },
                        {
                            "name": "Regional",
                            "packageName": "app.regional",
                            "resources": {
                                "apkUrl": "https://cdn.example.org/regional.apk",
                                "iconUrl": "https://cdn.example.org/regional.png"
                            },
                            "extensionLib": "1.7",
                            "versionCode": 4,
                            "versionName": "1.7.4",
                            "sources": [
                                {"id": 4, "name": "ZhSrc", "language": "zh-Hans", "homeUrl": "$root/zh"}
                            ]
                        }
                    ]
                }
                """.encodeToByteArray()

            val reader =
                ExtensionIndexReader(json, ProtoBuf) { url ->
                    when (url) {
                        "$root/v2/store.json" -> v2StoreJson
                        "$root/v2/lists/ext.json" -> v2ListJson
                        else -> error("Unexpected url: $url")
                    }
                }

            val index = reader.resolve("$root/v2/store.json")
            assertEquals("sha256:0123456789abcdef", index.metadata?.signingKey)
            assertEquals("", index.metadata?.name)
            assertEquals("", index.metadata?.website)

            val byPkg = index.extensions.associateBy { it.pkgName }

            val multi = byPkg.getValue("app.multi")
            assertEquals("all", multi.lang)
            assertEquals("all", multi.sources.single().lang)
            assertEquals("$root/v2/apk/multi.apk", multi.apkName)
            assertEquals("$root/icons/multi.png", multi.iconUrl)

            val und = byPkg.getValue("app.und")
            assertEquals("other", und.lang)
            assertEquals(listOf("other", "other"), und.sources.map { it.lang })
            assertEquals("$root/shared/und.apk", und.apkName)
            assertEquals("", und.iconUrl)

            val regional = byPkg.getValue("app.regional")
            assertEquals("zh-Hans", regional.lang)
            assertEquals("zh-Hans", regional.sources.single().lang)
            assertEquals("https://cdn.example.org/regional.apk", regional.apkName)
            assertEquals("https://cdn.example.org/regional.png", regional.iconUrl)
        }

    private fun protoMessage(block: ByteArrayOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().apply(block).toByteArray()

    private fun ByteArrayOutputStream.writeVarint(value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7fL.inv()) == 0L) {
                write(v.toInt())
                return
            }
            write((v.toInt() and 0x7f) or 0x80)
            v = v ushr 7
        }
    }

    private fun ByteArrayOutputStream.writeTag(
        fieldNumber: Int,
        wireType: Int,
    ) {
        writeVarint(((fieldNumber shl 3) or wireType).toLong())
    }

    private fun ByteArrayOutputStream.writeVarintField(
        fieldNumber: Int,
        value: Long,
    ) {
        writeTag(fieldNumber, 0)
        writeVarint(value)
    }

    private fun ByteArrayOutputStream.writeBytes(
        fieldNumber: Int,
        value: ByteArray,
    ) {
        writeTag(fieldNumber, 2)
        writeVarint(value.size.toLong())
        write(value)
    }

    private fun ByteArrayOutputStream.writeString(
        fieldNumber: Int,
        value: String,
    ) {
        writeBytes(fieldNumber, value.encodeToByteArray())
    }

    private fun ByteArray.gzip(): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(this) }
        return out.toByteArray()
    }
}
