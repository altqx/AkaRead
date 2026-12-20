package app.akaread.ui.reader.model

class InsertPage(
    parent: ReaderPage,
) : ReaderPage(
        index = parent.index,
        url = parent.url,
        imageUrl = parent.imageUrl,
        musicKey = parent.musicKey,
        pageFileName = parent.pageFileName,
    ) {
    override var chapter: ReaderChapter = parent.chapter

    init {
        fullPage = true
        firstHalf = false
        stream = parent.stream
        status = State.READY
    }
}
