package app.akaread.data.download

import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.ui.reader.audio.resolvePageAudioState
import eu.kanade.tachiyomi.source.model.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloaderOfflineBgmTest {
    private fun page(
        index: Int,
        musicKey: String? = null,
    ) = Page(index = index, url = "/page/$index", imageUrl = "https://img.example/$index.jpg").apply {
        this.musicKey = musicKey
    }

    @Test
    fun `buildOfflineBgmSidecarJson merges contiguous ranges and roundtrips through ReaderAudioManifest`() {
        val pages =
            listOf(
                page(0, "ost-intro"),
                page(1, "ost-intro"),
                page(2, "ost-intro"),
                page(3, null),
                page(4, "ost-intro"),
                page(5, "ost-missing"),
                page(6, "ost-intro"),
                page(7, "ost-battle"),
                page(8, "ost-battle"),
            )
        val trackPaths =
            mapOf(
                "ost-intro" to "audio/aaa111.mp3",
                "ost-battle" to "audio/bbb222.ogg",
            )

        val json = buildOfflineBgmSidecarJson(pages, trackPaths)
        assertTrue(json != null)

        val manifest = ReaderAudioManifest.parseBgmJson(json!!)
        assertTrue(manifest.hasEntries)
        assertEquals(
            listOf(
                "audio/aaa111.mp3" to listOf(0..2),
                "audio/aaa111.mp3" to listOf(4..4),
                "audio/aaa111.mp3" to listOf(6..6),
                "audio/bbb222.ogg" to listOf(7..8),
            ),
            manifest.bgmCues.map { it.trackPath to it.pageRanges },
        )

        assertEquals("audio/aaa111.mp3", resolvePageAudioState(0, null, null, manifest).bgmKey)
        assertEquals("audio/aaa111.mp3", resolvePageAudioState(1, null, null, manifest).bgmKey)
        assertEquals("audio/aaa111.mp3", resolvePageAudioState(2, null, null, manifest).bgmKey)
        assertNull(resolvePageAudioState(3, null, null, manifest).bgmKey)
        assertEquals("audio/aaa111.mp3", resolvePageAudioState(4, null, null, manifest).bgmKey)
        assertNull(resolvePageAudioState(5, null, null, manifest).bgmKey)
        assertEquals("audio/aaa111.mp3", resolvePageAudioState(6, null, null, manifest).bgmKey)
        assertEquals("audio/bbb222.ogg", resolvePageAudioState(7, null, null, manifest).bgmKey)
        assertEquals("audio/bbb222.ogg", resolvePageAudioState(8, null, null, manifest).bgmKey)
    }

    @Test
    fun `buildOfflineBgmSidecarJson preserves zero-based indexing when page 0 has no music and returns null when empty`() {
        val lateStartPages =
            listOf(
                page(0, null),
                page(1, "   "),
                page(2, "ost-late"),
                page(3, "ost-late"),
            )
        val json = buildOfflineBgmSidecarJson(lateStartPages, mapOf("ost-late" to "audio/late.m4a"))
        val manifest = ReaderAudioManifest.parseBgmJson(json!!)

        assertNull(resolvePageAudioState(0, null, null, manifest).bgmKey)
        assertNull(resolvePageAudioState(1, null, null, manifest).bgmKey)
        assertEquals("audio/late.m4a", resolvePageAudioState(2, null, null, manifest).bgmKey)
        assertEquals("audio/late.m4a", resolvePageAudioState(3, null, null, manifest).bgmKey)

        assertNull(buildOfflineBgmSidecarJson(emptyList(), mapOf("a" to "audio/a.mp3")))
        assertNull(buildOfflineBgmSidecarJson(listOf(page(0, "a")), emptyMap()))
        assertNull(buildOfflineBgmSidecarJson(listOf(page(0, null), page(1, "   ")), mapOf("a" to "audio/a.mp3")))
    }

    @Test
    fun `inferAudioExtension resolves mime types, url extensions, and defaults to mp3`() {
        assertEquals("mp3", inferAudioExtension("audio/mpeg"))
        assertEquals("ogg", inferAudioExtension("audio/ogg; codecs=opus"))
        assertEquals("m4a", inferAudioExtension("audio/mp4"))
        assertEquals("wav", inferAudioExtension("audio/x-wav"))
        assertEquals("flac", inferAudioExtension("audio/flac"))
        assertEquals("aac", inferAudioExtension("audio/aac"))
        assertEquals("ogg", inferAudioExtension("application/octet-stream", url = "https://cdn.example/ost/track.OGG?token=1"))
        assertEquals("flac", inferAudioExtension(null, url = "https://cdn.example/stream", musicKey = "tracks/boss.flac#v1"))
        assertEquals("mp3", inferAudioExtension("application/octet-stream", url = "https://cdn.example/stream?id=42"))
    }
}
