package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState
import kotlin.random.Random

object LibraryTrackerFilter {
    const val PREF_PREFIX = "pref_filter_tracking_"

    fun prefKey(trackerId: Int): String = "$PREF_PREFIX$trackerId"

    fun hasActive(
        overallTrackedState: Int,
        perTrackerStates: Map<Int, TriStateFilterState>,
    ): Boolean =
        overallTrackedState != TriStateFilterState.IGNORE.rawValue || perTrackerStates.values.any { it != TriStateFilterState.IGNORE }

    fun matches(
        mangaTrackIds: Set<Int>,
        overallTrackedState: Int,
        perTrackerStates: Map<Int, TriStateFilterState>,
        loggedTrackerIds: Set<Int>,
    ): Boolean {
        if (overallTrackedState == TriStateFilterState.INCLUDE.rawValue) {
            if (mangaTrackIds.none { it in loggedTrackerIds }) return false
        } else if (overallTrackedState == TriStateFilterState.EXCLUDE.rawValue) {
            if (mangaTrackIds.any { it in loggedTrackerIds }) return false
        }

        val excludedIds = perTrackerStates.filterValues { it == TriStateFilterState.EXCLUDE }.keys
        if (excludedIds.isNotEmpty() && mangaTrackIds.any { it in excludedIds }) return false

        val includedIds = perTrackerStates.filterValues { it == TriStateFilterState.INCLUDE }.keys
        if (includedIds.isNotEmpty() && mangaTrackIds.none { it in includedIds }) return false

        return true
    }

    fun matchesLegacy(
        mangaTrackIds: Set<Int>,
        overallTrackedState: Int,
        legacyTrackerId: Int?,
        loggedTrackerIds: Set<Int>,
    ): Boolean {
        if (overallTrackedState == TriStateFilterState.IGNORE.rawValue) return true
        val perTrackerStates =
            if (legacyTrackerId != null) {
                mapOf(legacyTrackerId to TriStateFilterState.fromRawValue(overallTrackedState))
            } else {
                emptyMap()
            }
        return matches(
            mangaTrackIds = mangaTrackIds,
            overallTrackedState = if (legacyTrackerId != null) TriStateFilterState.IGNORE.rawValue else overallTrackedState,
            perTrackerStates = perTrackerStates,
            loggedTrackerIds = loggedTrackerIds,
        )
    }
}

object LibrarySortComparators {
    fun computeTrackerMean(normalizedScores: Collection<Float>): Float? {
        val positive = normalizedScores.filter { it > 0f }
        return if (positive.isEmpty()) null else positive.average().toFloat()
    }

    fun compareTrackerMean(
        score1: Float?,
        score2: Float?,
        ascending: Boolean,
    ): Int {
        val s1 = score1?.takeIf { it > 0f }
        val s2 = score2?.takeIf { it > 0f }
        return when {
            s1 == null && s2 == null -> 0
            s1 == null -> 1
            s2 == null -> -1
            ascending -> s2.compareTo(s1)
            else -> s1.compareTo(s2)
        }
    }

    fun compareLatestChapter(
        latestUpload1: Long,
        latestUpload2: Long,
        ascending: Boolean,
    ): Int {
        val cmp = latestUpload2.compareTo(latestUpload1)
        return if (ascending) cmp else -cmp
    }

    fun compareLastUpdate(
        lastUpdate1: Long,
        lastUpdate2: Long,
        ascending: Boolean,
    ): Int {
        val cmp = lastUpdate2.compareTo(lastUpdate1)
        return if (ascending) cmp else -cmp
    }

    fun randomSortKey(
        seed: Int,
        mangaId: Long,
    ): Long {
        var z = mangaId xor (seed.toLong() * -0x61c8864680b583ebL)
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun compareRandom(
        seed: Int,
        mangaId1: Long,
        mangaId2: Long,
    ): Int {
        val keyCmp = randomSortKey(seed, mangaId1).compareTo(randomSortKey(seed, mangaId2))
        return if (keyCmp != 0) keyCmp else mangaId1.compareTo(mangaId2)
    }

    fun nextRandomSeed(
        currentSeed: Int,
        random: Random = Random.Default,
    ): Int {
        var next = random.nextInt()
        while (next == 0 || next == currentSeed) {
            next = random.nextInt()
        }
        return next
    }
}
