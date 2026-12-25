package app.akaread.ui.migration

import android.content.ContentResolver
import android.os.Build
import android.provider.DocumentsContract
import app.akaread.data.database.models.Chapter
import app.akaread.di.AppGraph
import com.hippo.unifile.UniFile
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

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
    private const val BUCKET_SCALE = 10_000.0
    private const val MAX_BUCKETABLE_NUMBER = 1e11f

    private class IndexedCandidate(
        val index: Int,
        val candidate: ChapterMatchCandidate,
    )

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
        val matches = ArrayList<ChapterDownloadMatch>(minOf(oldChapters.size, newChapters.size))
        val unmatchedOld = ArrayList<ChapterMatchCandidate>()
        val historyMappings = ArrayList<HistoryTransferMapping>(minOf(oldChapters.size, newChapters.size))
        val claimedNewIds = HashSet<Long>(newChapters.size)

        val buckets = HashMap<Long, MutableList<IndexedCandidate>>(newChapters.size)
        var overflowCandidates: MutableList<IndexedCandidate>? = null
        for (i in newChapters.indices) {
            val candidate = newChapters[i]
            val num = candidate.chapterNumber
            if (num < 0f || !num.isFinite()) continue
            val indexed = IndexedCandidate(i, candidate)
            if (num > MAX_BUCKETABLE_NUMBER) {
                if (overflowCandidates == null) overflowCandidates = ArrayList()
                overflowCandidates.add(indexed)
            } else {
                val bucket = floor(num.toDouble() * BUCKET_SCALE).toLong()
                buckets.getOrPut(bucket) { ArrayList(2) }.add(indexed)
            }
        }

        for (oldChapter in oldChapters) {
            val oldNum = oldChapter.chapterNumber
            if (oldNum < 0f || !oldNum.isFinite()) {
                unmatchedOld += oldChapter
                continue
            }
            val target = findMatchingNewChapter(oldNum, buckets, overflowCandidates, claimedNewIds)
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

    private fun findMatchingNewChapter(
        oldNum: Float,
        buckets: Map<Long, MutableList<IndexedCandidate>>,
        overflowCandidates: List<IndexedCandidate>?,
        claimedNewIds: Set<Long>,
    ): ChapterMatchCandidate? {
        var best: IndexedCandidate? = null
        if (oldNum <= MAX_BUCKETABLE_NUMBER) {
            val center = floor(oldNum.toDouble() * BUCKET_SCALE).toLong()
            for (b in (center - 1L)..(center + 1L)) {
                val list = buckets[b] ?: continue
                for (entry in list) {
                    val currentBest = best
                    if (currentBest != null && entry.index >= currentBest.index) break
                    if (entry.candidate.id !in claimedNewIds &&
                        abs(entry.candidate.chapterNumber - oldNum) < NUMBER_EPSILON
                    ) {
                        best = entry
                        break
                    }
                }
            }
        }
        overflowCandidates?.forEach { entry ->
            val currentBest = best
            if ((currentBest == null || entry.index < currentBest.index) &&
                entry.candidate.id !in claimedNewIds &&
                abs(entry.candidate.chapterNumber - oldNum) < NUMBER_EPSILON
            ) {
                best = entry
            }
        }
        return best?.candidate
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
        contentResolver: ContentResolver? = runCatching { AppGraph.get().context.contentResolver }.getOrNull(),
    ): DownloadMigrationResult {
        if (plan.matches.isEmpty()) {
            return DownloadMigrationResult(movedCount = 0, failedCount = 0, plan = plan)
        }

        val oldFiles = oldSeriesDir.listFiles().orEmpty()
        if (oldFiles.isEmpty()) {
            return DownloadMigrationResult(movedCount = 0, failedCount = 0, plan = plan)
        }

        val exactOldByName = HashMap<String, UniFile>(oldFiles.size)
        val lowerOldByName = HashMap<String, UniFile>(oldFiles.size)
        for (file in oldFiles) {
            val name = file.name ?: continue
            exactOldByName.putIfAbsent(name, file)
            lowerOldByName.putIfAbsent(name.lowercase(Locale.ROOT), file)
        }

        val newTargetParentRaw = newSeriesDir.filePath?.let(::File)
        val existingTargetsByName =
            if (newTargetParentRaw != null) {
                null
            } else {
                val existing = newSeriesDir.listFiles().orEmpty()
                HashMap<String, UniFile>(existing.size).apply {
                    for (file in existing) {
                        val name = file.name ?: continue
                        put(name.lowercase(Locale.ROOT), file)
                    }
                }
            }

        var moved = 0
        var failed = 0

        for (match in plan.matches) {
            val candidates = oldArtifactNames(match.oldChapter)
            val sourceFile = findPrelistedArtifact(candidates, exactOldByName, lowerOldByName) ?: continue

            val sourceName = sourceFile.name.orEmpty()
            val isCbz = sourceFile.isFile && sourceName.endsWith(".cbz", ignoreCase = true)
            val targetBaseName = newArtifactName(match.newChapter)
            val targetName = if (isCbz && !targetBaseName.endsWith(".cbz", ignoreCase = true)) "$targetBaseName.cbz" else targetBaseName

            val ok =
                tryAtomicMoveUniFile(
                    sourceFile = sourceFile,
                    oldSeriesDir = oldSeriesDir,
                    newSeriesDir = newSeriesDir,
                    newTargetParentRaw = newTargetParentRaw,
                    targetName = targetName,
                    existingTargetsByName = existingTargetsByName,
                    contentResolver = contentResolver,
                ) ||
                    runCatching {
                        val existingTarget = existingTargetsByName?.remove(targetName.lowercase(Locale.ROOT))
                        copyUniFileRecursive(sourceFile, newSeriesDir, targetName, existingTarget)
                        sourceFile.delete()
                    }.getOrDefault(false)
            if (ok) {
                moved++
                exactOldByName.remove(sourceName)
                lowerOldByName.remove(sourceName.lowercase(Locale.ROOT))
            } else {
                failed++
            }
        }

        return DownloadMigrationResult(
            movedCount = moved,
            failedCount = failed,
            plan = plan,
        )
    }

    private fun findPrelistedArtifact(
        candidates: List<String>,
        exactByName: Map<String, UniFile>,
        lowerByName: Map<String, UniFile>,
    ): UniFile? {
        for (name in candidates) {
            exactByName[name]?.let { return it }
            lowerByName[name.lowercase(Locale.ROOT)]?.let { return it }
            val cbzName = "$name.cbz"
            exactByName[cbzName]?.let { return it }
            lowerByName[cbzName.lowercase(Locale.ROOT)]?.let { return it }
        }
        return null
    }

    private fun tryAtomicMoveUniFile(
        sourceFile: UniFile,
        oldSeriesDir: UniFile,
        newSeriesDir: UniFile,
        newTargetParentRaw: File?,
        targetName: String,
        existingTargetsByName: MutableMap<String, UniFile>?,
        contentResolver: ContentResolver?,
    ): Boolean {
        val sourceRaw = sourceFile.filePath?.let(::File)
        if (sourceRaw != null && newTargetParentRaw != null && sourceRaw.exists()) {
            if (!newTargetParentRaw.exists()) {
                newTargetParentRaw.mkdirs()
            }
            val targetRaw = File(newTargetParentRaw, targetName)
            if (targetRaw.exists()) {
                targetRaw.deleteRecursively()
            }
            if (sourceRaw.renameTo(targetRaw)) {
                return true
            }
        }

        if (contentResolver != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return trySafMoveDocument(
                sourceFile = sourceFile,
                oldSeriesDir = oldSeriesDir,
                newSeriesDir = newSeriesDir,
                targetName = targetName,
                existingTargetsByName = existingTargetsByName,
                contentResolver = contentResolver,
            )
        }
        return false
    }

    private fun trySafMoveDocument(
        sourceFile: UniFile,
        oldSeriesDir: UniFile,
        newSeriesDir: UniFile,
        targetName: String,
        existingTargetsByName: MutableMap<String, UniFile>?,
        contentResolver: ContentResolver,
    ): Boolean {
        val sourceUri = runCatching { sourceFile.uri }.getOrNull() ?: return false
        val oldParentUri = runCatching { oldSeriesDir.uri }.getOrNull() ?: return false
        val newParentUri = runCatching { newSeriesDir.uri }.getOrNull() ?: return false
        if (sourceUri.scheme != ContentResolver.SCHEME_CONTENT ||
            oldParentUri.scheme != ContentResolver.SCHEME_CONTENT ||
            newParentUri.scheme != ContentResolver.SCHEME_CONTENT
        ) {
            return false
        }
        val authority = sourceUri.authority ?: return false
        if (authority != oldParentUri.authority || authority != newParentUri.authority) {
            return false
        }

        val sourceName = sourceFile.name.orEmpty()
        val targetKey = targetName.lowercase(Locale.ROOT)
        val sourceKey = sourceName.lowercase(Locale.ROOT)
        // Avoid SAF auto-suffixing if another file in target already owns sourceName.
        if (sourceKey != targetKey && existingTargetsByName?.containsKey(sourceKey) == true) {
            return false
        }

        return runCatching {
            existingTargetsByName?.remove(targetKey)?.delete()
            val movedUri =
                DocumentsContract.moveDocument(contentResolver, sourceUri, oldParentUri, newParentUri)
                    ?: return@runCatching false
            if (sourceName != targetName) {
                val renamedUri = DocumentsContract.renameDocument(contentResolver, movedUri, targetName)
                if (renamedUri == null) {
                    DocumentsContract.moveDocument(contentResolver, movedUri, newParentUri, oldParentUri)
                    return@runCatching false
                }
            }
            true
        }.getOrDefault(false)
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
        preResolvedExistingTarget: UniFile? = null,
    ) {
        if (source.isDirectory) {
            val targetDir =
                preResolvedExistingTarget?.takeIf { it.isDirectory }
                    ?: targetParent.findFile(targetName)
                    ?: targetParent.createDirectory(targetName)
                    ?: throw IllegalStateException("Failed to create target chapter directory $targetName")
            source.listFiles().orEmpty().forEach { child ->
                val childName = child.name ?: return@forEach
                copyUniFileRecursive(child, targetDir, childName)
            }
        } else {
            (preResolvedExistingTarget ?: targetParent.findFile(targetName))?.delete()
            val targetFile =
                targetParent.createFile(targetName)
                    ?: throw IllegalStateException("Failed to create target chapter file $targetName")
            source.openInputStream().use { input ->
                targetFile.openOutputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }
}
