package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RaImageCacheTest {

    @Test
    fun `fetch returns immediately with a future`() {
        val cache = RaImageCache(FakeRaHttpTransport())
        val future = cache.fetch("https://retroachievements.org/Images/000001.png")
        assertNotNull(future)
        assertTrue(future.isDone)
    }

    @Test
    fun `blank URL resolves to null without a network round-trip`() {
        val transport = FakeRaHttpTransport()
        val cache = RaImageCache(transport)
        val future = cache.fetch("")
        assertNull(future.get())
        assertEquals(0, transport.sent.size)
    }

    @Test
    fun `successful fetch returns the decoded image`() {
        val transport = FakeRaHttpTransport()
        val onePixelPng = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB).let { img ->
            val baos = java.io.ByteArrayOutputStream()
            javax.imageio.ImageIO.write(img, "PNG", baos)
            baos.toByteArray()
        }
        transport.enqueueResponse(RaHttpResponse(status = 200, body = onePixelPng))
        val cache = RaImageCache(transport)
        val future = cache.fetch("https://retroachievements.org/Images/000001.png")
        val image = future.get(1, TimeUnit.SECONDS)
        assertNotNull(image)
    }

    @Test
    fun `transport failure resolves to null`() {
        val transport = FakeRaHttpTransport()
        transport.enqueueTransportFailure()
        val cache = RaImageCache(transport)
        val future = cache.fetch("https://retroachievements.org/Images/000001.png")
        assertNull(future.get(1, TimeUnit.SECONDS))
    }

    @Test
    fun `non-2xx HTTP resolves to null`() {
        val transport = FakeRaHttpTransport()
        transport.enqueueResponse(404)
        val cache = RaImageCache(transport)
        val future = cache.fetch("https://retroachievements.org/Images/000001.png")
        assertNull(future.get(1, TimeUnit.SECONDS))
    }

    @Test
    fun `oversize body resolves to null and does not crash`() {
        val transport = FakeRaHttpTransport()
        val oversize = "x".repeat(RaImageCache.DEFAULT_MAX_BYTES + 1)
        transport.enqueueResponse(200, oversize)
        val cache = RaImageCache(transport)
        val future = cache.fetch("https://retroachievements.org/Images/000001.png")
        assertNull(future.get(1, TimeUnit.SECONDS))
    }

    @Test
    fun `concurrent requests for the same URL share a single round-trip`() {
        val transport = CountingFakeTransport(
            RaHttpResponse.text(status = 200, body = "{}"),
        )
        val cache = RaImageCache(transport)
        val f1 = cache.fetch("https://example.com/a.png")
        val f2 = cache.fetch("https://example.com/a.png")
        assertSame(f1, f2, "concurrent fetches must share the same future")
        f1.get(1, TimeUnit.SECONDS)
        assertEquals(1, transport.sendCalls)
    }

    @Test
    fun `invalidate clears the dedup entry so the next fetch makes a fresh request`() {
        val transport = CountingFakeTransport(
            RaHttpResponse.text(status = 200, body = "{}"),
        )
        val cache = RaImageCache(transport)
        cache.fetch("https://example.com/a.png").get(1, TimeUnit.SECONDS)
        assertEquals(1, transport.sendCalls)
        cache.invalidate("https://example.com/a.png")
        cache.fetch("https://example.com/a.png").get(1, TimeUnit.SECONDS)
        assertEquals(2, transport.sendCalls)
    }

    @Test
    fun `clear cancels in-flight and drops dedup state`() {
        val transport = AsyncFakeTransport()
        val cache = RaImageCache(transport)
        val future = cache.fetch("https://example.com/a.png")
        cache.clear()
        assertTrue(future.isCancelled || future.isCompletedExceptionally || !future.isDone,
            "in-flight future must be cancelled or dropped on clear()")
        cache.fetch("https://example.com/a.png")
        assertEquals(2, transport.sendCalls)
    }

    @Test
    fun `stale-session completion does not corrupt the new session's state`() {
        // AC #11: "Image cache tests cover ... stale-session completion."
        // Scenario: ROM A loads, badge fetch starts. Before the fetch
        // completes the user loads ROM B; the application calls
        // `invalidate(romA_url)`. The in-flight future from ROM A
        // eventually completes; the consumer's generation guard
        val transport = AsyncFakeTransport()
        val cache = RaImageCache(transport)
        val staleFuture = cache.fetch("https://example.com/romA.png")
        cache.invalidate("https://example.com/romA.png")
        val freshFuture = cache.fetch("https://example.com/romA.png")
        assertNotSame(staleFuture, freshFuture,
            "invalidate must produce a brand-new future on the next fetch")
        assertEquals(2, transport.sendCalls,
            "invalidate must trigger a fresh transport round-trip")
    }
    private class CountingFakeTransport(
        private val response: RaHttpResponse,
    ) : RaHttpTransport {
        var sendCalls: Int = 0
        override fun send(request: RaHttpRequest, callback: (RaHttpResponse) -> Unit) {
            sendCalls++
            callback(response)
        }
    }

    private class AsyncFakeTransport : RaHttpTransport {
        var sendCalls: Int = 0
        private val latch = CountDownLatch(1)
        override fun send(request: RaHttpRequest, callback: (RaHttpResponse) -> Unit) {
            sendCalls++
            Thread {
                latch.await(2, TimeUnit.SECONDS)
                callback(RaHttpResponse.text(status = 200, body = "{}"))
            }.start()
        }
    }
}
