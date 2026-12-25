package app.akaread.ui.reader.loader

internal object PageLoadScheduler {
    const val UNCAPPED_PAGES_BEHIND = 2
    const val LIMITED_PAGES_AHEAD = 4
    const val MAX_WAVE_SIZE = 5
    const val RETAINED_WAVES = 3

    fun isLoadAheadCapped(
        loadAheadOnlyOverWifi: Boolean,
        isConnectedToWifi: Boolean,
        isActiveNetworkMetered: Boolean,
    ): Boolean = loadAheadOnlyOverWifi && (!isConnectedToWifi || isActiveNetworkMetered)

    fun computeLoadAheadWindow(
        totalPages: Int,
        currentIndex: Int,
        preloadSize: Int,
        isLoadAheadCapped: Boolean,
    ): IntRange {
        if (totalPages <= 0) return IntRange.EMPTY
        val clampedIndex = currentIndex.coerceIn(0, totalPages - 1)
        if (!isLoadAheadCapped) {
            val ahead = preloadSize.coerceAtLeast(1)
            val start = (clampedIndex - UNCAPPED_PAGES_BEHIND).coerceAtLeast(0)
            val end = (clampedIndex.toLong() + ahead.toLong()).coerceAtMost((totalPages - 1).toLong()).toInt()
            return start..end
        }
        val ahead = minOf(LIMITED_PAGES_AHEAD, preloadSize.coerceAtLeast(0))
        val start = (clampedIndex - 1).coerceAtLeast(0)
        val end = (clampedIndex + ahead).coerceAtMost(totalPages - 1)
        return start..end
    }

    fun planPrioritizedIndices(
        totalPages: Int,
        currentIndex: Int,
        window: IntRange,
        isAlreadyReady: (Int) -> Boolean = { false },
    ): List<Int> {
        if (totalPages <= 0 || window.isEmpty()) return emptyList()
        val clampedIndex = currentIndex.coerceIn(0, totalPages - 1)
        return buildList(totalPages) {
            add(clampedIndex)
            if (clampedIndex + 1 < totalPages) add(clampedIndex + 1)
            if (clampedIndex - 1 >= 0) add(clampedIndex - 1)
            for (index in (clampedIndex + 2) until totalPages) {
                add(index)
            }
            for (index in (clampedIndex - 2) downTo 0) {
                add(index)
            }
        }.filter { it in window && !isAlreadyReady(it) }
    }

    fun chunkedLoadWaves(
        indices: List<Int>,
        startSize: Int = 1,
        maxSize: Int = MAX_WAVE_SIZE,
    ): List<List<Int>> {
        require(startSize >= 1) { "startSize must be at least 1, was $startSize" }
        require(maxSize >= startSize) { "maxSize must be at least startSize ($startSize), was $maxSize" }
        if (indices.isEmpty()) return emptyList()

        val result = ArrayList<List<Int>>()
        var chunkSize = startSize
        var offset = 0
        while (offset < indices.size) {
            val end = (offset + chunkSize).coerceAtMost(indices.size)
            result.add(indices.subList(offset, end).toList())
            offset = end
            if (chunkSize < maxSize) {
                chunkSize += 1
            }
        }
        return result
    }

    fun activeWaveIndices(
        waves: List<List<Int>>,
        retainedWaves: Int = RETAINED_WAVES,
    ): Set<Int> {
        if (retainedWaves <= 0) return emptySet()
        return waves.take(retainedWaves).flatten().toSet()
    }
}
