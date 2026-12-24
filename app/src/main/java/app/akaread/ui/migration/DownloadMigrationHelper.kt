package app.akaread.ui.migration

import app.akaread.data.database.models.Chapter
import com.hippo.unifile.UniFile
import java.io.File
import kotlin.math.abs

data class ChapterDeltaBadge(
    val oldCount: Int,
    val newCount: Int,
    val delta: Int,
    val label: String,
)

data class ChapterMatchCandidate(
    val id: Long,
    val chapterNumber: Float,
    val name: String,
    val read: Boolean = false,
    val lastPageRead: Int = 0,
    val bookmark: Boolean = false,
)

data class ChapterDownloadMatch(
    val oldChapter: ChapterMatchCandidate,
    val newChapter: ChapterMatchCandidate,
)

data class HistoryTransferMapping(
    val oldChapterId: Long,
    val newChapterId: Long,
    val read: Boolean,
    val lastPageRead: Int,
    val bookmark: Boolean,
)

data class DownloadMigrationPlan(
    val matches: List<ChapterDownloadMatch>,
    val unmatchedOld: List<ChapterMatchCandidate>,
    val historyMappings: List<HistoryTransferMapping>,
    val deltaBadge: ChapterDeltaBadge,
)

data class DownloadMigrationResult(
    val movedCount: Int,
    val failedCount: Int,
    val plan: DownloadMigrationPlan,
)

object DownloadMigrationHelper {
    private const val NUMBER_EPSILON = 0.0001f

    fun computeChapterDelta(
        oldChapterCount: Int,
        newChapterCount: Int,
    ): ChapterDeltaBadge {
        val delta = newChapterCount - oldChapterCount
        val label =
            when {
                delta > 0 -> "+$delta"
                delta < 0 -> "$delta"
                else -> "0"
            }
        return ChapterDeltaBadge(
            oldCount = oldChapterCount,
            newCount = newChapterCount,
            delta = delta,
            label = label,
        )
    }

    fun planMigration(
        oldChapters: List<ChapterMatchCandidate>,
        newChapters: List<ChapterMatchCandidate>,
    ): DownloadMigrationPlan {
        val matches = mutableListOf<ChapterDownloadMatch>()
        val unmatchedOld = mutableListOf<ChapterMatchCandidate>()
        val historyMappings = mutableListOf<HistoryTransferMapping>()
        val claimedNewIds = mutableSetOf<Long>()

        for (oldChapter in oldChapters) {
            if (oldChapter.chapterNumber < 0f) {
                unmatchedOld += oldChapter
                continue
            }
            val target =
                newChapters.firstOrNull { candidate ->
                    candidate.id !in claimedNewIds &&
                        candidate.chapterNumber >= 0f &&
                        abs(candidate.chapterNumber - oldChapter.chapterNumber) < NUMBER_EPSILON
                }
            if (target != null) {
                claimedNewIds += target.id
                matches += ChapterDownloadMatch(oldChapter = oldChapter, newChapter = target)
                historyMappings +=
                    HistoryTransferMapping(
                        oldChapterId = oldChapter.id,
                        newChapterId = target.id,
                        read = oldChapter.read,
                        lastPageRead = oldChapter.lastPageRead,
                        bookmark = oldChapter.bookmark,
                    )
            } else {
                unmatchedOld += oldChapter
            }
        }

        return DownloadMigrationPlan(
            matches = matches,
            unmatchedOld = unmatchedOld,
            historyMappings = historyMappings,
            deltaBadge = computeChapterDelta(oldChapters.size, newChapters.size),
        )
    }

