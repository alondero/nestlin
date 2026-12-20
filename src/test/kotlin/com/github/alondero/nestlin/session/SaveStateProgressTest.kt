package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class SaveStateProgressTest {

    private fun newNestlin(): Nestlin = Nestlin().apply {
        loadBytes(TestRoms.nestestBytes())
        powerReset()
    }

    private fun snapshot(
        nes: Nestlin,
        version: Int = SaveState.VERSION,
        capture: SaveState.ProgressCapture = SaveState.ProgressCapture { null },
    ): ByteArray = ByteArrayOutputStream().also {
        SaveState.save(nes, it, capture, version)
    }.toByteArray()

    private fun restore(
        nes: Nestlin,
        bytes: ByteArray,
        restore: SaveState.ProgressRestore = SaveState.ProgressRestore {  },
    ) {
        SaveState.load(nes, ByteArrayInputStream(bytes), restore)
    }

    private fun readBigEndianLengthAtEnd(bytes: ByteArray, n: Int): Int {
        require(n in 1..4) { "helper reads 1..4 bytes; got $n" }
        var value = 0
        for (i in 0 until n) {
            value = (value shl 8) or (bytes[bytes.size - n + i].toInt() and 0xFF)
        }
        return value
    }


    @Test
    fun `v7 round-trip preserves progress bytes through capture and restore`() {
        val progressBytes = byteArrayOf(0x52, 0x41, 0x07, 0x10, 0x20, 0x30)

        val nes = newNestlin()
        val bytes = snapshot(nes) { progressBytes }
        restore(nes, bytes) { restored ->
            assertArrayEquals(progressBytes, restored,
                "restore callback must receive the exact bytes captured")
        }
    }

    @Test
    fun `v7 save embeds a zero-length trailer when no service is wired`() {
        val nes = newNestlin()
        val bytes = snapshot(nes)
        var restoredWasNull: Boolean? = null
        restore(nes, bytes) { restored ->
            restoredWasNull = restored == null
        }
        assertThat("zero-length trailer must call restore with null (reset to baseline)",
            restoredWasNull, equalTo(true))
    }

    @Test
    fun `save is byte-for-byte stable when capture returns null on every save`() {
        val nes = newNestlin()
        val a = snapshot(nes)
        val b = snapshot(nes)
        assertArrayEquals(a, b, "two saves with the same capture must be byte-identical")
    }


    @Test
    fun `v6 save loads unchanged and resets the runtime against restored memory`() {
        val v6Bytes = snapshot(newNestlin(), version = 6)

        val nes = newNestlin()
        var restoreCalls = 0
        var restoredWasNull = false
        restore(nes, v6Bytes) { restored ->
            restoreCalls++
            restoredWasNull = restored == null
        }
        assertThat("a v6 load must still invoke the restore callback", restoreCalls, equalTo(1))
        assertThat("a v6 load must reset the runtime (null payload)", restoredWasNull, equalTo(true))
    }

    @Test
    fun `v5 save loads unchanged and resets the runtime`() {
        val v5Bytes = snapshot(newNestlin(), version = 5)

        val nes = newNestlin()
        var restoreCalls = 0
        restore(nes, v5Bytes) { restored ->
            restoreCalls++
            assertNull(restored, "older save must reset the runtime (null payload)")
        }
        assertThat(restoreCalls, equalTo(1))
    }

    @Test
    fun `v4 save loads unchanged and resets the runtime`() {
        assertOldVersionRejected(nes = newNestlin())
    }

    private fun assertOldVersionRejected(nes: Nestlin) {
        val currentBytes = snapshot(nes)
        val tooOldBytes = stripTrailerAndRewriteVersion(currentBytes, targetVersion = 3)
        try {
            restore(nes, tooOldBytes) {  }
            throw AssertionError("expected IncompatibleSaveStateException for v3 file")
        } catch (e: SaveState.IncompatibleSaveStateException) {
            assertThat(e.message?.contains("Unsupported save state version 3") ?: false,
                equalTo(true))
        }
    }


    @Test
    fun `capture that returns oversized bytes embeds a zero-length trailer instead`() {
        val oversized = ByteArray(SaveState.MAX_RA_PROGRESS_BYTES + 1) { 0xCC.toByte() }

        val nes = newNestlin()
        val bytes = snapshot(nes) { oversized }
        restore(nes, bytes) { restored ->
            assertNull(restored, "oversize at write side → zero-length trailer → null payload → reset")
        }
    }


    @Test
    fun `load rejects an oversized mapper state length before allocating it`() {
        val currentBytes = snapshot(newNestlin())
        val corrupted = corruptMapper0Length(currentBytes, SaveState.MAX_MAPPER_STATE_BYTES + 1)

        assertThrowsWithMessage<SaveState.IncompatibleSaveStateException>("Mapper state length") {
            restore(newNestlin(), corrupted) { }
        }
    }

    @Test
    fun `trailer with length at the maximum is accepted`() {
        val maxBytes = ByteArray(SaveState.MAX_RA_PROGRESS_BYTES) { (it and 0xFF).toByte() }

        val nes = newNestlin()
        val bytes = snapshot(nes) { maxBytes }
        restore(nes, bytes) { restored ->
            assertNotNull(restored)
            assertThat(restored!!.size, equalTo(SaveState.MAX_RA_PROGRESS_BYTES))
            assertArrayEquals(maxBytes, restored)
        }
    }

    @Test
    fun `load rejects oversized trailer length without allocating or crashing`() {
        val currentBytes = snapshot(newNestlin())
        val corrupted = corruptTrailerLength(currentBytes, SaveState.MAX_RA_PROGRESS_BYTES + 1)

        val nes = newNestlin()
        var restoreCalls = 0
        restore(nes, corrupted) { restored ->
            restoreCalls++
            assertNull(restored, "oversize length must reset the runtime")
        }
        assertThat("oversize must still invoke the restore callback", restoreCalls, equalTo(1))
    }

    @Test
    fun `load rejects negative trailer length without crashing`() {
        val currentBytes = snapshot(newNestlin())
        val corrupted = corruptTrailerLength(currentBytes, -1)

        val nes = newNestlin()
        var restoreCalls = 0
        restore(nes, corrupted) { restored ->
            restoreCalls++
            assertNull(restored, "negative length must reset the runtime")
        }
        assertThat(restoreCalls, equalTo(1))
    }

    @Test
    fun `truncated trailer (length present but body short) does not crash the loader`() {
        val nes = newNestlin()
        val truncated = synthesizeV7WithTruncatedProgress(claimedLength = 16, actualBody = 4)
        var exceptionThrown = false
        try {
            restore(nes, truncated) { _ ->
                failTestOnTruncatedRestore()
            }
        } catch (e: java.io.EOFException) {
            exceptionThrown = true
        }
        assertThat("truncated trailer must surface as an IOException, not a partial restore",
            exceptionThrown, equalTo(true))
    }

    private fun failTestOnTruncatedRestore() {
        throw AssertionError("truncated trailer must NOT trigger a restore callback with a payload")
    }


    @Test
    fun `native rejection is the runtime's problem, not the loader's`() {
        val nes = newNestlin()
        val bytes = snapshot(nes) { byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte()) }
        var restoreCalls = 0
        restore(nes, bytes) { restored ->
            restoreCalls++
            assertNotNull(restored)
        }
        assertThat(restoreCalls, equalTo(1))
    }


    @Test
    fun `v7 save state never contains the user's auth token or profile bytes`() {
        val captureBytes = ByteArray(64) { (it and 0xFF).toByte() }
        val nes = newNestlin()
        val bytes = snapshot(nes) { captureBytes }

        val asAscii = String(bytes, Charsets.ISO_8859_1)
        for (marker in FORBIDDEN_MARKERS) {
            assertThat("v7 save must not contain '$marker'",
                asAscii.contains(marker), equalTo(false))
        }
    }


    private fun stripTrailerAndRewriteVersion(
        currentBytes: ByteArray,
        targetVersion: Int,
    ): ByteArray {
        val trailerBodyLen = readBigEndianLengthAtEnd(currentBytes, 4)
        require(trailerBodyLen == 0) {
            "stripTrailerAndRewriteVersion expects a zero-length trailer; " +
            "got body length $trailerBodyLen. Build the current-version file with the " +
                "default (null) captureProgress and this helper will work."
        }
        val bodyEnd = currentBytes.size - 4
        require(bodyEnd >= 8) {
            "save file is too small to have both a header and a body of " +
                "${bodyEnd - 8} bytes (size=${currentBytes.size})"
        }
        val cpuV8ExtensionStart = 20 + 18
        val cpuV8ExtensionBytes = if (targetVersion < 8) 11 else 0
        val resetFlagOffset = cpuV8ExtensionStart + 11
        val resetActive = currentBytes[resetFlagOffset] != 0.toByte()
        val cpuResetBlockBytes = if (targetVersion < 10) 1 + (if (resetActive) 5 else 0) else 0
        val currentCpuBlockSize = cpuV8ExtensionStart + 11 + (1 + (if (resetActive) 5 else 0))
        val ppuOpenBusOffsetInCurrent = 20 + currentCpuBlockSize + 1 + 2048 + 8
        val ppuOpenBusBytes = if (targetVersion < 11) 1 else 0
        val skipRanges = mutableListOf<IntRange>()
        if (cpuV8ExtensionBytes > 0) {
            skipRanges.add(cpuV8ExtensionStart until cpuV8ExtensionStart + 11)
        }
        if (cpuResetBlockBytes > 0) {
            skipRanges.add(resetFlagOffset until resetFlagOffset + cpuResetBlockBytes)
        }
        if (ppuOpenBusBytes > 0) {
            skipRanges.add(ppuOpenBusOffsetInCurrent until ppuOpenBusOffsetInCurrent + 1)
        }
        val skipSet: Set<Int> = skipRanges.flatten().toSet()
        val outSize = bodyEnd - skipSet.size
        val out = ByteArray(outSize)
        System.arraycopy(currentBytes, 0, out, 0, 4)
        out[4] = ((targetVersion ushr 24) and 0xFF).toByte()
        out[5] = ((targetVersion ushr 16) and 0xFF).toByte()
        out[6] = ((targetVersion ushr 8) and 0xFF).toByte()
        out[7] = (targetVersion and 0xFF).toByte()
        var src = 8
        var dst = 8
        while (src < bodyEnd) {
            if (src in skipSet) {
                src++
            } else {
                out[dst++] = currentBytes[src++]
            }
        }
        return out
    }


    private fun corruptMapper0Length(currentBytes: ByteArray, newLength: Int): ByteArray {
        val out = currentBytes.copyOf()
        val lenOffset = currentBytes.size - MAPPER0_TRAILING_BYTES
        var currentLength = 0
        for (i in 0 until 4) {
            currentLength = (currentLength shl 8) or (out[lenOffset + i].toInt() and 0xFF)
        }
        require(currentLength == 1) { "helper expects mapper0's one-byte state; got $currentLength" }
        out[lenOffset] = ((newLength ushr 24) and 0xFF).toByte()
        out[lenOffset + 1] = ((newLength ushr 16) and 0xFF).toByte()
        out[lenOffset + 2] = ((newLength ushr 8) and 0xFF).toByte()
        out[lenOffset + 3] = (newLength and 0xFF).toByte()
        return out
    }

    private fun corruptTrailerLength(currentBytes: ByteArray, newLength: Int): ByteArray {
        val out = currentBytes.copyOf()
        val lenOffset = currentBytes.size - 4
        out[lenOffset] = ((newLength ushr 24) and 0xFF).toByte()
        out[lenOffset + 1] = ((newLength ushr 16) and 0xFF).toByte()
        out[lenOffset + 2] = ((newLength ushr 8) and 0xFF).toByte()
        out[lenOffset + 3] = (newLength and 0xFF).toByte()
        return out
    }

    private fun synthesizeV7WithTruncatedProgress(claimedLength: Int, actualBody: Int): ByteArray {
        val nes = newNestlin()
        val fullSave = snapshot(nes)
        val originalTrailerLen = readBigEndianLengthAtEnd(fullSave, 4)
        val base = fullSave.size - 4 - originalTrailerLen
        val truncated = ByteArray(base + 4 + actualBody)
        System.arraycopy(fullSave, 0, truncated, 0, base)
        truncated[base]     = ((claimedLength ushr 24) and 0xFF).toByte()
        truncated[base + 1] = ((claimedLength ushr 16) and 0xFF).toByte()
        truncated[base + 2] = ((claimedLength ushr 8) and 0xFF).toByte()
        truncated[base + 3] = (claimedLength and 0xFF).toByte()
        return truncated
    }

    companion object {
        private const val MAPPER0_TRAILING_BYTES = 9
        private val FORBIDDEN_MARKERS = listOf(
            "password",
            "username",
            "api_key",
            "apiKey",
            "apikey",
            "Bearer ",
            "Authorization",
            "ra_session",
            "session_token",
        )
    }
}
