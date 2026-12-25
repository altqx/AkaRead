package app.akaread.extension.abi

import java.util.concurrent.atomic.AtomicInteger

class PackageNameSpoofController(
    private val nanoTime: () -> Long = System::nanoTime,
    private val stackTraceProvider: () -> Array<StackTraceElement> = { Thread.currentThread().stackTrace },
    private val latchGraceNanos: Long = DEFAULT_LATCH_GRACE_NANOS,
    private val trailingWindowNanos: Long = DEFAULT_TRAILING_WINDOW_NANOS,
) {
    private val stateLock = Any()
    private val activeScopes = AtomicInteger(0)
    private val inSpoofLookup = ThreadLocal<Boolean>()

    @Volatile
    private var state: Int = STATE_IDLE

    @Volatile
    private var trailingDeadlineNanos: Long = 0L

    @Volatile
    private var latchDeadlineNanos: Long = 0L

    val isCompleted: Boolean
        get() = state == STATE_COMPLETED

    fun enterScope(): Boolean {
        if (state == STATE_COMPLETED) return false
        activeScopes.incrementAndGet()
        return true
    }

    fun exitScope() {
        val remaining = activeScopes.decrementAndGet()
        if (remaining > 0 || state == STATE_COMPLETED) return
        synchronized(stateLock) {
            if (activeScopes.get() > 0) return
            when (state) {
                STATE_COMPLETED -> return
                STATE_LATCHING -> {
                    if (nanoTime() - latchDeadlineNanos >= 0L) {
                        state = STATE_COMPLETED
                    }
                }
                else -> {
                    trailingDeadlineNanos = nanoTime() + trailingWindowNanos
                    state = STATE_TRAILING
                }
            }
        }
    }

    inline fun <T> withSpoofing(block: () -> T): T {
        if (!enterScope()) return block()
        return try {
            block()
        } finally {
            exitScope()
        }
    }

    fun shouldInspect(): Boolean {
        val currentState = state
        if (currentState == STATE_COMPLETED) return false
        if (activeScopes.get() > 0) return true
        return when (currentState) {
            STATE_IDLE -> false
            STATE_LATCHING -> {
                if (nanoTime() - latchDeadlineNanos >= 0L) {
                    synchronized(stateLock) {
                        if (state == STATE_LATCHING && activeScopes.get() <= 0 && nanoTime() - latchDeadlineNanos >= 0L) {
                            state = STATE_COMPLETED
                        }
                    }
                    state != STATE_COMPLETED
                } else {
                    true
                }
            }
            STATE_TRAILING -> {
                if (nanoTime() - trailingDeadlineNanos >= 0L) {
                    synchronized(stateLock) {
                        if (state == STATE_TRAILING && activeScopes.get() <= 0 && nanoTime() - trailingDeadlineNanos >= 0L) {
                            state = STATE_IDLE
                        }
                    }
                    activeScopes.get() > 0 || state != STATE_IDLE
                } else {
                    true
                }
            }
            else -> false
        }
    }

    fun resolveSpoofedOrNull(spoofedPackageName: () -> String): String? {
        if (!shouldInspect()) return null
        if (inSpoofLookup.get() == true) return null

        val matched =
            try {
                isChromiumBuildOrApkInfoCaller(stackTraceProvider())
            } catch (_: Exception) {
                false
            }
        if (!matched) return null

        recordChromiumSpoofHit()
        inSpoofLookup.set(true)
        return try {
            spoofedPackageName()
        } catch (_: Exception) {
            null
        } finally {
            inSpoofLookup.remove()
        }
    }

    fun resolvePackageName(
        realPackageName: () -> String,
        spoofedPackageName: () -> String,
    ): String {
        if (!shouldInspect()) return realPackageName()
        return resolveSpoofedOrNull(spoofedPackageName) ?: realPackageName()
    }

    private fun recordChromiumSpoofHit() {
        if (state >= STATE_LATCHING) return
        synchronized(stateLock) {
            if (state < STATE_LATCHING) {
                latchDeadlineNanos = nanoTime() + latchGraceNanos
                state = STATE_LATCHING
            }
        }
    }

    companion object {
        private const val STATE_IDLE = 0
        private const val STATE_TRAILING = 1
        private const val STATE_LATCHING = 2
        private const val STATE_COMPLETED = 3

        private const val MAX_STACK_FRAMES = 12
        const val DEFAULT_LATCH_GRACE_NANOS = 500_000_000L
        const val DEFAULT_TRAILING_WINDOW_NANOS = 1_000_000_000L

        internal fun isChromiumBuildOrApkInfoCaller(stackTrace: Array<StackTraceElement>): Boolean {
            val limit = minOf(stackTrace.size, MAX_STACK_FRAMES)
            for (i in 0 until limit) {
                val trace = stackTrace[i]
                val className = trace.className
                if ((
                        className.equals("org.chromium.base.BuildInfo", ignoreCase = true) ||
                            className.equals("org.chromium.base.ApkInfo", ignoreCase = true)
                    ) &&
                    (
                        trace.methodName.equals("getAll", ignoreCase = true) ||
                            trace.methodName.equals("getPackageName", ignoreCase = true) ||
                            trace.methodName == "<init>"
                    )
                ) {
                    return true
                }
            }
            return false
        }
    }
}

object WebViewPackageSpoofGate {
    // Chromium caches hostPackageName in BuildInfo/ApkInfo singletons once per process to populate X-Requested-With.
    @PublishedApi
    internal val controller = PackageNameSpoofController()

    inline fun <T> withSpoofing(block: () -> T): T = controller.withSpoofing(block)

    fun shouldInspect(): Boolean = controller.shouldInspect()

    fun resolveSpoofedOrNull(spoofedPackageName: () -> String): String? =
        controller.resolveSpoofedOrNull(spoofedPackageName)

    fun resolvePackageName(
        realPackageName: () -> String,
        spoofedPackageName: () -> String,
    ): String = controller.resolvePackageName(realPackageName, spoofedPackageName)
}
