package eu.kanade.tachiyomi.source.model

import eu.kanade.tachiyomi.AppInfo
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
            listOf("Everyone", "Teen", "Mature", "Adults"),
        )
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.SManga\$ReadingMode",
            listOf("RightToLeft", "LeftToRight", "LongStrip"),
        )
        assertEnumBinaryContract(
            "eu.kanade.tachiyomi.source.model.UpdateStrategy",
            listOf("ALWAYS_UPDATE", "ONLY_FETCH_ONCE"),
        )
    }

    @Test
    fun mangaMetadataTypesExposeBinarySignatures() {
        val string = String::class.java
        val int = Int::class.javaPrimitiveType!!
        val boxedInt = Int::class.javaObjectType
        val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")

        val rating = SManga.Rating::class.java
        rating.getConstructor(int, boxedInt)
        rating.getConstructor(int, boxedInt, int, marker)
        assertEquals(int, rating.getMethod("getScore").returnType)
        assertEquals(boxedInt, rating.getMethod("getVotes").returnType)

        val link = SManga.ExternalLink::class.java
        link.getConstructor(string, string, string)
        link.getConstructor(string, string, string, int, marker)
        for (getter in listOf("getLabel", "getUrl", "getLanguage")) {
            assertEquals(string, link.getMethod(getter).returnType)
        }

        val extraInfo = SManga.ExtraInfo::class.java
        extraInfo.getConstructor(string, string)
        assertEquals(string, extraInfo.getMethod("getLabel").returnType)
        assertEquals(string, extraInfo.getMethod("getValue").returnType)

        val boxedLong = Long::class.javaObjectType
        val stats = SManga.Stats::class.java.getConstructor(boxedLong, boxedLong, boxedLong).newInstance(1L, 2L, 3L)
        assertEquals(SManga.Stats(views = 1L, likes = 2L, followers = 3L), stats)
    }

    @Test
    fun mangaUpdatePageAndAppInfoExposeBinarySignatures() {
        val manga = SManga::class.java
        val list = List::class.java
        val function = Function1::class.java
        val int = Int::class.javaPrimitiveType
        val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
        val update = SMangaUpdate::class.java
        update.getConstructor(manga, list)
        for (parameters in listOf(
            arrayOf(manga, list, list),
            arrayOf(manga, function, function),
            arrayOf(function, function, function),
        )) {
            update.getConstructor(*parameters)
            update.getConstructor(*parameters, int, marker)
        }
        fun getterTypes(name: String) =
            update.methods.filter { it.name == name && it.parameterCount == 0 }.map { it.returnType }.toSet()
        assertEquals(setOf(manga, function), getterTypes("getManga"))
        assertEquals(setOf(list, function), getterTypes("getChapters"))

        Page::class.java.getConstructor()
        assertEquals(SManga.ContentRating::class.java, AppInfo::class.java.getMethod("getMaxContentRating").returnType)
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
