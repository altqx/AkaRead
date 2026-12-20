package eu.kanade.tachiyomi.data.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
