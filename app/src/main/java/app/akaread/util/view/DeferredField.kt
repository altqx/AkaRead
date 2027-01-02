package app.akaread.util.view

import kotlinx.coroutines.CompletableDeferred

/**
 * Field that can be initialized later. Users can suspend while waiting for the field to initialize.
 *
 * @author nulldev
 */
class DeferredField<T> {
    @Volatile
    var content: T? = null

    @Volatile
    var initialized = false
        private set

    private val initializedSignal = CompletableDeferred<Unit>()

    /**
     * Initialize the field
     */
    fun initialize(content: T) {
        synchronized(this) {
            if (initialized) return
            this.content = content
            initialized = true
        }
        initializedSignal.complete(Unit)
    }

    fun set(content: T) {
        synchronized(this) {
            this.content = content
            initialized = true
        }
        initializedSignal.complete(Unit)
    }

    /**
     * Will only suspend if !initialized.
     */
    suspend fun get(): T? {
        if (!initialized) {
            initializedSignal.await()
        }
        return content
    }
}
