package eu.kanade.tachiyomi.extension.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
            {"name":"Future","pkg":"app.next","apk":"next.apk","lang":"en","code":5,"version":"1.7.5","nsfw":0}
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
}
