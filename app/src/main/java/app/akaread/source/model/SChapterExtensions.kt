package app.akaread.source.model

import eu.kanade.tachiyomi.source.model.SChapter

import app.akaread.data.database.models.ChapterImpl

fun SChapter.toChapter(): ChapterImpl =
    ChapterImpl().apply {
        copyFrom(this@toChapter)
    }
