package app.akaread.ui.reader.audio

import app.akaread.ui.reader.loader.DirectoryPageLoader
import app.akaread.ui.reader.model.ReaderPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReaderAudioManifestTest {
    @Test
    fun `parses index, range, filename, tracks array, and sfx sidecars with volume and loop overrides`() {
        val indexAndFilenameManifest =
            ReaderAudioManifest.parseBgmJson(
                """
                {
                  "0": "audio/intro.mp3",
                  "2": { "src": "audio/battle.ogg", "volume": 0.6, "loop": false },
                  "005.jpg": { "track": "audio/climax.mp3", "volume": 1.5, "loop": true },
                  "default": { "file": "audio/ambient.mp3", "volume": 0.4 }
                }
                """.trimIndent(),
            )
        assertTrue(indexAndFilenameManifest.hasEntries)

        val page0 = resolvePageAudioState(0, "001.jpg", null, indexAndFilenameManifest)
        assertEquals("audio/intro.mp3", page0.bgmKey)
        assertEquals(1f, page0.bgmVolumeMultiplier, 0.0001f)
        assertTrue(page0.bgmLoop)

        val page1 = resolvePageAudioState(1, "002.jpg", null, indexAndFilenameManifest)
        assertEquals("audio/ambient.mp3", page1.bgmKey)
        assertEquals(0.4f, page1.bgmVolumeMultiplier, 0.0001f)

        val page2 = resolvePageAudioState(2, "003.jpg", null, indexAndFilenameManifest)
        assertEquals("audio/battle.ogg", page2.bgmKey)
        assertEquals(0.6f, page2.bgmVolumeMultiplier, 0.0001f)
        assertFalse(page2.bgmLoop)

        val page4ByName = resolvePageAudioState(4, "chapter1/005.JPG", null, indexAndFilenameManifest)
        assertEquals("audio/climax.mp3", page4ByName.bgmKey)
        assertEquals(1f, page4ByName.bgmVolumeMultiplier, 0.0001f)
        assertTrue(page4ByName.bgmLoop)

        val rangeAndSfxManifest =
            ReaderAudioManifest.parse(
                bgmJson =
                    """
                    {
                      "1-5": "theme.mp3",
                      "6-": { "file": "boss.mp3", "volume": 0.8, "loop": true }
                    }
                    """.trimIndent(),
                sfxJson =
                    """
                    {
                      "2": ["boom.mp3", { "file": "glass.wav", "volume": 0.5 }],
                      "004.jpg": "whoosh.ogg"
                    }
                    """.trimIndent(),
            )
        assertEquals("theme.mp3", resolvePageAudioState(0, "001.jpg", null, rangeAndSfxManifest).bgmKey)
        assertEquals("theme.mp3", resolvePageAudioState(4, "005.jpg", null, rangeAndSfxManifest).bgmKey)
        val bossCue = resolvePageAudioState(5, "006.jpg", null, rangeAndSfxManifest)
        assertEquals("boss.mp3", bossCue.bgmKey)
        assertEquals(0.8f, bossCue.bgmVolumeMultiplier, 0.0001f)

        val page2Sfx = resolvePageAudioState(1, "002.jpg", null, rangeAndSfxManifest).sfxKeys
        assertEquals(listOf("boom.mp3", "glass.wav"), page2Sfx.map { it.trackPath })
        assertEquals(0.5f, page2Sfx[1].volume, 0.0001f)
        assertTrue(resolvePageAudioState(2, "003.jpg", null, rangeAndSfxManifest).sfxKeys.isEmpty())
        assertEquals(
            listOf("whoosh.ogg"),
            resolvePageAudioState(3, "004.jpg", null, rangeAndSfxManifest).sfxKeys.map { it.trackPath },
        )

        val tracksArrayManifest =
            ReaderAudioManifest.parseBgmJson(
                """
                {
                  "tracks": [
                    { "file": "opening.mp3", "startPage": 1, "endPage": 3, "volume": 0.7 },
                    { "file": "interlude.mp3", "pages": [4, 6], "loop": false },
                    { "file": "finale.mp3", "startPage": 7 }
                  ]
                }
                """.trimIndent(),
            )
        assertEquals("opening.mp3", resolvePageAudioState(0, null, null, tracksArrayManifest).bgmKey)
        assertEquals("opening.mp3", resolvePageAudioState(2, null, null, tracksArrayManifest).bgmKey)
        val interlude = resolvePageAudioState(3, null, null, tracksArrayManifest)
        assertEquals("interlude.mp3", interlude.bgmKey)
        assertFalse(interlude.bgmLoop)
        assertNull(resolvePageAudioState(4, null, null, tracksArrayManifest).bgmKey)
        assertEquals("interlude.mp3", resolvePageAudioState(5, null, null, tracksArrayManifest).bgmKey)
        assertEquals("finale.mp3", resolvePageAudioState(9, null, null, tracksArrayManifest).bgmKey)
    }

    @Test
    fun `resilient to malformed json and invalid entries`() {
        val broken = ReaderAudioManifest.parse(bgmJson = "{not valid json", sfxJson = "[123, null")
        assertFalse(broken.hasEntries)
        assertNull(resolvePageAudioState(0, "001.jpg", null, broken).bgmKey)

        val partial =
            ReaderAudioManifest.parseBgmJson(
                """
                {
                  "0": "../escape.mp3",
                  "1": 42,
                  "2": "valid/track.mp3"
                }
                """.trimIndent(),
            )
        assertNull(resolvePageAudioState(0, null, null, partial).bgmKey)
        assertNull(resolvePageAudioState(1, null, null, partial).bgmKey)
        assertEquals("valid/track.mp3", resolvePageAudioState(2, null, null, partial).bgmKey)
    }

    @Test
    fun `rejects path traversal, absolute paths, backslashes, and escapes in directory loader`() =
        runBlocking {
            val rejected =
                listOf(
                    "../secret.mp3",
                    "audio/../../secret.mp3",
                    "/etc/passwd",
                    "foo\\bar.mp3",
                    "theme.mp3\u0000.txt",
                    "file:///etc/passwd",
                    "C:/music/theme.mp3",
                    "",
                    "   ",
                    ".",
                    "..",
                )
            for (badPath in rejected) {
                assertNull("Expected rejection for: $badPath", resolveRelativeAudioPath(badPath))
            }

            assertEquals("theme.mp3", resolveRelativeAudioPath("theme.mp3"))
            assertEquals("audio/sub/theme.ogg", resolveRelativeAudioPath("./audio//sub/theme.ogg"))

            val root = Files.createTempDirectory("akaread_audio_test").toFile()
            try {
                val chapterDir = File(root, "chapter1").apply { mkdirs() }
                val outsideSecret = File(root, "secret.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
                val audioDir = File(chapterDir, "ost").apply { mkdirs() }
                val validTrack = File(audioDir, "theme.mp3").apply { writeBytes(byteArrayOf(4, 5, 6)) }

                val loader = DirectoryPageLoader(chapterDir)
                val dummyPage = ReaderPage(0)

                val resolved = loader.resolveAudioFile(dummyPage, "ost/theme.mp3")
                assertNotNull(resolved)
                assertEquals(validTrack.canonicalPath, resolved!!.canonicalPath)

                assertTrue(outsideSecret.isFile)
                assertNull(loader.resolveAudioFile(dummyPage, "../secret.mp3"))
                assertNull(loader.resolveAudioFile(dummyPage, "/etc/passwd"))
                assertNull(loader.resolveAudioFile(dummyPage, "ost\\theme.mp3"))
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun `page musicKey overrides sidecar bgm and track transitions stay continuous`() {
        val manifest =
            ReaderAudioManifest.parse(
                bgmJson = """{ "0": "local_bgm.mp3", "1": "local_bgm_2.mp3" }""",
                sfxJson = """{ "0": "impact.mp3" }""",
            )

        val overridden =
            resolvePageAudioState(
                pageIndex = 0,
                pageName = "001.jpg",
                pageMusicKey = "https://cdn.example.com/official_ost.mp3",
                manifest = manifest,
            )
        assertEquals("https://cdn.example.com/official_ost.mp3", overridden.bgmKey)
        assertEquals(1f, overridden.bgmVolumeMultiplier, 0.0001f)
        assertTrue(overridden.bgmLoop)
        assertEquals(listOf("impact.mp3"), overridden.sfxKeys.map { it.trackPath })

        val fallback =
            resolvePageAudioState(
                pageIndex = 0,
                pageName = "001.jpg",
                pageMusicKey = "   ",
                manifest = manifest,
            )
        assertEquals("local_bgm.mp3", fallback.bgmKey)

        assertEquals(TrackTransition.KeepPlaying, computeTrackTransition("ost_1.mp3", "ost_1.mp3"))
        assertEquals(TrackTransition.Switch("ost_1.mp3"), computeTrackTransition(null, "ost_1.mp3"))
        assertEquals(TrackTransition.Switch("ost_2.mp3"), computeTrackTransition("ost_1.mp3", "ost_2.mp3"))
        assertEquals(TrackTransition.Stop, computeTrackTransition("ost_1.mp3", null))
        assertEquals(TrackTransition.Stop, computeTrackTransition("ost_1.mp3", "   "))
        assertEquals(TrackTransition.Stop, computeTrackTransition(null, null))
    }
}
