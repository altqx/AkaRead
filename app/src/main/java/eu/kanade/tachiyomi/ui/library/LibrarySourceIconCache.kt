package eu.kanade.tachiyomi.ui.library

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.icon
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchUI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Source icons for the library's source badges, looked up once per source id.
 *
 * Finding an extension's icon means scanning every installed extension for the source (and
 * loading it from the package manager the first time). Doing that synchronously while binding
 * library items stalls scrolling — a screenful of items from different sources would each pay
 * an APK/package load on the main thread. So [get] only ever reads the cache (returning null,
 * i.e. no badge yet, while an icon is still loading); the load itself happens on IO, after
 * which [onIconsLoaded] is invoked on the main thread so the visible badges can be rebound.
 *
 * Each holder gets its own [Drawable] made from the cached constant state, since one
 * drawable instance can't be shown by several views at once.
 */
class LibrarySourceIconCache(
    private val sourceManager: SourceManager,
    private val onIconsLoaded: () -> Unit = {},
) {
    // Null values are cached too (stub sources have no icon), so a plain synchronized map:
    // ConcurrentHashMap rejects nulls. Reads come from the main thread, writes from IO.
    private val states = HashMap<Long, Drawable.ConstantState?>()
    private val pending = ConcurrentHashMap.newKeySet<Long>()
    private val notifyScheduled = AtomicBoolean(false)

    /** Returns a new drawable of [sourceId]'s icon, or null if it has none or has not loaded yet. */
    fun get(
        context: Context,
        sourceId: Long,
    ): Drawable? {
        val state =
            synchronized(states) {
                if (states.containsKey(sourceId)) {
                    states[sourceId]
                } else {
                    null
                }
            }
        if (state != null || isLoaded(sourceId)) return state?.newDrawable(context.resources)
        loadAsync(context.applicationContext, sourceId)
        return null
    }

    /** Whether [sourceId]'s icon lookup has finished (with or without finding an icon). */
    fun isLoaded(sourceId: Long): Boolean = synchronized(states) { states.containsKey(sourceId) }

    private fun loadAsync(
        context: Context,
        sourceId: Long,
    ) {
        if (!pending.add(sourceId)) return
        launchIO {
            try {
                val icon =
                    try {
                        if (sourceId == LocalSource.ID) {
                            ContextCompat.getDrawable(context, R.mipmap.ic_local_source)
                        } else {
                            sourceManager.get(sourceId)?.icon()
                        }
                    } catch (e: Exception) {
                        null
                    }
                synchronized(states) { states[sourceId] = icon?.constantState }
            } finally {
                pending.remove(sourceId)
            }
            scheduleNotify()
        }
    }

    /** Coalesces bursts of icon loads into a single main-thread rebind. */
    private fun scheduleNotify() {
        if (!notifyScheduled.compareAndSet(false, true)) return
        launchUI {
            notifyScheduled.set(false)
            onIconsLoaded()
        }
    }
}
