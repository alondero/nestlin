package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaNetworkIsolationTest {

    @Test
    fun `JavaHttpClientTransport has no hardcoded RA host`() {
        val classBytes = JavaHttpClientTransport::class.java
            .getResourceAsStream("JavaHttpClientTransport.class")?.readAllBytes()
            ?: error("Could not read JavaHttpClientTransport.class")
        val hostInBytecode = classBytes.toString(Charsets.ISO_8859_1)
            .contains("retroachievements", ignoreCase = true)
        assertTrue(!hostInBytecode,
            "JavaHttpClientTransport bytecode must not contain 'retroachievements' — " +
                "the transport is host-agnostic by design (URLs come from rcheevos at runtime).")
    }

    @Test
    fun `FakeRaHttpTransport is the only test transport variant`() {
        val cwd = java.io.File(".").canonicalFile
        val testSourceDir = generateSequence(cwd) { it.parentFile }
            .map { java.io.File(it, "src/test/kotlin/com/github/alondero/nestlin/session") }
            .first { it.exists() && it.isDirectory }
        val fakeTransportFile = java.io.File(testSourceDir, "FakeRaHttpTransport.kt")
        assertTrue(fakeTransportFile.exists(),
            "FakeRaHttpTransport.kt must exist at ${fakeTransportFile.absolutePath}")
        val text = fakeTransportFile.readText()
        assertTrue(
            Regex("""(class|object)\s+FakeRaHttpTransport\s*:\s*RaHttpTransport""").containsMatchIn(text),
            "FakeRaHttpTransport.kt must declare FakeRaHttpTransport : RaHttpTransport"
        )
        val extraTransports = testSourceDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.name.endsWith("Transport.kt") && it.name != "FakeRaHttpTransport.kt" }
            .filter { file ->
                Regex("""^(class|object)\s+\w+\s*:\s*RaHttpTransport""", RegexOption.MULTILINE).containsMatchIn(file.readText())
            }
            .map { it.nameWithoutExtension }
            .toList()
        assertEquals(emptyList<String>(), extraTransports,
            "No new top-level RaHttpTransport implementations beyond FakeRaHttpTransport. " +
                "Found: $extraTransports. " +
                "Add an entry to this test's expected list if the new transport is intentional.")
    }

    @Test
    fun `NoOpRetroAchievementsService makes no network calls`() {
        val svc = NoOpRetroAchievementsService
        val methods = svc.javaClass.declaredMethods.map { it.name }
        assertTrue(methods.none { it.contains("Http", ignoreCase = true) },
            "NoOp must not expose HTTP methods: $methods")
    }

    @Test
    fun `RetroAchievementsServiceFactory's forceNoOp is the documented CI-safe path`() {
        // The factory's `create(forceNoOp=true)` always returns the
        val svc = RetroAchievementsServiceFactory.create(forceNoOp = true)
        assertEquals(NoOpRetroAchievementsService, svc,
            "forceNoOp=true must return the NoOp singleton, not a native service.")
    }
}
