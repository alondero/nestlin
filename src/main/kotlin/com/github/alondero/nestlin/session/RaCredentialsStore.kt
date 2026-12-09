package com.github.alondero.nestlin.session

import java.util.prefs.Preferences

class RaCredentialsStore(
    internal val prefs: Preferences = Preferences.userRoot().node(PREF_NODE_PATH),
) {
    fun save(credentials: RaCredentials) {
        prefs.put(KEY_USERNAME, credentials.username)
        prefs.put(KEY_TOKEN, credentials.token)
        prefs.flush()
    }

    fun load(): RaCredentials? {
        val username = prefs.get(KEY_USERNAME, null)
        val token = prefs.get(KEY_TOKEN, null)
        if (username.isNullOrEmpty() || token.isNullOrEmpty()) return null
        return RaCredentials(username = username, token = token)
    }

    fun clear() {
        prefs.remove(KEY_USERNAME)
        prefs.remove(KEY_TOKEN)
        prefs.flush()
    }

    companion object {
        private const val PREF_NODE_PATH: String = "/com/github/alondero/nestlin/ra"

        private const val KEY_USERNAME: String = "username"

        private const val KEY_TOKEN: String = "token"
    }
}

data class RaCredentials(
    val username: String,
    val token: String,
) {
    init {
        require(username.isNotEmpty()) { "username must not be empty" }
        require(token.isNotEmpty()) { "token must not be empty" }
    }
}