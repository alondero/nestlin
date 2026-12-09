package com.github.alondero.nestlin.session

import com.sun.jna.Pointer
import com.github.alondero.nestlin.util.Redactor
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RaHttpBridge internal constructor(
    private val bindings: RaFacadeBindings,
    private val handle: Pointer,
    private val transport: RaHttpTransport,
) {
    private val inFlight: MutableMap<Int, RaHttpRequest> = mutableMapOf()
    private val monitor: Any = Any()

    private val responses: ConcurrentLinkedQueue<Pair<Int, RaHttpResponse>> = ConcurrentLinkedQueue()

    @Volatile var responseListener: ((RaHttpRequest, RaHttpResponse) -> Unit)? = null

    private val running = AtomicBoolean(false)
    private val pollExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ra-http-bridge-poll").apply { isDaemon = true }
    }

    val isRunning: Boolean get() = running.get()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        pollExecutor.submit { pollLoop() }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        pollExecutor.shutdown()
        try {
            pollExecutor.awaitTermination(1, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        pollExecutor.shutdownNow()
    }

    private fun pollLoop() {
        while (running.get()) {
            try {
                deliverPendingResponses()
                while (running.get() && drainOne()) {
                }
                deliverPendingResponses()
            } catch (e: UnsatisfiedLinkError) {
                return
            } catch (e: Exception) {
                System.err.println("[RA] HTTP bridge poll error: ${e.javaClass.simpleName}: ${Redactor.redactMessage(e.message)}")
                if (!sleep(POLL_BACKOFF_MS)) return
            }
            if (!sleep(POLL_INTERVAL_MS)) return
        }
    }

    private fun sleep(millis: Long): Boolean = try {
        Thread.sleep(millis)
        true
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }

    private fun drainOne(): Boolean {
        val slot = RaHttpRequestSlot()
        slot.write()
        val has = bindings.ra_facade_dequeue_http_request(handle, slot)
        slot.read()
        if (has == 0) return false

        val request = RaHttpRequest(
            url = bytesToString(slot.url),
            postData = if (slot.hasPostData.toInt() != 0) bytesToString(slot.postData) else null,
            contentType = bytesToString(slot.contentType).takeIf { it.isNotEmpty() },
            requestId = slot.requestId,
        )
        synchronized(monitor) { inFlight[request.requestId] = request }

        try {
            transport.send(request) { response -> onTransportResponse(request.requestId, response) }
        } catch (e: Exception) {
            System.err.println("[RA] HTTP transport rejected a request: ${e.javaClass.simpleName}: ${Redactor.redactMessage(e.message)}")
            deliverResponse(
                request.requestId,
                RaHttpResponse(status = JavaHttpClientTransport.RC_API_SERVER_RESPONSE_CLIENT_ERROR, body = null),
            )
        }
        return true
    }

    private fun onTransportResponse(requestId: Int, response: RaHttpResponse) {
        if (running.get()) responses.add(requestId to response)
    }

    private fun deliverPendingResponses() {
        while (running.get()) {
            val (requestId, response) = responses.poll() ?: return
            deliverResponse(requestId, response)
        }
    }

    private fun deliverResponse(requestId: Int, response: RaHttpResponse) {
        val request = synchronized(monitor) { inFlight.remove(requestId) } ?: return
        val body = response.body
        try {
            bindings.ra_facade_complete_http_request(handle, requestId, response.status, body, body?.size ?: 0)
        } catch (e: UnsatisfiedLinkError) {
            return
        }
        responseListener?.invoke(request, response)
    }

    private fun bytesToString(bytes: ByteArray): String {
        val end = bytes.indexOf(0)
        val trimmed = if (end >= 0) bytes.copyOf(end) else bytes
        return String(trimmed, Charsets.UTF_8)
    }

    companion object {
        private const val POLL_INTERVAL_MS: Long = 20

        private const val POLL_BACKOFF_MS: Long = 200
    }
}