    fun migrateDirectoriesInPlace(
        oldSeriesDir: File,
        newSeriesDir: File,
        plan: DownloadMigrationPlan,
        oldArtifactNames: (ChapterMatchCandidate) -> List<String>,
        newArtifactName: (ChapterMatchCandidate) -> String,
    ): DownloadMigrationResult {
        if (!oldSeriesDir.exists()) {
            return DownloadMigrationResult(movedCount = 0, failedCount = 0, plan = plan)
        }
        newSeriesDir.mkdirs()

        var moved = 0
        var failed = 0

        for (match in plan.matches) {
            val candidateNames = oldArtifactNames(match.oldChapter)
            val sourceArtifact = findArtifact(oldSeriesDir, candidateNames) ?: continue
            val isCbz = sourceArtifact.isFile && sourceArtifact.name.endsWith(".cbz", ignoreCase = true)
            val targetBaseName = newArtifactName(match.newChapter)
            val targetName = if (isCbz && !targetBaseName.endsWith(".cbz", ignoreCase = true)) "$targetBaseName.cbz" else targetBaseName
            val targetArtifact = File(newSeriesDir, targetName)

            val success = moveFileOrDir(sourceArtifact, targetArtifact)
            if (success) moved++ else failed++
        }

        return DownloadMigrationResult(
            movedCount = moved,
            failedCount = failed,
            plan = plan,
        )
    }

    fun migrateUniFileDownloadsInPlace(
        oldSeriesDir: UniFile,
        newSeriesDir: UniFile,
        plan: DownloadMigrationPlan,
        oldArtifactNames: (ChapterMatchCandidate) -> List<String>,
        newArtifactName: (ChapterMatchCandidate) -> String,
    ): DownloadMigrationResult {
        var moved = 0
        var failed = 0

        for (match in plan.matches) {
            val candidates = oldArtifactNames(match.oldChapter)
            val sourceFile =
                candidates
                    .asSequence()
                    .flatMap { name -> sequenceOf(name, "$name.cbz") }
                    .mapNotNull { oldSeriesDir.findFile(it) }
                    .firstOrNull() ?: continue

            val isCbz = sourceFile.isFile && sourceFile.name.orEmpty().endsWith(".cbz", ignoreCase = true)
            val targetBaseName = newArtifactName(match.newChapter)
            val targetName = if (isCbz && !targetBaseName.endsWith(".cbz", ignoreCase = true)) "$targetBaseName.cbz" else targetBaseName

            val ok =
                runCatching {
                    copyUniFileRecursive(sourceFile, newSeriesDir, targetName)
                    sourceFile.delete()
                }.getOrDefault(false)
            if (ok) moved++ else failed++
        }

        return DownloadMigrationResult(
            movedCount = moved,
            failedCount = failed,
            plan = plan,
        )
    }

    fun Chapter.toMatchCandidate(): ChapterMatchCandidate =
        ChapterMatchCandidate(
            id = id ?: -1L,
            chapterNumber = if (isRecognizedNumber) chapter_number else -1f,
            name = name,
            read = read,
            lastPageRead = last_page_read,
            bookmark = bookmark,
        )

    private fun findArtifact(
        seriesDir: File,
        candidateNames: List<String>,
    ): File? {
        for (name in candidateNames) {
            val cbz = File(seriesDir, "$name.cbz")
            if (cbz.exists()) return cbz
            val plain = File(seriesDir, name)
            if (plain.exists()) return plain
        }
        return null
    }

    private fun moveFileOrDir(
        source: File,
        target: File,
    ): Boolean {
        if (target.exists()) {
            target.deleteRecursively()
        }
        if (source.renameTo(target)) return true
        return runCatching {
            if (source.isDirectory) {
                source.copyRecursively(target, overwrite = true)
                source.deleteRecursively()
            } else {
                source.copyTo(target, overwrite = true)
                source.delete()
            }
            true
        }.getOrDefault(false)
    }

    private fun copyUniFileRecursive(
        source: UniFile,
        targetParent: UniFile,
        targetName: String,
    ) {
        if (source.isDirectory) {
            val targetDir = targetParent.findFile(targetName) ?: targetParent.createDirectory(targetName)
                ?: throw IllegalStateException("Failed to create target chapter directory $targetName")
            source.listFiles().orEmpty().forEach { child ->
                val childName = child.name ?: return@forEach
                copyUniFileRecursive(child, targetDir, childName)
            }
        } else {
            targetParent.findFile(targetName)?.delete()
            val targetFile = targetParent.createFile(targetName)
                ?: throw IllegalStateException("Failed to create target chapter file $targetName")
            source.openInputStream().use { input ->
                targetFile.openOutputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }
}
