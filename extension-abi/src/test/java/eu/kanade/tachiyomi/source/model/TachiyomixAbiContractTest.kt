package eu.kanade.tachiyomi.source.model

import eu.kanade.tachiyomi.source.online.HttpSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Serializable
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation
import kotlin.time.Instant

class TachiyomixAbiContractTest {
    @Test
    fun sourceModelEnumsExposeExactBinaryFieldNames() {
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.SManga\$Tracker",
            listOf(
                "AniList",
                "Bangumi",
                "Comick",
                "Hikka",
                "Kitsu",
                "MangaBaka",
                "MangaUpdates",
                "MyAnimeList",
                "Shikimori",
                "AnimePlanet",
                "NovelUpdates",
            ),
        )
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.SManga\$ContentRating",
            listOf("SAFE", "SUGGESTIVE", "EROTICA", "PORNOGRAPHIC"),
        )
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.SManga\$ReadingMode",
            listOf("LEFT_TO_RIGHT", "RIGHT_TO_LEFT", "VERTICAL", "WEBTOON", "CONTINUOUS_VERTICAL"),
        )
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.UpdateStrategy",
            listOf("ALWAYS_UPDATE", "ONLY_FETCH_ONCE"),
        )
    }

    @Test
    fun chapterContentAccessSealedSubclassesMatchBinaryAbi() {
        val contentAccess = Class.forName("eu.kanade.tachiyomi.source.model.SChapter\$ContentAccess")
        assertTrue(contentAccess.isInterface)
        assertTrue(Serializable::class.java.isAssignableFrom(contentAccess))

        for (singletonName in listOf("Open", "Unlocked", "Locked")) {
            val subtype = Class.forName("eu.kanade.tachiyomi.source.model.SChapter\$ContentAccess\$$singletonName")
            assertTrue(contentAccess.isAssignableFrom(subtype))
            val instanceField = subtype.getField("INSTANCE")
            assertTrue(Modifier.isPublic(instanceField.modifiers))
            assertTrue(Modifier.isStatic(instanceField.modifiers))
            assertTrue(Modifier.isFinal(instanceField.modifiers))
            assertEquals(subtype, instanceField.type)
        }

        val scheduled = Class.forName("eu.kanade.tachiyomi.source.model.SChapter\$ContentAccess\$Scheduled")
        assertTrue(contentAccess.isAssignableFrom(scheduled))
        scheduled.getConstructor(Instant::class.java)
        assertEquals(Instant::class.java, scheduled.getMethod("getUnlockAt").returnType)
        assertEquals(contentAccess, SChapter::class.java.getMethod("getContentAccess").returnType)
        SChapter::class.java.getMethod("setContentAccess", contentAccess)
    }

    @Test
    fun sourceMigratorAndHttpSourceMusicExposeBinarySignatures() {
        val migrator = Class.forName("eu.kanade.tachiyomi.source.SourceMigrator")
        assertTrue(migrator.isInterface)
        assertEquals(Int::class.javaPrimitiveType, migrator.getMethod("getVersion").returnType)
        assertEquals(Long::class.javaPrimitiveType, migrator.getMethod("getSourceId").returnType)
        assertEquals(Set::class.java, migrator.getMethod("getFromSourceIds").returnType)
        assertEquals(
            Any::class.java,
            migrator.getMethod("migrate", List::class.java, Continuation::class.java).returnType,
        )

        val entry = Class.forName("eu.kanade.tachiyomi.source.SourceMigrator\$Entry")
        entry.getConstructor(Long::class.javaPrimitiveType, SManga::class.java)
        assertEquals(Long::class.javaPrimitiveType, entry.getMethod("getSourceId").returnType)
        assertEquals(SManga::class.java, entry.getMethod("getManga").returnType)

        val migrators = Class.forName("eu.kanade.tachiyomi.source.SourceMigrators")
        assertTrue(migrators.isInterface)
        assertEquals(List::class.java, migrators.getMethod("invoke").returnType)

        val musicRequest =
            HttpSource::class.java.getDeclaredMethod("musicRequest", Page::class.java, Continuation::class.java)
        assertTrue(Modifier.isProtected(musicRequest.modifiers))
        assertFalse(Modifier.isFinal(musicRequest.modifiers))
        assertEquals(Any::class.java, musicRequest.returnType)

        val getMusic = HttpSource::class.java.getMethod("getMusic", Page::class.java, Continuation::class.java)
        assertTrue(Modifier.isPublic(getMusic.modifiers))
        assertFalse(Modifier.isFinal(getMusic.modifiers))
        assertEquals(Any::class.java, getMusic.returnType)
    }

    private fun assertEnumBinaryContract(
        binaryClassName: String,
        expectedConstants: List<String>,
    ) {
        val enumClass = Class.forName(binaryClassName)
        assertTrue(enumClass.isEnum)
        assertEquals(expectedConstants, enumClass.enumConstants.map { (it as Enum<*>).name })
        for (constantName in expectedConstants) {
            val field = enumClass.getField(constantName)
            assertTrue(field.isEnumConstant)
            assertTrue(Modifier.isPublic(field.modifiers))
            assertTrue(Modifier.isStatic(field.modifiers))
            assertTrue(Modifier.isFinal(field.modifiers))
            assertEquals(enumClass, field.type)
        }
        assertEquals(enumClass, enumClass.getMethod("valueOf", String::class.java).returnType)
        assertTrue(enumClass.getMethod("values").returnType.isArray)
        enumClass.getMethod("getEntries")
    }
}
