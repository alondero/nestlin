package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.util.Redactor

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

class RaImageCache(
    private val transport: RaHttpTransport = JavaHttpClientTransport(),
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
) {
    private val inflight: MutableMap<String, CompletableFuture<BufferedImage?>> = ConcurrentHashMap()

    fun fetch(url: String): CompletableFuture<BufferedImage?> {
        if (url.isBlank()) {
            return CompletableFuture.completedFuture(null)
        }
        return inflight.computeIfAbsent(url) { startFetch(it) }
    }

    fun invalidate(url: String) {
        inflight.remove(url)
    }

    fun clear() {
        inflight.values.forEach { it.cancel(false) }
        inflight.clear()
    }

    private fun startFetch(url: String): CompletableFuture<BufferedImage?> {
        val future = CompletableFuture<BufferedImage?>()
        val request = RaHttpRequest(
            url = url,
            postData = null,
            contentType = null,
            requestId = IMAGE_REQUEST_ID,
        )
        transport.send(request) { response ->
            try {
                if (response.status in 200..299) {
                    val bytes = response.body
                    if (bytes == null || bytes.isEmpty()) {
                        future.complete(null)
                    } else if (bytes.size > maxBytes) {
                        System.err.println("[RA] Image ${Redactor.redactUrl(url)} " +
                            "exceeds ${maxBytes}B cap (${bytes.size}B) — dropping")
                        future.complete(null)
                    } else {
                        try {
                            val img = ImageIO.read(ByteArrayInputStream(bytes))
                            future.complete(img)
                        } catch (e: Exception) {
                            System.err.println("[RA] Image decode failed for " +
                                "${Redactor.redactUrl(url)}: ${e.javaClass.simpleName}")
                            future.complete(null)
                        }
                    }
                } else {
                    future.complete(null)
                }
            } catch (e: Throwable) {
                future.complete(null)
            }
        }
        future.whenComplete { _, _ ->
            inflight.remove(url, future)
        }
        return future
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Int = 4 * 1024 * 1024

        const val IMAGE_REQUEST_ID: Int = -1
    }
}
