package app.akaread.extension.abi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class WebViewPackageSpoofGateTest {
    @Test
    fun idleAndPostLatchCallsNeverWalkStackTraceWhileChromiumInitSpoofsAndLatches() {
        val clock = AtomicLong(1_000_000L)
        val stackWalks = AtomicInteger(0)
        val currentStack =
            AtomicReference(
                arrayOf(
                    StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                    StackTraceElement("android.app.ContextImpl", "getSharedPreferences", "ContextImpl.java", 500),
                ),
            )
        val controller =
            PackageNameSpoofController(
                nanoTime = clock::get,
                stackTraceProvider = {
                    stackWalks.incrementAndGet()
                    currentStack.get()
                },
                latchGraceNanos = 500L,
                trailingWindowNanos = 1_000L,
            )

        assertEquals("app.akaread", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
        assertEquals(0, stackWalks.get())

        val spoofedDuringScope =
            controller.withSpoofing {
                assertEquals("app.akaread", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
                assertEquals(1, stackWalks.get())

                currentStack.set(
                    arrayOf(
                        StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                        StackTraceElement("org.chromium.base.ApkInfo", "<init>", "ApkInfo.java", 42),
                    ),
                )
                val first = controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" })

                clock.addAndGet(200L)
                currentStack.set(
                    arrayOf(
                        StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                        StackTraceElement("org.chromium.base.BuildInfo", "getAll", "BuildInfo.java", 88),
                    ),
                )
                val second = controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" })
                first to second
            }
        assertEquals("com.android.chrome" to "com.android.chrome", spoofedDuringScope)
        assertFalse(controller.isCompleted)

        clock.addAndGet(300L)
        val walksBeforeLatchComplete = stackWalks.get()
        assertEquals("app.akaread", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
        assertTrue(controller.isCompleted)
        assertEquals(walksBeforeLatchComplete, stackWalks.get())

        val postLatch =
            controller.withSpoofing {
                controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" })
            }
        assertEquals("app.akaread", postLatch)
        assertEquals(walksBeforeLatchComplete, stackWalks.get())
    }

    @Test
    fun trailingWindowHandlesAsyncChromiumInitAndReturnsToIdleWhenUnused() {
        val clock = AtomicLong(10_000L)
        val stackWalks = AtomicInteger(0)
        val currentStack =
            AtomicReference(
                arrayOf(
                    StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                    StackTraceElement("androidx.work.WorkManager", "getInstance", "WorkManager.java", 10),
                ),
            )
        val controller =
            PackageNameSpoofController(
                nanoTime = clock::get,
                stackTraceProvider = {
                    stackWalks.incrementAndGet()
                    currentStack.get()
                },
                latchGraceNanos = 500L,
                trailingWindowNanos = 1_000L,
            )

        controller.withSpoofing { }

        clock.addAndGet(1_000L)
        assertEquals("app.akaread", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
        assertEquals(0, stackWalks.get())
        assertFalse(controller.isCompleted)

        controller.withSpoofing { }
        clock.addAndGet(250L)
        currentStack.set(
            arrayOf(
                StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                StackTraceElement("org.chromium.base.ApkInfo", "getPackageName", "ApkInfo.java", 64),
            ),
        )
        assertEquals("com.android.chrome", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
        assertEquals(1, stackWalks.get())

        clock.addAndGet(500L)
        assertEquals("app.akaread", controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
        assertTrue(controller.isCompleted)
        assertEquals(1, stackWalks.get())
    }

    @Test
    fun reentrantSpoofLookupDoesNotRecurseAndConcurrentScopesStayBalanced() {
        val clock = AtomicLong(500L)
        val stackWalks = AtomicInteger(0)
        val controller =
            PackageNameSpoofController(
                nanoTime = clock::get,
                stackTraceProvider = {
                    stackWalks.incrementAndGet()
                    arrayOf(
                        StackTraceElement("app.akaread.App", "getPackageName", "App.kt", 250),
                        StackTraceElement("org.chromium.base.BuildInfo", "<init>", "BuildInfo.java", 10),
                    )
                },
                latchGraceNanos = 500L,
                trailingWindowNanos = 1_000L,
            )

        var nestedResult: String? = null
        val spoofed =
            controller.withSpoofing {
                controller.resolvePackageName(
                    realPackageName = { "app.akaread" },
                    spoofedPackageName = {
                        nestedResult = controller.resolvePackageName({ "app.akaread" }, { "com.android.chrome" })
                        "com.android.chrome"
                    },
                )
            }
        assertEquals("com.android.chrome", spoofed)
        assertEquals("app.akaread", nestedResult)
        assertEquals(1, stackWalks.get())

        val concurrentController =
            PackageNameSpoofController(
                nanoTime = clock::get,
                stackTraceProvider = { emptyArray() },
                latchGraceNanos = 500L,
                trailingWindowNanos = 1_000L,
            )
        val pool = Executors.newFixedThreadPool(4)
        val start = CountDownLatch(1)
        val done = CountDownLatch(4)
        try {
            repeat(4) {
                pool.submit {
                    start.await()
                    repeat(250) {
                        concurrentController.withSpoofing {
                            concurrentController.resolvePackageName({ "app.akaread" }, { "com.android.chrome" })
                        }
                    }
                    done.countDown()
                }
            }
            start.countDown()
            done.await()
        } finally {
            pool.shutdownNow()
        }
        clock.addAndGet(2_000L)
        assertEquals("app.akaread", concurrentController.resolvePackageName({ "app.akaread" }, { "com.android.chrome" }))
    }
}
