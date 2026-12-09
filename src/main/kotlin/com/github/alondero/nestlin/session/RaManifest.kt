package com.github.alondero.nestlin.session

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.sun.jna.Platform
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class RaManifest(
    val schemaVersion: Int,
    val rcheevosVersion: String,
    val facadeVersion: String,
    val platforms: List<Entry>,
) {
    data class Entry(
        val platformId: String,
        val libraryFilename: String,
        val resourcePath: String,
        val sha256Hex: String,
        val sizeBytes: Long,
    )

    sealed interface LoadResult {
        data class Success(
            val entry: Entry,
            val actualSha256Hex: String,
            val libraryBytes: ByteArray,
            val actualRcheevosVersion: String?,
            val actualFacadeVersion: String?,
        ) : LoadResult

        data class Failure(
            val reason: Reason,
            val message: String,
        ) : LoadResult

        enum class Reason {
            MANIFEST_MISSING,
            MANIFEST_MALFORMED,
            PLATFORM_UNSUPPORTED,
            LIBRARY_MISSING,
            SIZE_MISMATCH,
            CHECKSUM_MISMATCH,
            RCHEEVOS_VERSION_MISMATCH,
            FACADE_VERSION_MISMATCH,
            NATIVE_LOAD_FAILED,
        }
    }

    companion object {
        const val RESOURCE_PATH: String = "native-ra/MANIFEST.json"

        fun currentPlatformId(): String? = when {
            Platform.isWindows() && Platform.is64Bit() -> "windows-x86_64"
            Platform.isLinux() && Platform.is64Bit() -> "linux-x86_64"
            Platform.isMac() && Platform.is64Bit() -> "macos-universal"
            else -> null
        }

        fun loadManifest(): RaManifest? {
            val stream = RaManifest::class.java.classLoader
                .getResourceAsStream(RESOURCE_PATH) ?: return null
            return try {
                stream.use { s ->
                    Gson().fromJson(InputStreamReader(s, StandardCharsets.UTF_8), RaManifest::class.java)
                }
            } catch (e: JsonSyntaxException) {
                null
            }
        }

        fun loadForCurrentPlatform(): LoadResult {
            val manifest = loadManifest() ?: return LoadResult.Failure(
                reason = LoadResult.Reason.MANIFEST_MISSING,
                message = "Manifest not bundled in JAR (expected at $RESOURCE_PATH).",
            )

            val platformId = currentPlatformId() ?: return LoadResult.Failure(
                reason = LoadResult.Reason.PLATFORM_UNSUPPORTED,
                message = "Unsupported OS/architecture: ${System.getProperty("os.name")} ${System.getProperty("os.arch")}.",
            )

            val entry = manifest.platforms.firstOrNull { it.platformId == platformId }
                ?: return LoadResult.Failure(
                    reason = LoadResult.Reason.PLATFORM_UNSUPPORTED,
                    message = "Manifest has no entry for platform '$platformId'.",
                )

            val resourceStream = RaManifest::class.java.classLoader
                .getResourceAsStream(entry.resourcePath) ?: return LoadResult.Failure(
                reason = LoadResult.Reason.LIBRARY_MISSING,
                message = "Bundled library missing for $platformId (expected at ${entry.resourcePath}).",
            )

            val bytes = resourceStream.use { it.readAllBytes() }
            if (bytes.size.toLong() != entry.sizeBytes) {
                return LoadResult.Failure(
                    reason = LoadResult.Reason.SIZE_MISMATCH,
                    message = "Library size ${bytes.size}B != manifest ${entry.sizeBytes}B for $platformId " +
                        "(truncated or corrupt bundle).",
                )
            }

            val actualSha = sha256Hex(bytes)
            if (!actualSha.equals(entry.sha256Hex, ignoreCase = true)) {
                return LoadResult.Failure(
                    reason = LoadResult.Reason.CHECKSUM_MISMATCH,
                    message = "Library SHA-256 mismatch for $platformId " +
                        "(expected ${entry.sha256Hex.take(12)}…, got ${actualSha.take(12)}…).",
                )
            }

            return LoadResult.Success(
                entry = entry,
                actualSha256Hex = actualSha,
                libraryBytes = bytes,
                actualRcheevosVersion = null,
                actualFacadeVersion = null,
            )
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(bytes)
            val sb = StringBuilder(64)
            for (b in hash) {
                sb.append(((b.toInt() ushr 4) and 0xF).toString(16))
                sb.append((b.toInt() and 0xF).toString(16))
            }
            return sb.toString()
        }

        @JvmStatic
        fun fromJsonForTesting(json: String): RaManifest? {
            return try {
                Gson().fromJson(json, RaManifest::class.java)
            } catch (e: JsonSyntaxException) {
                null
            }
        }

        @JvmStatic
        fun validateForTesting(
            manifest: RaManifest,
            platformId: String,
            libraryBytes: ByteArray,
        ): LoadResult {
            val entry = manifest.platforms.firstOrNull { it.platformId == platformId }
                ?: return LoadResult.Failure(
                    reason = LoadResult.Reason.PLATFORM_UNSUPPORTED,
                    message = "Manifest has no entry for platform '$platformId'.",
                )
            if (libraryBytes.size.toLong() != entry.sizeBytes) {
                return LoadResult.Failure(
                    reason = LoadResult.Reason.SIZE_MISMATCH,
                    message = "Library size ${libraryBytes.size}B != manifest ${entry.sizeBytes}B for $platformId " +
                        "(truncated or corrupt bundle).",
                )
            }
            val actualSha = sha256Hex(libraryBytes)
            if (!actualSha.equals(entry.sha256Hex, ignoreCase = true)) {
                return LoadResult.Failure(
                    reason = LoadResult.Reason.CHECKSUM_MISMATCH,
                    message = "Library SHA-256 mismatch for $platformId " +
                        "(expected ${entry.sha256Hex.take(12)}…, got ${actualSha.take(12)}…).",
                )
            }
            return LoadResult.Success(
                entry = entry,
                actualSha256Hex = actualSha,
                libraryBytes = libraryBytes,
                actualRcheevosVersion = null,
                actualFacadeVersion = null,
            )
        }
    }
}
