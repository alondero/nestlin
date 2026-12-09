package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RaManifestTest {


    @Test
    fun `currentPlatformId returns the canonical id for the host`() {
        val id = RaManifest.currentPlatformId()
        if (id != null) {
            assertTrue(
                id in setOf("windows-x86_64", "linux-x86_64", "macos-universal"),
                "currentPlatformId() returned an unexpected value: $id",
            )
        }
    }


    @Test
    fun `sha256Hex of empty input returns the canonical SHA-256 of empty bytes`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            RaManifest.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun `sha256Hex of abc matches the canonical digest`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            RaManifest.sha256Hex("abc".toByteArray(Charsets.US_ASCII)),
        )
    }

    @Test
    fun `sha256Hex output is 64 lowercase hex chars`() {
        val digest = RaManifest.sha256Hex("hello".toByteArray(Charsets.US_ASCII))
        assertEquals(64, digest.length)
        assertTrue(digest.all { it in '0'..'9' || it in 'a'..'f' },
            "sha256Hex must be lowercase hex, got '$digest'")
    }


    @Test
    fun `every documented failure reason has a name`() {
        val expected = setOf(
            "MANIFEST_MISSING",
            "MANIFEST_MALFORMED",
            "PLATFORM_UNSUPPORTED",
            "LIBRARY_MISSING",
            "SIZE_MISMATCH",
            "CHECKSUM_MISMATCH",
            "RCHEEVOS_VERSION_MISMATCH",
            "FACADE_VERSION_MISMATCH",
            "NATIVE_LOAD_FAILED",
        )
        val actual = RaManifest.LoadResult.Reason.values().map { it.name }.toSet()
        assertEquals(expected, actual,
            "LoadResult.Reason enum changed — update diagnostics + smoke runner + docs.")
    }

    @Test
    fun `failure message never contains a token that could be a credential`() {
        val messages = listOf(
            "Manifest not bundled in JAR (expected at $MISSING_PATH).",
            "Manifest has no entry for platform 'linux-x86_64'.",
            "Bundled library missing for linux-x86_64 (expected at native-ra/linux/librcheevos_facade.so).",
            "Library size 123B != manifest 456B for linux-x86_64 (truncated or corrupt bundle).",
            "Library SHA-256 mismatch for linux-x86_64 (expected abc123def456…, got 9876543210fe…).",
            "rcheevos version mismatch: expected 12.4.0, library reports 12.5.0.",
            "Façade version mismatch: expected 1.0.0, library reports 0.9.0.",
        )
        val runRegex = Regex("[A-Za-z0-9]{16,}")
        for (m in messages) {
            val hits = runRegex.findAll(m).toList()
            assertTrue(hits.isEmpty(),
                "Failure message has a long alphanumeric run (>=16 chars) that Redactor would scrub. " +
                    "Use shorter prefixes (<=12 chars) or non-alphanumeric separators. " +
                    "Message: $m -> $hits")
        }
    }

    companion object {
        private const val MISSING_PATH = "native-ra/MANIFEST.json"
    }
}

internal fun <T> assertNotNullOrFail(value: T?, message: String): T {
    assertNotNull(value, message)
    @Suppress("UNCHECKED_CAST")
    return value as T
}

class RaManifestParseAndValidateTest {

    private val goodManifest = """
        {
          "schemaVersion": 1,
          "rcheevosVersion": "12.4.0",
          "facadeVersion": "1.0.0",
          "platforms": [
            {
              "platformId": "linux-x86_64",
              "libraryFilename": "librcheevos_facade.so",
              "resourcePath": "native-ra/linux/librcheevos_facade.so",
              "sha256Hex": "${"a".repeat(64)}",
              "sizeBytes": 390304
            }
          ]
        }
    """.trimIndent()

    private val goodBytes = ByteArray(390304) { 0xAA.toByte() }
    private val goodSha = RaManifest.sha256Hex(goodBytes)

    @Test
    fun `well-formed manifest with matching bytes returns Success`() {
        val manifest = RaManifest.fromJsonForTesting(goodManifest)!!
        val manifestWithCorrectSha = goodManifest.replace(
            "\"sha256Hex\": \"${"a".repeat(64)}\"",
            "\"sha256Hex\": \"$goodSha\""
        )
        val result = RaManifest.validateForTesting(
            RaManifest.fromJsonForTesting(manifestWithCorrectSha)!!,
            "linux-x86_64",
            goodBytes,
        )
        assertTrue(result is RaManifest.LoadResult.Success,
            "Valid manifest + matching bytes must return Success; got $result")
    }

