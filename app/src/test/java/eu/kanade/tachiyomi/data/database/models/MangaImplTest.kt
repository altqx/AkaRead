package eu.kanade.tachiyomi.data.database.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaImplTest {
    private fun manga(
        id: Long? = null,
        url: String? = null,
        source: Long = 1L,
    ) = MangaImpl().apply {
        this.id = id
        this.source = source
        if (url != null) this.url = url
    }

    @Test
    fun `placeholders without url compare by id without throwing`() {
        assertTrue(manga(id = 5) == manga(id = 5))
        assertFalse(manga(id = 5) == manga(id = 6))
        assertFalse(manga() == manga())
    }

    @Test
    fun `placeholder is never equal to a real entry`() {
        val placeholder = manga(id = 5)
        val real = manga(id = 5, url = "/series/1")
        assertFalse(placeholder == real)
        assertFalse(real == placeholder)
        assertFalse(listOf(real).contains(placeholder))
    }

    @Test
    fun `real entries compare by url and source`() {
        assertTrue(manga(id = 1, url = "/a") == manga(id = 2, url = "/a"))
        assertFalse(manga(url = "/a", source = 1) == manga(url = "/a", source = 2))
        assertEquals(manga(url = "/a").hashCode(), manga(id = 9, url = "/a").hashCode())
    }
}
