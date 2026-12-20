package app.akaread.data.track.auth

import app.akaread.core.common.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class OAuthTokenManagerTest {
    private data class FakeToken(
        val access: String,
        val expiresAtMillis: Long,
    )

    private class FakeClock(
        @Volatile var now: Long,
    ) : Clock {
        override fun nowMillis(): Long = now
    }

    private class FakeTokenStore(
        initial: String? = null,
    ) {
        @Volatile
        var rawValue: String? = initial
        val persistCalls = mutableListOf<String>()
        val deleteCalls = AtomicInteger(0)
        val expiredMarks = AtomicInteger(0)
        val expiredClears = AtomicInteger(0)
    }

    private fun createManager(
        clock: FakeClock,
        store: FakeTokenStore,
        loadOverride: (() -> FakeToken?)? = null,
    ): OAuthTokenManager<FakeToken> =
        OAuthTokenManager(
            trackerName = "TestTracker",
            loadToken =
                loadOverride ?: {
                    store.rawValue
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?.split("|")
                        ?.let { FakeToken(it[0], it[1].toLong()) }
                },
            persistToken = { token ->
                val encoded = "${token.access}|${token.expiresAtMillis}"
                store.persistCalls.add(encoded)
                store.rawValue = encoded
            },
            deleteToken = {
                store.deleteCalls.incrementAndGet()
                store.rawValue = null
            },
            isExpired = { token, nowMillis -> nowMillis >= token.expiresAtMillis },
            markAuthExpired = { store.expiredMarks.incrementAndGet() },
            clearAuthExpired = { store.expiredClears.incrementAndGet() },
            clock = clock,
        )

    @Test
    fun concurrentRefreshExecutesOnlyOnceUnderContention() {
        val clock = FakeClock(now = 1_000L)
        val store = FakeTokenStore(initial = "stale|500")
        val manager = createManager(clock, store)

        val refreshCount = AtomicInteger(0)
        val threads = 8
        val readyGate = CountDownLatch(threads)
        val startGate = CountDownLatch(1)
        val doneGate = CountDownLatch(threads)
        val results = mutableListOf<String>()
        val executor = Executors.newFixedThreadPool(threads)

        try {
            repeat(threads) {
                executor.submit {
                    try {
                        readyGate.countDown()
                        startGate.await()
                        val token =
                            manager.requireValidToken { current ->
                                assertEquals("stale", current.access)
                                refreshCount.incrementAndGet()
                                FakeToken("fresh", expiresAtMillis = 5_000L)
                            }
                        synchronized(results) {
                            results.add(token.access)
                        }
                    } finally {
                        doneGate.countDown()
                    }
                }
            }

            assertTrue(readyGate.await(5, TimeUnit.SECONDS))
            startGate.countDown()
            assertTrue(doneGate.await(5, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }

        assertEquals(1, refreshCount.get())
        assertEquals(List(threads) { "fresh" }, results)
        assertEquals("fresh|5000", store.rawValue)
        assertEquals(1, store.expiredClears.get())
        assertEquals(0, store.expiredMarks.get())
    }

    @Test
    fun expiryUsesInjectedClockDeterministically() {
        val clock = FakeClock(now = 999L)
        val store = FakeTokenStore(initial = "tok1|1000")
        val manager = createManager(clock, store)

        var refreshCalls = 0
        val beforeExpiry =
            manager.requireValidToken {
                refreshCalls++
                FakeToken("tok2", expiresAtMillis = 2_000L)
            }
        assertEquals("tok1", beforeExpiry.access)
        assertEquals(0, refreshCalls)
        assertFalse(manager.isExpired(beforeExpiry))

        clock.now = 1_000L
        assertTrue(manager.isExpired(beforeExpiry))
        val afterExpiry =
            manager.requireValidToken {
                refreshCalls++
                FakeToken("tok2", expiresAtMillis = 2_000L)
            }
        assertEquals("tok2", afterExpiry.access)
        assertEquals(1, refreshCalls)
    }

    @Test
    fun refreshFailureMarksAuthExpiredOnlyOnAuthRejectionOrMissingToken() {
        val clock = FakeClock(now = 2_000L)
        val store = FakeTokenStore(initial = "expired|1000")
        val manager = createManager(clock, store)

        var threwNull = false
        try {
            manager.requireValidToken { null }
        } catch (_: IOException) {
            threwNull = true
        }
        assertTrue(threwNull)
        assertEquals(1, store.expiredMarks.get())

        for (code in listOf(400, 401, 403)) {
            var threwAuth = false
            try {
                manager.requireValidToken { throw OAuthRefreshHttpException(code) }
            } catch (e: OAuthRefreshHttpException) {
                assertEquals(code, e.statusCode)
                threwAuth = true
            }
            assertTrue(threwAuth)
        }
        assertEquals(4, store.expiredMarks.get())

        for (code in listOf(500, 502, 503)) {
            var threwServer = false
            try {
                manager.requireValidToken { throw OAuthRefreshHttpException(code) }
            } catch (e: OAuthRefreshHttpException) {
                assertEquals(code, e.statusCode)
                threwServer = true
            }
            assertTrue(threwServer)
        }
        assertEquals(4, store.expiredMarks.get())

        var threwOffline = false
        try {
            manager.requireValidToken { throw IOException("offline") }
        } catch (_: IOException) {
            threwOffline = true
        }
        assertTrue(threwOffline)
        assertEquals(4, store.expiredMarks.get())

        var threwRuntime = false
        try {
            manager.requireValidToken { throw IllegalStateException("bad payload") }
        } catch (_: IOException) {
            threwRuntime = true
        }
        assertTrue(threwRuntime)
        assertEquals(4, store.expiredMarks.get())

        val unauthenticatedStore = FakeTokenStore(initial = null)
        val unauthenticatedManager = createManager(clock, unauthenticatedStore)
        var threwUnauth = false
        try {
            unauthenticatedManager.requireValidToken { FakeToken("unused", 9_999L) }
        } catch (_: IOException) {
            threwUnauth = true
        }
        assertTrue(threwUnauth)
        assertEquals(0, unauthenticatedStore.expiredMarks.get())
    }

    @Test
    fun clearAndSaveNullDeleteTokenWithoutPersistingLiteralNull() {
        val clock = FakeClock(now = 1_000L)
        val store = FakeTokenStore()
        var loadCalls = 0
        val manager =
            createManager(clock, store) {
                loadCalls++
                store.rawValue?.let { raw ->
                    raw.split("|").let { FakeToken(it[0], it[1].toLong()) }
                }
            }

        manager.saveToken(FakeToken("abc", expiresAtMillis = 5_000L))
        assertEquals("abc|5000", store.rawValue)
        assertEquals(1, store.persistCalls.size)

        manager.clear()
        assertNull(store.rawValue)
        assertNull(manager.getToken())
        assertEquals(1, store.deleteCalls.get())
        assertEquals(1, store.persistCalls.size)
        assertEquals(0, loadCalls)

        manager.saveToken(null)
        assertNull(store.rawValue)
        assertEquals(2, store.deleteCalls.get())
        assertEquals(1, store.persistCalls.size)
        assertFalse(store.persistCalls.any { it == "null" })
    }
}
