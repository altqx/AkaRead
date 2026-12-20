package app.akaread.source.model

import eu.kanade.tachiyomi.source.model.SChapter

import app.akaread.data.database.models.ChapterImpl

fun SChapter.toChapter(): ChapterImpl =
    ChapterImpl().apply {
        name = this@toChapter.name
        url = this@toChapter.url
        date_upload = this@toChapter.date_upload
        chapter_number = this@toChapter.chapter_number
        scanlator = this@toChapter.scanlator
        thumbnail_url = this@toChapter.thumbnail_url
        hasMusic = this@toChapter.hasMusic
        contentAccess = this@toChapter.contentAccess
        memo = this@toChapter.memo
    }
