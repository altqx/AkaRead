package app.akaread.data.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class YomitanDictionaryStoreTest {
    @Test
    fun streamsStructuredJitendexGlossariesWithContentTextPrecedenceAndEscapes() {
        val zipBytes =
            buildZipBytes(
                linkedMapOf(
                    "index.json" to """{"title":"Jitendex","format":3,"revision":"2026-04","author":"Test"}""",
                    "term_bank_1.json" to
                        """
                        [
                          [
                            "食べる",
                            "たべる",
                            "v1 vt",
                            "v1",
                            120,
                            [
                              {
                                "type": "structured-content",
                                "content": {
                                  "tag": "div",
                                  "data": {"content": "glossary"},
                                  "style": {"marginLeft": 1},
                                  "content": [
                                    {"tag": "ul", "content": [
                                      {"tag": "li", "content": "to eat \"food\"\nline2"},
                                      {"tag": "li", "content": "\u3042\u3044\u3046"},
                                      {"tag": "li", "content": "   "}
                                    ]}
                                  ]
                                }
                              }
                            ],
                            1,
                            ""
                          ],
                          [
                            "優先",
                            "ゆうせん",
                            "n vs",
                            "",
                            80,
                            [
                              {"text": "fallback-first", "content": "content-wins"},
                              {"content": "content-first", "text": "fallback-ignored"},
                              {"text": "only-text-used"},
                              {"text": "cleared-by-null-content", "content": null}
                            ],
                            2,
                            ""
                          ],
                          ["短すぎ", "みじかすぎ"],
                          "non-tuple-ignored",
                          ["", "empty-expr-ignored", "n", "", 1, ["ignored"], 3, ""]
                        ]
                        """.trimIndent(),
                ),
            )

        val store = YomitanDictionaryStore()
        val meta = store.importZipStream(ByteArrayInputStream(zipBytes))
        assertEquals("Jitendex", meta.title)
        assertEquals(2, store.termCount)

        val taberu = store.lookupLongestPrefix("たべる")
        assertNotNull(taberu)
        val taberuEntry = taberu!!.entries.single()
        assertEquals("食べる", taberuEntry.expression)
        assertEquals("たべる", taberuEntry.reading)
        assertEquals(listOf("v1", "vt"), taberuEntry.definitionTags)
        assertEquals("v1", taberuEntry.rules)
        assertEquals(120, taberuEntry.score)
        assertEquals(listOf("to eat \"food\"\nline2", "あいう"), taberuEntry.glossary)
        assertEquals("Jitendex", taberuEntry.dictionaryTitle)

        val yusen = store.lookupLongestPrefix("優先順位")
        assertNotNull(yusen)
        assertEquals(
            listOf("content-wins", "content-first", "only-text-used"),
            yusen!!.entries.single().glossary,
        )
    }

    @Test
    fun supportsIndexJsonAfterTermBanksAndAtomicReimportAndRejectsInvalidZips() {
        val reversedZip =
            buildZipBytes(
                linkedMapOf(
                    "term_bank_1.json" to """[["本","ほん","n","",50,["book"],1,""]]""",
                    "../term_bank_2.json" to """[["悪","あく","n","",10,["traversal"],2,""]]""",
                    "index.json" to """{"title":"ReversedDict","format":3}""",
                ),
            )

        val store = YomitanDictionaryStore()
        val meta = store.importZipStream(ByteArrayInputStream(reversedZip))
        assertEquals("ReversedDict", meta.title)
        assertEquals(1, store.termCount)
        val book = store.lookupLongestPrefix("本")
        assertNotNull(book)
        assertEquals("ReversedDict", book!!.entries.single().dictionaryTitle)
        assertNull(store.lookupLongestPrefix("悪"))

        val secondDictZip =
            buildZipBytes(
                linkedMapOf(
                    "index.json" to """{"title":"SecondDict","format":3}""",
                    "term_bank_1.json" to """[["本","ほん","n","",99,["origin","main"],1,""]]""",
                ),
            )
        store.importZipStream(ByteArrayInputStream(secondDictZip))
        assertEquals(2, store.termCount)
        assertEquals(listOf(99, 50), store.lookupLongestPrefix("本")!!.entries.map { it.score })

        val missingIndexZip =
            buildZipBytes(
                linkedMapOf("term_bank_1.json" to """[["猫","ねこ","n","",10,["cat"],1,""]]"""),
            )
        try {
            store.importZipStream(ByteArrayInputStream(missingIndexZip))
            fail("Expected IOException when index.json is missing")
        } catch (_: IOException) {
        }

        val malformedZip =
            buildZipBytes(
                linkedMapOf(
                    "index.json" to """{"title":"BrokenDict","format":3}""",
                    "term_bank_1.json" to """[["壊","こわ","n","",10,["unterminated""",
                ),
            )
        try {
            store.importZipStream(ByteArrayInputStream(malformedZip))
            fail("Expected IOException for truncated term bank")
        } catch (_: IOException) {
        }

        assertEquals(2, store.termCount)
        assertEquals(2, store.loadedDictionaries.size)

        val replacementZip =
            buildZipBytes(
                linkedMapOf(
                    "index.json" to """{"title":"ReversedDict","format":3}""",
                    "term_bank_1.json" to """[["犬","いぬ","n","",70,["dog"],1,""]]""",
                ),
            )
        store.importZipStream(ByteArrayInputStream(replacementZip))
        assertEquals(2, store.termCount)
        assertEquals(1, store.lookupLongestPrefix("本")!!.entries.size)
        assertEquals("SecondDict", store.lookupLongestPrefix("本")!!.entries.single().dictionaryTitle)
        assertEquals("dog", store.lookupLongestPrefix("犬")!!.entries.single().glossary.single())
    }

    @Test
    fun streamsMultiBankDictionaryAndPreservesAllEntries() {
        val entries = LinkedHashMap<String, String>()
        entries["index.json"] = """{"title":"BulkDict","format":3,"revision":"1"}"""
        var id = 0
        for (bank in 1..5) {
            val sb = StringBuilder(64 * 1024)
            sb.append('[')
            for (i in 0 until 2_000) {
                if (i > 0) sb.append(',')
                sb
                    .append("[\"語")
                    .append(id)
                    .append("\",\"ご")
                    .append(id)
                    .append("\",\"n\",\"\",")
                    .append(id % 100)
                    .append(",[{\"type\":\"structured-content\",\"content\":{\"tag\":\"div\",\"content\":[{\"tag\":\"li\",\"content\":\"sense ")
                    .append(id)
                    .append("\"}]}}],")
                    .append(id)
                    .append(",\"\"]")
                id++
            }
            sb.append(']')
            entries["term_bank_$bank.json"] = sb.toString()
        }

        val store = YomitanDictionaryStore()
        store.importZipStream(ByteArrayInputStream(buildZipBytes(entries)))
        assertEquals(10_000, store.termCount)
        val first = store.lookupLongestPrefix("語0")
        val last = store.lookupLongestPrefix("ご9999")
        assertNotNull(first)
        assertNotNull(last)
        assertEquals(listOf("sense 0"), first!!.entries.single().glossary)
        assertEquals(listOf("sense 9999"), last!!.entries.single().glossary)
        assertTrue(store.loadedDictionaries.single().title == "BulkDict")
    }

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
