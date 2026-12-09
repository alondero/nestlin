package com.github.alondero.nestlin.util

object Redactor {

    private val SENSITIVE_PARAMS: Set<String> = setOf(
        "t", "token", "api_token", "password", "pass", "username", "u", "key",
    )

    private const val MIN_TOKEN_LEN: Int = 16

    private val TOKEN_RE = Regex("[A-Za-z0-9]{${MIN_TOKEN_LEN},}")

    fun redactUrl(url: String?): String {
        if (url.isNullOrEmpty()) return url ?: ""
        val q = url.indexOf('?')
        if (q < 0) return url
        val base = url.substring(0, q)
        val query = url.substring(q + 1)
        if (query.isEmpty()) return url
        val redacted = query.split('&').joinToString("&") { pair ->
            val eq = pair.indexOf('=')
            if (eq < 0) {
                pair
            } else {
                val name = pair.substring(0, eq)
                val redactedName = if (name.lowercase() in SENSITIVE_PARAMS) "${name}=***" else pair
                redactedName
            }
        }
        return "$base?$redacted"
    }

    fun redactMessage(message: String?): String {
        if (message.isNullOrEmpty()) return message ?: ""
        return TOKEN_RE.replace(message, "***")
    }

    fun redactLogLine(line: String?): String {
        if (line.isNullOrEmpty()) return line ?: ""
        val urlRe = Regex("https?://[^\\s]+")
        val scrubbed = urlRe.replace(line) { match ->
            redactUrl(match.value)
        }
        return redactMessage(scrubbed)
    }
}