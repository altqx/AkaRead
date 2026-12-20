package app.akaread.data.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

class NotificationsTest {
    @Test
    fun allNotificationIdsAreUnique() {
        val idFields =
            Notifications::class.java.declaredFields.filter { field ->
                Modifier.isStatic(field.modifiers) &&
                    field.type == Int::class.javaPrimitiveType &&
                    field.name.startsWith("ID_")
            }

        assertTrue("Expected Notifications to declare ID_ constants", idFields.isNotEmpty())

        val seen = mutableMapOf<Int, String>()
        val collisions = mutableListOf<String>()
        for (field in idFields) {
            val value = field.getInt(null)
            val existing = seen.put(value, field.name)
            if (existing != null) {
                collisions += "$existing and ${field.name} share ID $value"
            }
        }

        assertEquals("Notification ID collisions: $collisions", emptyList<String>(), collisions)
    }

    @Test
    fun notificationDrawablesContainNoThemeAttributes() {
        val appDir =
            listOf(File("app"), File(".")).firstOrNull { File(it, "src/main/res/drawable").isDirectory }
                ?: error("Could not locate app module root from ${File(".").absolutePath}")
        val javaRoot = File(appDir, "src/main/java")
        val drawableDir = File(appDir, "src/main/res/drawable")

        val notifierSources =
            listOf(
                "app/akaread/App.kt",
                "app/akaread/data/backup/BackupCreatorJob.kt",
                "app/akaread/data/backup/BackupNotifier.kt",
                "app/akaread/data/download/DownloadNotifier.kt",
                "app/akaread/data/library/LibraryUpdateNotifier.kt",
                "app/akaread/data/updater/AppUpdateNotifier.kt",
                "app/akaread/extension/ExtensionInstallNotifier.kt",
                "app/akaread/extension/ExtensionUpdateJob.kt",
                "app/akaread/ui/reader/SaveImageNotifier.kt",
                "app/akaread/util/CrashLogUtil.kt",
            )

        val iconRefRegex = Regex("""(?:setSmallIcon|addAction)\(\s*R\.drawable\.([a-zA-Z0-9_]+)""")
        val themeAttrRegex = Regex("""="?\?(?:attr/|android:attr/)?[a-zA-Z0-9_]+""")

        val referencedDrawables = linkedSetOf<String>()
        for (relPath in notifierSources) {
            val sourceFile = File(javaRoot, relPath)
            assertTrue("Expected notifier source to exist: ${sourceFile.path}", sourceFile.isFile)
            iconRefRegex.findAll(sourceFile.readText()).forEach { match ->
                referencedDrawables += match.groupValues[1]
            }
        }

        assertTrue("Expected at least one R.drawable notification icon reference", referencedDrawables.isNotEmpty())

        val violations = mutableListOf<String>()
        for (drawableName in referencedDrawables) {
            val xmlFile = File(drawableDir, "$drawableName.xml")
            if (!xmlFile.isFile) {
                violations += "$drawableName: missing XML drawable at ${xmlFile.path}"
                continue
            }
            val content = xmlFile.readText()
            if (themeAttrRegex.containsMatchIn(content) || content.contains("?attr/")) {
                violations += "$drawableName references a theme attribute"
            }
        }

        assertEquals(
            "Notification drawables must not reference theme attributes (SystemUI inflates them cross-process): $violations",
            emptyList<String>(),
            violations,
        )
    }
}
