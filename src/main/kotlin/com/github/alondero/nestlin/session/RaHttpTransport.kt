package com.github.alondero.nestlin.session

interface RaHttpTransport {
    fun send(request: RaHttpRequest, callback: (RaHttpResponse) -> Unit)
}

data class RaHttpRequest(
    val url: String,
    val postData: String?,
    val contentType: String?,
    val requestId: Int,
)

class RaHttpResponse(
    val status: Int,
    val body: ByteArray?,
) {
    companion object {
        fun text(status: Int, body: String?): RaHttpResponse =
            RaHttpResponse(status, body?.toByteArray(Charsets.UTF_8))
    }
}

class JavaHttpClientTransport(
    private val userAgent: String = DEFAULT_USER_AGENT,
    private val connectTimeoutMillis: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val requestTimeoutMillis: Int = DEFAULT_REQUEST_TIMEOUT_MS,
) : RaHttpTransport {

    private val client: java.net.http.HttpClient = java.net.http.HttpClient.newBuilder()
        .connectTimeout(java.time.Duration.ofMillis(connectTimeoutMillis.toLong()))
        .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
        .build()

    override fun send(request: RaHttpRequest, callback: (RaHttpResponse) -> Unit) {
        val javaReq = try {
            buildRequest(request)
        } catch (e: IllegalArgumentException) {
            callback(RaHttpResponse(status = RC_API_SERVER_RESPONSE_CLIENT_ERROR, body = null))
            return
        }

        client.sendAsync(javaReq, java.net.http.HttpResponse.BodyHandlers.ofByteArray())
            .whenComplete { resp, ex ->
                if (ex != null) {
                    callback(RaHttpResponse(status = RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR, body = null))
                } else {
                    callback(RaHttpResponse(status = resp.statusCode(), body = resp.body()))
                }
            }
    }

    private fun buildRequest(request: RaHttpRequest): java.net.http.HttpRequest =
        if (request.postData.isNullOrEmpty()) {
            java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(request.url))
                .timeout(java.time.Duration.ofMillis(requestTimeoutMillis.toLong()))
                .header("User-Agent", userAgent)
                .GET()
                .build()
        } else {
            java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(request.url))
                .timeout(java.time.Duration.ofMillis(requestTimeoutMillis.toLong()))
                .header("User-Agent", userAgent)
                .header("Content-Type", request.contentType ?: "application/x-www-form-urlencoded")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(request.postData))
                .build()
        }

    companion object {
        const val DEFAULT_USER_AGENT: String =
            "Nestlin/1.0 (https://github.com/alondero/nestlin) rcheevos/12.4.0"

        const val DEFAULT_CONNECT_TIMEOUT_MS: Int = 10_000
        const val DEFAULT_REQUEST_TIMEOUT_MS: Int = 30_000

        const val RC_API_SERVER_RESPONSE_CLIENT_ERROR: Int = -1

        const val RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR: Int = -2
    }
}