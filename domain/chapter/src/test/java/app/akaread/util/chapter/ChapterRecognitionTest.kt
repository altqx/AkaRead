package app.akaread.util.chapter

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.util.chapter.ChapterRecognition.ChapterNumbering
import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterRecognitionTest {
    private fun chapter(
        name: String,
        chapterNumber: Float = -1f,
    ): SChapter =
        SChapter.create().apply {
            url = "/$name"
            this.name = name
            chapter_number = chapterNumber
        }

    private fun manga(title: String): SManga =
        SManga.create().apply {
            url = "/manga"
            this.title = title
        }

    private fun assertNumbers(
        mangaTitle: String,
        vararg expected: Pair<String, ChapterNumbering>,
    ) {
        val chapters = expected.map { (name, _) -> chapter(name) }
        assertEquals(
            expected.map { it.second },
            ChapterRecognition.parseChapterNumbers(mangaTitle, chapters),
        )
    }

    private fun assertNumbers(vararg expected: Pair<String, ChapterNumbering>) = assertNumbers("", *expected)

    private fun assertSingle(
        mangaTitle: String,
        chapterName: String,
        expected: Float,
    ) {
        val target = chapter(chapterName)
        ChapterRecognition.parseChapterNumber(target, manga(mangaTitle))
        assertEquals(expected, target.chapter_number, 0f)
    }

    @Test
    fun parsesBasicVolumeAndChapterCombos() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4: Misrepresentation" to ChapterNumbering("1", "4"),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol. 1 Ch. 4: Misrepresentation" to ChapterNumbering("1", "4"),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.1: Misrepresentation" to ChapterNumbering("1", "4.1"),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.a: Misrepresentation" to ChapterNumbering("1", "4a"),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.extra: Misrepresentation" to ChapterNumbering("1", "4.99"),
        )
        assertNumbers(
            "Vol. 3 Ch. 14" to ChapterNumbering("3", "14"),
            "Season 2 Ep 5" to ChapterNumbering("2", "5"),
            "v12c105" to ChapterNumbering("12", "105"),
            "v12c105.5" to ChapterNumbering("12", "105.5"),
            "v12c105a" to ChapterNumbering("12", "105a"),
            "Series Vol.12Ch.45" to ChapterNumbering("12", "45"),
            "D.I.C.E[Season 001] Ep. 007" to ChapterNumbering("1", "7"),
            "S3 - Chapter 20" to ChapterNumbering("3", "20"),
            "Vol-3 Chapter 2" to ChapterNumbering("3", "2"),
            "Vol.3 12" to ChapterNumbering("3", "12"),
            "Vol.1 Ch.5v.2: Alones" to ChapterNumbering("1", "5"),
            "Vol.001 Ch.003: Kaguya Doesn't Know Much" to ChapterNumbering("1", "3"),
        )
        assertNumbers("Mokushiroku Alice", "Mokushiroku Alice Vol.3" to ChapterNumbering("3", null))
        assertNumbers("Solanin", "Solanin 028 Vol. 2" to ChapterNumbering("2", "28"))
        assertNumbers("Mob's 100" to ChapterNumbering(null, "100"))
        assertNumbers("One Outs", "One Outs 001" to ChapterNumbering(null, "1"))
        assertNumbers("Ayame 14", "Vol.1 Ch.1: March 25 (First Day Cohabiting)" to ChapterNumbering("1", "1"))
        assertNumbers("Ayame 14", "Ayame 14 1 - The summer of 14" to ChapterNumbering(null, "1"))
        assertNumbers("Bleach", "Bleach 567 Down With Snowwhite" to ChapterNumbering(null, "567"))
        assertNumbers("random", "Foo" to ChapterNumbering(null, null))
    }

    @Test
    fun parsesDecimalsAlphasTagsAndDelimiters() {
        assertSingle("Onepunch-Man", "Onepunch-Man Punch Ver002 028", 28f)
        assertSingle("Onepunch-Man", "Onepunch-Man Punch Ver002 028.1", 28.1f)
        assertSingle("Onepunch-Man", "Onepunch-Man Punch Ver002 028.a", 28.1f)
        assertSingle("Onepunch-Man", "Onepunch-Man Punch Ver002 028.extra", 28.99f)
        assertSingle("Onepunch-Man", "Onepunch-Man Punch Ver002 086 : Creeping Darkness [3]", 86f)
        assertSingle("Ansatsu Kyoushitsu", "Ansatsu Kyoushitsu 011v002: Assembly Time", 11f)
        assertSingle("One-punch Man", "Mag Version 195.5", 195.5f)
        assertSingle("random", "Fairy Tail 404: 00:00", 404f)
        assertSingle("random", "Asu No Yoichi 19a", 19.1f)
        assertSingle("random", "Asu No Yoichi 19b", 19.2f)
        assertSingle("Fairy Tail", "Fairy Tail 404.extravol002", 404.99f)
        assertSingle("Fairy Tail", "Fairy Tail 404 extravol002", 404.99f)
        assertSingle("Fairy Tail", "Fairy Tail 404.omakevol002", 404.98f)
        assertSingle("Fairy Tail", "Fairy Tail 404 omakevol002", 404.98f)
        assertSingle("Fairy Tail", "Fairy Tail 404.specialvol002", 404.97f)
        assertSingle("Fairy Tail", "Fairy Tail 404 specialvol002", 404.97f)
        assertSingle("One Piece", "One Piece 300,a", 300.1f)
        assertSingle("One Piece", "One Piece Ch,123,extra", 123.99f)
        assertSingle("One Piece", "One Piece the sunny, goes swimming 024,005", 24.005f)
        assertSingle("Solo Leveling", "ch 122-a", 122.1f)
        assertSingle("Solo Leveling", "Solo Leveling Ch.123-extra", 123.99f)
        assertSingle("Solo Leveling", "Solo Leveling, 024-005", 24.005f)
        assertSingle("Solo Leveling", "Ch.191-200 Read Online", 191.2f)
        assertSingle("The Sister of the Woods with a Thousand Young", "The 1st Night", 1f)
        assertSingle("The Sister of the Woods with a Thousand Young", "The 2nd Night", 2f)
        assertSingle("The Sister of the Woods with a Thousand Young", "The 3rd Night", 3f)
        assertSingle("The Sister of the Woods with a Thousand Young", "The 4th Night", 4f)
        assertSingle("random", "Foo", -1f)
    }

    @Test
    fun parsesPartsAndRomanNumerals() {
        assertNumbers(
            "Chapter 1.5 Part I" to ChapterNumbering(null, "1.5a"),
            "Chapter 1.5 Part II" to ChapterNumbering(null, "1.5b"),
            "Chapter 12 Part 3" to ChapterNumbering(null, "12c"),
            "Vol.2 Chapter 7 - Part IV" to ChapterNumbering("2", "7d"),
            "Chapter 1 Part V" to ChapterNumbering(null, "1e"),
            "Chapter 1 Part X" to ChapterNumbering(null, "1j"),
            "Part 3" to ChapterNumbering(null, "3"),
        )
        assertSingle("Tokyo ESP", "Tokyo ESP 027: Part 002: Chapter 001", 27.2f)
        assertSingle("", "Chapter 12 Part 1", 12.1f)
        assertSingle("", "Chapter 12 Part 2", 12.2f)
        assertSingle("", "Chapter 12 Part I", 12.1f)
        assertSingle("", "Chapter 12 Part II", 12.2f)

        val parts =
            listOf(
                chapter("Chapter 5 Part 3"),
                chapter("Chapter 5 Part 2"),
                chapter("Chapter 5 Part 1"),
            )
        ChapterRecognition.parseChapterNumbers(manga(""), parts)
        assertEquals(listOf(5.3f, 5.2f, 5.1f), parts.map { it.chapter_number })
    }

    @Test
    fun suppressesSharedNumbersAcrossSimilarNames() {
        assertNumbers(
            "Group 2 Chapter 3" to ChapterNumbering(null, "3"),
            "Group 2 Chapter 2" to ChapterNumbering(null, "2"),
            "Group 2 Chapter 1" to ChapterNumbering(null, "1"),
        )
        assertNumbers(
            "Group 2 Chapter 387" to ChapterNumbering(null, "387"),
            "Group 2 Chapter 386" to ChapterNumbering(null, "386"),
            "Group 2 Chapter 385" to ChapterNumbering(null, "385"),
        )
        assertNumbers(
            "Chapter 5 Part 3" to ChapterNumbering(null, "5c"),
            "Chapter 5 Part 2" to ChapterNumbering(null, "5b"),
            "Chapter 5 Part 1" to ChapterNumbering(null, "5a"),
        )
    }

    @Test
    fun fillsGapsBonusesAndProloguesFromNeighbors() {
        assertNumbers(
            "Chapter 4" to ChapterNumbering(null, "4"),
            "The Return" to ChapterNumbering(null, "3"),
            "Chapter 2" to ChapterNumbering(null, "2"),
        )
        assertNumbers(
            "Chapter 5" to ChapterNumbering(null, "5"),
            "Rain" to ChapterNumbering(null, "4"),
            "Snow" to ChapterNumbering(null, "3"),
            "Chapter 2" to ChapterNumbering(null, "2"),
        )
        assertNumbers(
            "Chapter 6" to ChapterNumbering(null, "6"),
            "Bonus: Beach Episode" to ChapterNumbering(null, "5.5"),
            "Chapter 5" to ChapterNumbering(null, "5"),
        )
        assertNumbers(
            "Chapter 11" to ChapterNumbering(null, "11"),
            "Rain" to ChapterNumbering(null, "10.6"),
            "Snow" to ChapterNumbering(null, "10.5"),
            "Chapter 10" to ChapterNumbering(null, "10"),
        )
        assertNumbers(
            "Chapter 4" to ChapterNumbering(null, "4"),
            "Side Story" to ChapterNumbering(null, "2.5"),
            "Chapter 2" to ChapterNumbering(null, "2"),
        )
        assertNumbers(
            "Chapter 3" to ChapterNumbering(null, "3"),
            "Extra" to ChapterNumbering(null, "2.95"),
            "Chapter 2.9" to ChapterNumbering(null, "2.9"),
        )
        assertNumbers(
            "Afterword" to ChapterNumbering(null, "100.5"),
            "Chapter 100" to ChapterNumbering(null, "100"),
        )
        assertNumbers(
            "Hiatus Announcement" to ChapterNumbering(null, null),
            "Chapter 100" to ChapterNumbering(null, "100"),
        )
        assertNumbers(
            "Chapter 1" to ChapterNumbering(null, "1"),
            "Prologue" to ChapterNumbering(null, "0"),
        )
        assertNumbers(
            "Chapter 1" to ChapterNumbering(null, "1"),
            "One-shot" to ChapterNumbering(null, "0"),
        )
        assertNumbers(
            "Chapter 1" to ChapterNumbering(null, "1"),
            "Pilot" to ChapterNumbering(null, "0"),
        )
        assertNumbers(
            "Chapter 1" to ChapterNumbering(null, "1"),
            "Character Profiles" to ChapterNumbering(null, null),
        )
    }

    @Test
    fun isolatesGapFillingAndPrologueVolumeInferenceByVolume() {
        assertNumbers(
            "Vol.2 Ch.5" to ChapterNumbering("2", "5"),
            "Ch.4" to ChapterNumbering(null, "4"),
            "Vol.2 Ch.3" to ChapterNumbering("2", "3"),
        )
        assertNumbers(
            "Vol.1 Ch.1" to ChapterNumbering("1", "1"),
            "Prologue" to ChapterNumbering("0", "0"),
        )
        assertNumbers(
            "Vol.1 Ch.1" to ChapterNumbering("1", "1"),
            "Vol.2 Prologue" to ChapterNumbering("2", "0"),
        )
        assertNumbers(
            "Vol.1 Ch.3" to ChapterNumbering("1", "3"),
            "Rain" to ChapterNumbering(null, "2"),
            "Vol.1 Ch.1" to ChapterNumbering("1", "1"),
        )
        assertNumbers(
            "Vol.2 Ch.3" to ChapterNumbering("2", "3"),
            "Rain" to ChapterNumbering(null, null),
            "Vol.1 Ch.1" to ChapterNumbering("1", "1"),
        )
        assertNumbers(
            "Vol.2 Ch.3" to ChapterNumbering("2", "3"),
            "Vol.1 Rain" to ChapterNumbering("1", null),
            "Vol.2 Ch.1" to ChapterNumbering("2", "1"),
        )
        assertNumbers(
            "Vol.2 Extra" to ChapterNumbering("2", "10.5"),
            "Vol.2 Ch.10" to ChapterNumbering("2", "10"),
        )
        assertNumbers(
            "Vol.3 Extra" to ChapterNumbering("3", null),
            "Vol.2 Ch.10" to ChapterNumbering("2", "10"),
        )
    }

    @Test
    fun respectsExplicitSourceNumbersAndConvertsPrecisionCleanly() {
        val chapters =
            listOf(
                chapter("Vol.1 Chapter 3", chapterNumber = 7f),
                chapter("Interlude", chapterNumber = -1f),
                chapter("Special", chapterNumber = -2f),
                chapter("Chapter 2", chapterNumber = -1f),
            )
        assertEquals(
            listOf(
                ChapterNumbering("1", "7"),
                ChapterNumbering(null, null),
                ChapterNumbering(null, "-2"),
                ChapterNumbering(null, "2"),
            ),
            ChapterRecognition.parseChapterNumbers("", chapters),
        )

        ChapterRecognition.parseChapterNumbers(manga(""), chapters)
        assertEquals(listOf(7f, -1f, -2f, 2f), chapters.map { it.chapter_number })

        val gapList =
            listOf(
                chapter("Chapter 4", chapterNumber = 4f),
                chapter("The Return"),
                chapter("Chapter 2"),
            )
        ChapterRecognition.parseChapterNumbers(manga(""), gapList)
        assertEquals(listOf(4f, 3f, 2f), gapList.map { it.chapter_number })

        assertEquals(12.0, ChapterRecognition.toDouble("12"), 0.0)
        assertEquals(10.5, ChapterRecognition.toDouble("10.5"), 0.0)
        assertEquals(19.1, ChapterRecognition.toDouble("19a"), 0.0)
        assertEquals(19.9, ChapterRecognition.toDouble("19i"), 0.0)
        assertEquals(1.5, ChapterRecognition.toDouble("1.5a"), 0.0)
        assertEquals(-2.0, ChapterRecognition.toDouble("-2"), 0.0)
        assertEquals("19.1", ChapterRecognition.fromDouble(19.1))
        assertEquals("24.005", ChapterRecognition.fromDouble(24.005))
        assertEquals("-2", ChapterRecognition.fromDouble(-2.0))
        assertEquals(null, ChapterRecognition.fromDouble(-1.0))
        assertEquals(null, ChapterRecognition.fromDouble(Double.NaN))
    }

    @Test
    fun ignoresHashPrefixCollisionsWhenGroupingSharedNumbers() {
        val chapters =
            listOf(
                chapter("Group 2 3 4"),
                chapter("Group 2 # 1"),
                chapter("Group 2 # 2"),
            )
        val result = ChapterRecognition.parseChapterNumbers("", chapters)
        assertEquals(listOf("2", "2", "2"), result.map { it.chapter })
    }

    @Test
    fun allKnownEarlyExitAndMixedKnownUnknownParityHoldAcrossGapsVolumesAndSharedNumbers() {
        val allKnown =
            listOf(
                chapter("Vol.2 Chapter 999", chapterNumber = 12f),
                chapter("Bonus", chapterNumber = -2f),
                chapter("Prologue", chapterNumber = 0f),
            )
        ChapterRecognition.parseChapterNumbers(manga("Series"), allKnown)
        assertEquals(listOf(12f, -2f, 0f), allKnown.map { it.chapter_number })

        fun buildMixed(): List<SChapter> =
            listOf(
                chapter("Series Vol.2 Chapter 10", chapterNumber = 10f),
                chapter("Series Vol.2 Bonus: Beach", chapterNumber = -1f),
                chapter("Series Vol.2 Chapter 9", chapterNumber = 9f),
                chapter("Series Vol.2 Rain", chapterNumber = -1f),
                chapter("Series Vol.2 Chapter 7", chapterNumber = 7f),
                chapter("Series Vol.1 Chapter 6", chapterNumber = 6f),
                chapter("Series Group 2 Chapter 5", chapterNumber = -1f),
                chapter("Series Group 2 Chapter 4", chapterNumber = -1f),
                chapter("Series Group 2 Chapter 3", chapterNumber = -1f),
                chapter("Series Vol.1 Chapter 1", chapterNumber = 1f),
                chapter("Series Prologue", chapterNumber = -1f),
            )

        val mutated = buildMixed()
        val parsedList = ChapterRecognition.parseChapterNumbers("Series", buildMixed())
        ChapterRecognition.parseChapterNumbers(manga("Series"), mutated)

        val expectedFloats =
            buildMixed().mapIndexed { idx, ch ->
                val orig = ch.chapter_number
                if (orig == -2f || orig > -1f) {
                    orig
                } else {
                    parsedList[idx].chapter?.let(ChapterRecognition::toDouble)?.toFloat() ?: orig
                }
            }
        assertEquals(expectedFloats, mutated.map { it.chapter_number })
        assertEquals(listOf(10f, 9.5f, 9f, 8f, 7f, 6f, 5f, 4f, 3f, 1f, 0f), mutated.map { it.chapter_number })
    }
}
