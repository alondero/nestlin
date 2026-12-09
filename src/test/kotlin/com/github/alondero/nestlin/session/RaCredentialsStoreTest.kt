package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.prefs.AbstractPreferences
import java.util.prefs.Preferences

class RaCredentialsStoreTest {

    private fun memoryPrefs(): Preferences = InMemoryPreferences()

    @Test
    fun `load returns null when nothing has been saved`() {
        val store = RaCredentialsStore(memoryPrefs())
        assertNull(store.load())
    }

    @Test
    fun `save and load round-trip the username and token`() {
        val store = RaCredentialsStore(memoryPrefs())
        val credentials = RaCredentials(
            username = "Alice42",
            token = "ABCDEFGHIJ1234567890ABCDEFGHIJ12",
        )
        store.save(credentials)
        val loaded = store.load()
        assertNotNull(loaded)
        assertEquals("Alice42", loaded!!.username)
        assertEquals("ABCDEFGHIJ1234567890ABCDEFGHIJ12", loaded.token)
    }

    @Test
    fun `save overwrites previous credentials`() {
        val store = RaCredentialsStore(memoryPrefs())
        store.save(RaCredentials("first", "FIRSTTOKEN12345678901234"))
        store.save(RaCredentials("second", "SECONDTOKEN123456789012"))
        val loaded = store.load()
        assertEquals("second", loaded?.username)
        assertEquals("SECONDTOKEN123456789012", loaded?.token)
    }

    @Test
    fun `clear removes the saved credentials`() {
        val store = RaCredentialsStore(memoryPrefs())
        store.save(RaCredentials("alice", "ALICETOKEN1234567890AB"))
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun `clear is idempotent`() {
        val store = RaCredentialsStore(memoryPrefs())
        store.clear()
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun `corrupt preferences (token missing) returns null`() {
        val prefs = memoryPrefs()
        prefs.put("username", "Alice42")
        val store = RaCredentialsStore(prefs)
        assertNull(store.load())
    }

    @Test
    fun `password is never accepted by the data class`() {
        val store = RaCredentialsStore(memoryPrefs())
        val creds = RaCredentials(username = "alice", token = "longToken1234567890AB")
        store.save(creds)
        val keys = store.prefs.keys()
        assertEquals(2, keys.size)
        assertEquals(true, keys.contains("username"))
        assertEquals(true, keys.contains("token"))
    }

    @Test
    fun `RaCredentials rejects blank username and token`() {
        try {
            RaCredentials(username = "", token = "validToken1234567890123")
            error("should have thrown")
        } catch (e: IllegalArgumentException) {
        }
        try {
            RaCredentials(username = "validUser", token = "")
            error("should have thrown")
        } catch (e: IllegalArgumentException) {
        }
    }
}
