package app.akaread.data.metadata

import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import app.akaread.ui.reader.settings.ReadingModeType
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.xml.parsers.DocumentBuilderFactory

class ComicInfoTest {
    private class FakeManga : SManga {
        override var url = "/manga/1"
        override var title = "Series"
        override var artist: String? = null
        override var author: String? = null
        override var description: String? = null
        override var genre: String? = null
        override var status = SManga.UNKNOWN
        override var thumbnail_url: String? = null
        override var update_strategy = UpdateStrategy.ALWAYS_UPDATE
        override var initialized = true
        override var memo = JsonObject(emptyMap())
    }

    private fun chapter(block: SChapter.() -> Unit = {}): SChapter =
        SChapterImpl().apply {
            url = "/chapter/1"
            name = "Chapter 1"
            block()
        }

    private fun parseDom(xml: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(xml.byteInputStream())
            .documentElement

    private fun Element.child(name: String): Element? {
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.localName == name) return node
        }
        return null
    }

    @Test
    fun mapsMangaAndChapterFields() {
        val manga =
            FakeManga().apply {
                title = "One Piece"
                author = "Oda Eiichiro"
                artist = "Oda"
                description = "Pirates"
                genre = "Action,Adventure , ,Comedy"
                status = SManga.ONGOING
            }
        val uploaded = LocalDateTime.of(2024, 3, 9, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val chapter =
            chapter {
                name = "Vol. 02 Romance Dawn"
                chapter_number = 12.5f
                scanlator = "Team A & Team B & Team A"
                date_upload = uploaded
            }

        val info =
            getComicInfo(
                manga,
                chapter,
                urls = listOf("https://tracker/1", " ", "https://source/ch/1", "https://tracker/1"),
                categories = listOf("Reading", " Favs "),
                sourceName = "MangaDex",
                zone = ZoneOffset.UTC,
                language = "en",
                readingModeType = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                seriesType = Manga.TYPE_MANGA,
                ageRating = "Teen",
            )

        assertEquals("Vol. 02 Romance Dawn", info.title)
        assertEquals("One Piece", info.series)
        assertEquals("12.5", info.number)
        assertEquals("2", info.volume)
        assertEquals("Pirates", info.summary)
        assertEquals("Oda Eiichiro", info.writer)
        assertEquals("Oda", info.penciller)
        assertEquals("Team A, Team B", info.translator)
        assertEquals("Action, Adventure, Comedy", info.genre)
        assertEquals("https://tracker/1 https://source/ch/1", info.web)
        assertEquals("en", info.language)
        assertEquals("YesAndRightToLeft", info.manga)
        assertEquals("Teen", info.ageRating)
        assertEquals("Ongoing", info.publishingStatus)
        assertEquals("Reading, Favs", info.categories)
        assertEquals("MangaDex", info.source)
        assertEquals(2024, info.year)
        assertEquals(3, info.month)
        assertEquals(9, info.day)
    }

    @Test
    fun leavesOutUnknownValues() {
        val info =
            getComicInfo(
                FakeManga(),
                chapter { chapter_number = -1f },
                emptyList(),
                null,
                null,
                language = "other",
            )

        assertNull(info.number)
        assertNull(info.volume)
        assertNull(info.summary)
        assertNull(info.writer)
        assertNull(info.translator)
        assertNull(info.genre)
        assertNull(info.web)
        assertNull(info.language)
        assertNull(info.manga)
        assertNull(info.ageRating)
        assertNull(info.categories)
        assertNull(info.year)
        assertEquals("Unknown", info.publishingStatus)

        val xml = info.toXml()
        assertFalse(xml.contains("<Number"))
        assertFalse(xml.contains("<Volume"))
        assertFalse(xml.contains("<Web"))
        assertFalse(xml.contains("<LanguageISO"))
        assertFalse(xml.contains("<Manga"))
        assertFalse(xml.contains("<AgeRating"))
        assertFalse(xml.contains("Categories"))
        assertFalse(xml.contains("SourceMihon"))
    }

    @Test
    fun formatsWholeChapterNumbersWithoutDecimals() {
        assertEquals("12", getComicInfo(FakeManga(), chapter { chapter_number = 12f }, emptyList(), null, null).number)
        assertEquals("0", getComicInfo(FakeManga(), chapter { chapter_number = 0f }, emptyList(), null, null).number)
        assertEquals("0.0001", getComicInfo(FakeManga(), chapter { chapter_number = 0.0001f }, emptyList(), null, null).number)
    }

    @Test
    fun writesMihonCompatibleXml() {
        val xml =
            ComicInfo(
                title = "Ch 1",
                series = "Series",
                number = "1",
                volume = "2",
                language = "ja",
                manga = "YesAndRightToLeft",
                ageRating = "Mature 17+",
                publishingStatus = "Completed",
                categories = "A, B",
                source = "Src",
            ).toXml()

        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"))
        val root = parseDom(xml)
        assertEquals("ComicInfo", root.localName)
        assertEquals("Ch 1", root.child("Title")!!.textContent)
        assertEquals("Series", root.child("Series")!!.textContent)
        assertEquals("1", root.child("Number")!!.textContent)
        assertEquals("2", root.child("Volume")!!.textContent)
        assertEquals("ja", root.child("LanguageISO")!!.textContent)
        assertEquals("YesAndRightToLeft", root.child("Manga")!!.textContent)
        assertEquals("Mature 17+", root.child("AgeRating")!!.textContent)

        val orderedNames =
            (0 until root.childNodes.length)
                .map { root.childNodes.item(it) }
                .filterIsInstance<Element>()
                .map { it.localName }
        assertEquals(
            listOf(
                "Title",
                "Series",
                "Number",
                "Volume",
                "LanguageISO",
                "Manga",
                "AgeRating",
                "PublishingStatusTachiyomi",
                "Categories",
                "SourceMihon",
            ),
            orderedNames,
        )

        val status = root.child("PublishingStatusTachiyomi")!!
        assertEquals("ty", status.prefix)
        assertEquals("http://www.w3.org/2001/XMLSchema", status.namespaceURI)
        assertEquals("Completed", status.textContent)
        assertEquals("ty", root.child("Categories")!!.prefix)
        assertEquals("mh", root.child("SourceMihon")!!.prefix)
    }

    @Test
    fun escapesMarkupAndDropsInvalidCharacters() {
        val nasty = "Tom & Jerry <b>\"quoted\"</b> it's ]]> done\u0000\u0008\u001F\uFFFE\uD800 tab\tnew\nline \uD83D\uDE00"
        val xml = ComicInfo(title = nasty, summary = "a\r\nb").toXml()

        assertFalse(xml.contains("<b>"))
        assertFalse(xml.contains("]]>"))
        assertTrue(xml.contains("Tom &amp; Jerry &lt;b&gt;&quot;quoted&quot;&lt;/b&gt; it&apos;s"))

        // Round trips through a strict XML parser with only the unrepresentable characters gone
        val root = parseDom(xml)
        assertEquals(
            "Tom & Jerry <b>\"quoted\"</b> it's ]]> done tab\tnew\nline \uD83D\uDE00",
            root.child("Title")!!.textContent,
        )
        assertEquals("a\r\nb", root.child("Summary")!!.textContent)
    }

    @Test
    fun parsesWhatItWrites() {
        val original =
            ComicInfo(
                title = "Ch <1>",
                series = "S & S",
                number = "3.5",
                volume = "1.5",
                summary = "Line\nTwo",
                year = 2020,
                month = 1,
                day = 31,
                writer = "W",
                penciller = "P",
                translator = "T1, T2",
                genre = "Action, Drama",
                web = "https://a https://b",
                language = "pt-BR",
                manga = "YesAndRightToLeft",
                ageRating = "Teen",
                publishingStatus = "On hiatus",
                categories = "Cat",
                source = "Src",
            )

        assertEquals(original, ComicInfo.parse(original.toXml().byteInputStream()))
    }

    @Test
    fun parsesMihonOutputAndIgnoresUnknownElements() {
        val xml =
            """
            <?xml version='1.0' encoding='UTF-8' ?>
            <ComicInfo xmlns:xsd="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <Title>Chapter 5</Title>
              <Series>Mihon Series</Series>
              <Volume>2</Volume>
              <Genre>Action, Comedy</Genre>
              <PageCount>24</PageCount>
              <LanguageISO>ja</LanguageISO>
              <Manga>YesAndRightToLeft</Manga>
              <Writer></Writer>
              <ty:PublishingStatusTachiyomi xmlns:ty="http://www.w3.org/2001/XMLSchema">Completed</ty:PublishingStatusTachiyomi>
            </ComicInfo>
            """.trimIndent()

        val info = ComicInfo.parse(xml.byteInputStream())
        assertNotNull(info)
        assertEquals("Chapter 5", info!!.title)
        assertEquals("Mihon Series", info.series)
        assertEquals("2", info.volume)
        assertEquals("ja", info.language)
        assertEquals("YesAndRightToLeft", info.manga)
        assertNull(info.writer)
        assertEquals("Completed", info.publishingStatus)

        val manga = MangaImpl().apply { author = "Kept" }
        manga.copyFromComicInfo(info)
        assertEquals("Mihon Series", manga.title)
        assertEquals("Kept", manga.author)
        assertEquals("Action, Comedy", manga.genre)
        assertEquals(SManga.COMPLETED, manga.status)
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, manga.readingModeType)
        assertEquals(0, manga.orientationType)
    }

    @Test
    fun handlesLegacyXmlAndReadingDirectionMapping() {
        val legacyXml =
            """
            <ComicInfo>
              <Title>Legacy Ch 1</Title>
              <Series>Old Series</Series>
            </ComicInfo>
            """.trimIndent()

        val legacy = ComicInfo.parse(legacyXml.byteInputStream())
        assertNotNull(legacy)
        assertEquals("Legacy Ch 1", legacy!!.title)
        assertNull(legacy.volume)
        assertNull(legacy.language)
        assertNull(legacy.manga)
        assertNull(legacy.ageRating)

        assertEquals(
            "YesAndRightToLeft",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.RIGHT_TO_LEFT.flagValue, Manga.TYPE_COMIC),
        )
        assertEquals(
            "Yes",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.WEBTOON.flagValue, Manga.TYPE_MANGA),
        )
        assertEquals(
            "Yes",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.LEFT_TO_RIGHT.flagValue, Manga.TYPE_MANGA),
        )
        assertEquals(
            "No",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.LEFT_TO_RIGHT.flagValue, Manga.TYPE_COMIC),
        )
        assertEquals(
            "YesAndRightToLeft",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.DEFAULT.flagValue, Manga.TYPE_MANGA),
        )
        assertEquals(
            "Yes",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.DEFAULT.flagValue, Manga.TYPE_MANHWA),
        )
        assertEquals(
            "No",
            ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.DEFAULT.flagValue, Manga.TYPE_COMIC),
        )
        assertNull(ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.DEFAULT.flagValue, null))

        val explicitManga = MangaImpl().apply { viewer_flags = ReadingModeType.WEBTOON.flagValue }
        explicitManga.copyFromComicInfo(ComicInfo(manga = "No"))
        assertEquals(ReadingModeType.WEBTOON.flagValue, explicitManga.readingModeType)

        val unsetComic = MangaImpl()
        unsetComic.copyFromComicInfo(ComicInfo(manga = "No"))
        assertEquals(ReadingModeType.LEFT_TO_RIGHT.flagValue, unsetComic.readingModeType)
        assertEquals(0, unsetComic.orientationType)
    }

    @Test
    fun parsesMultipleTranslatorsAndVolumeNumbers() {
        val multiTagXml =
            """
            <ComicInfo>
              <Title>Ch 7</Title>
              <Number>7.5</Number>
              <Translator>Group A</Translator>
              <Translator>Group B, Group A</Translator>
              <Translator> </Translator>
              <Year>2023</Year>
              <Month>11</Month>
              <Day>5</Day>
            </ComicInfo>
            """.trimIndent()

        val multi = ComicInfo.parse(multiTagXml.byteInputStream())!!
        assertEquals("Group A, Group B", multi.translator)
        assertEquals(listOf("Group A", "Group B"), multi.toScanlators())

        val targetChapter = chapter { date_upload = 123L }
        targetChapter.copyFromComicInfo(multi, zone = ZoneOffset.UTC)
        assertEquals("Ch 7", targetChapter.name)
        assertEquals(7.5f, targetChapter.chapter_number, 0f)
        assertEquals("Group A & Group B", targetChapter.scanlator)
        assertEquals(
            LocalDateTime.of(2023, 11, 5, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
            targetChapter.date_upload,
        )

        val singleWithAmpersand = ComicInfo.parse("<ComicInfo><Translator>Tom&amp;Jerry</Translator></ComicInfo>".byteInputStream())!!
        assertEquals(listOf("Tom&Jerry"), singleWithAmpersand.toScanlators())

        val invalidDateChapter = chapter { date_upload = 999L }
        invalidDateChapter.copyFromComicInfo(ComicInfo(year = 2024, month = 2, day = 30), zone = ZoneOffset.UTC)
        assertEquals(999L, invalidDateChapter.date_upload)

        assertEquals("3", parseVolumeNumber("Vol. 03 Ch. 12"))
        assertEquals("1.5", parseVolumeNumber("Volume 1.5 Bonus"))
        assertEquals("12", parseVolumeNumber("Series Vol.12Ch.45"))
        assertEquals("0", parseVolumeNumber("Vol. 0"))
        assertNull(parseVolumeNumber("Ch. 5 v2"))
        assertNull(parseVolumeNumber("Revolver 2"))
        assertNull(parseVolumeNumber("Volume"))
    }

    @Test
    fun rejectsNonComicInfoDocuments() {
        assertNull(ComicInfo.parse("<NotComicInfo/>".byteInputStream()))
        assertNull(ComicInfo.parse("not xml".byteInputStream()))
        assertNull(
            ComicInfo.parse(
                """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY e SYSTEM "file:///etc/passwd">]><ComicInfo><Title>&e;</Title></ComicInfo>"""
                    .byteInputStream(),
            ),
        )
        assertNull(ComicInfo.parse(ByteArray(0).inputStream()))

        // ThreadLocal SAX parser must stay clean after malformed/XXE/wrong-root inputs.
        val afterErrors =
            ComicInfo.parse(
                """
                <ComicInfo>
                  <Title>First Title</Title>
                  <Title>Ignored Duplicate</Title>
                  <Pages><Page Image="0" Type="FrontCover" /></Pages>
                  <Summary><![CDATA[Line 1 & <Line 2>]]></Summary>
                </ComicInfo>
                """.trimIndent().byteInputStream(),
            )
        assertNotNull(afterErrors)
        assertEquals("First Title", afterErrors!!.title)
        assertEquals("Line 1 & <Line 2>", afterErrors.summary)
    }

    @Test
    fun mapsPublishingStatusBothWays() {
        ComicInfoPublishingStatus.entries.forEach {
            assertEquals(it.sMangaModelValue, ComicInfoPublishingStatus.toSMangaValue(it.comicInfoValue))
            assertEquals(it.comicInfoValue, ComicInfoPublishingStatus.toComicInfoValue(it.sMangaModelValue))
        }
        assertEquals("Unknown", ComicInfoPublishingStatus.toComicInfoValue(42))
        assertEquals(SManga.UNKNOWN, ComicInfoPublishingStatus.toSMangaValue("Whatever"))
    }
}