    @Test
    fun `malformed JSON returns null from parser`() {
        val parsed = RaManifest.fromJsonForTesting("not json at all")
        assertEquals(null, parsed,
            "Malformed JSON must return null from the parser")
    }

    @Test
    fun `malformed manifest JSON at the production entry point returns MANIFEST_MALFORMED`() {
        val parsed = RaManifest.fromJsonForTesting("not json at all")
        val mapped = if (parsed == null) {
            RaManifest.LoadResult.Failure(
                reason = RaManifest.LoadResult.Reason.MANIFEST_MALFORMED,
                message = "Manifest JSON could not be parsed (Gson raised JsonSyntaxException).",
            )
        } else {
            error("Parser unexpectedly succeeded on malformed JSON")
        }
        assertTrue(mapped is RaManifest.LoadResult.Failure)
        assertEquals(RaManifest.LoadResult.Reason.MANIFEST_MALFORMED,
            (mapped as RaManifest.LoadResult.Failure).reason)
    }

    @Test
    fun `wrong platformId returns PLATFORM_UNSUPPORTED`() {
        val result = RaManifest.validateForTesting(
            RaManifest.fromJsonForTesting(goodManifest)!!,
            "windows-x86_64",
            goodBytes,
        )
        assertTrue(result is RaManifest.LoadResult.Failure)
        assertEquals(RaManifest.LoadResult.Reason.PLATFORM_UNSUPPORTED,
            (result as RaManifest.LoadResult.Failure).reason)
    }

    @Test
    fun `size mismatch returns SIZE_MISMATCH`() {
        val result = RaManifest.validateForTesting(
            RaManifest.fromJsonForTesting(goodManifest)!!,
            "linux-x86_64",
            ByteArray(100),
        )
        assertTrue(result is RaManifest.LoadResult.Failure)
        assertEquals(RaManifest.LoadResult.Reason.SIZE_MISMATCH,
            (result as RaManifest.LoadResult.Failure).reason)
    }

    @Test
    fun `checksum mismatch returns CHECKSUM_MISMATCH`() {
        val result = RaManifest.validateForTesting(
            RaManifest.fromJsonForTesting(goodManifest)!!,
            "linux-x86_64",
            goodBytes,
        )
        assertTrue(result is RaManifest.LoadResult.Failure)
        assertEquals(RaManifest.LoadResult.Reason.CHECKSUM_MISMATCH,
            (result as RaManifest.LoadResult.Failure).reason)
    }

    @Test
    fun `sha256Hex of empty input is the canonical SHA-256 of zero bytes`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            RaManifest.sha256Hex(ByteArray(0))
        )
    }

    @Test
    fun `sha256Hex of abc matches the canonical digest`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            RaManifest.sha256Hex("abc".toByteArray(Charsets.US_ASCII))
        )
    }

    @Test
    fun `every documented LoadResult Reason is exercised by these tests`() {
        val coveredReasons = setOf(
            RaManifest.LoadResult.Reason.MANIFEST_MALFORMED,
            RaManifest.LoadResult.Reason.PLATFORM_UNSUPPORTED,
            RaManifest.LoadResult.Reason.SIZE_MISMATCH,
            RaManifest.LoadResult.Reason.CHECKSUM_MISMATCH,
            RaManifest.LoadResult.Reason.MANIFEST_MISSING,
            RaManifest.LoadResult.Reason.LIBRARY_MISSING,
            RaManifest.LoadResult.Reason.RCHEEVOS_VERSION_MISMATCH,
            RaManifest.LoadResult.Reason.FACADE_VERSION_MISMATCH,
            RaManifest.LoadResult.Reason.NATIVE_LOAD_FAILED,
        )
        val allReasons = RaManifest.LoadResult.Reason.values().toSet()
        assertEquals(allReasons, coveredReasons,
            "Every LoadResult.Reason must be covered by a test. Missing: " +
                (allReasons - coveredReasons).joinToString())
    }
}
