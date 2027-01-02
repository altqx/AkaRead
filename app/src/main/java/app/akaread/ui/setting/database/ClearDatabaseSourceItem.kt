package app.akaread.ui.setting.database

import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager

data class ClearDatabaseSourceItem(
    val source: Source,
    val mangaCount: Int,
) {
    val isStub: Boolean = source is SourceManager.StubSource
}
