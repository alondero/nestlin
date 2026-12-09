package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.util.Redactor

class FakeRaHttpTransport : RaHttpTransport {
    val sent: MutableList<RaHttpRequest> = java.util.concurrent.CopyOnWriteArrayList()

    private val responses: ArrayDeque<(RaHttpRequest) -> RaHttpResponse> = ArrayDeque()
    var defaultResponse: (RaHttpRequest) -> RaHttpResponse = { _ ->
        RaHttpResponse.text(status = 200, body = "{}")
    }

    var doubleCallback: Boolean = false

    var throwOnSend: Throwable? = null

    fun enqueueResponse(response: RaHttpResponse) {
        responses.addLast { _ -> response }
    }

    fun enqueueResponse(status: Int, body: String? = "{}") {
        responses.addLast { _ -> RaHttpResponse.text(status = status, body = body) }
    }

    fun enqueueTransportFailure() {
        responses.addLast { _ ->
            RaHttpResponse(status = JavaHttpClientTransport.RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR, body = null)
        }
    }

    override fun send(request: RaHttpRequest, callback: (RaHttpResponse) -> Unit) {
        val safeRequest = RaHttpRequest(
            url = Redactor.redactUrl(request.url),
            postData = request.postData?.let { Redactor.redactMessage(it) },
            contentType = request.contentType,
            requestId = request.requestId,
        )
        sent += safeRequest
        throwOnSend?.let { throw it }
        val response = synchronized(responses) {
            if (responses.isNotEmpty()) responses.removeFirst() else defaultResponse
        }
        callback(response.invoke(request))
        if (doubleCallback) callback(response.invoke(request))
    }
}
