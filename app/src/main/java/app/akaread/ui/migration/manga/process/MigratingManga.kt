package app.akaread.ui.migration.manga.process

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.util.system.executeOnIO
import app.akaread.util.view.DeferredField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.CoroutineContext

class MigratingManga(
    private val db: DatabaseHelper,
    private val sourceManager: SourceManager,
    val mangaId: Long,
    parentContext: CoroutineContext,
) {
    val searchResult = DeferredField<Long?>()

    // <MAX, PROGRESS>
//    val progress = ConflatedBroadcastChannel(1 to 0)

    val migrationJob = parentContext + SupervisorJob(parentContext[Job]) + Dispatchers.Default

    var migrationStatus: Int = MigrationStatus.RUNNUNG

    @Volatile
    private var manga: Manga? = null

    suspend fun manga(): Manga? {
        if (manga == null) manga = db.getManga(mangaId).executeOnIO()
        return manga
    }

    suspend fun mangaSource(): Source = sourceManager.getOrStub(manga()?.source ?: -1)

    fun toModal(): MigrationProcessItem {
        // Create the model object.
        return MigrationProcessItem(this)
    }
}

class MigrationStatus {
    companion object {
        val RUNNUNG = 0
        val MANGA_FOUND = 1
        val MANGA_NOT_FOUND = 2
    }
}
