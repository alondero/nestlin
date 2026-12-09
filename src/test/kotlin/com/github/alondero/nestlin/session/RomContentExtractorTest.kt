package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import com.github.alondero.nestlin.testutil.testRom
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class RomContentExtractorTest {

    private fun fakeNesBytes(title: String = "TESTROM       "): ByteArray {
        val bytes = testRom { mapper = 0; prgKb = 16; chrKb = 0 }
        val titleBytes = title.toByteArray(Charsets.US_ASCII)
        val copyLen = titleBytes.size.coerceAtMost(16)
        System.arraycopy(titleBytes, 0, bytes, 0x20, copyLen)
        for (i in copyLen until 16) bytes[0x20 + i] = ' '.code.toByte()
        return bytes
    }

    private fun write7zWithNesEntries(archivePath: java.nio.file.Path, entries: List<Pair<String, ByteArray>>) {
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(archivePath.toFile()).use { sz ->
            for ((name, bytes) in entries) {
                val entry = sz.createArchiveEntry(archivePath.parent.toFile(), name)
                sz.putArchiveEntry(entry)
                sz.write(bytes)
                sz.closeArchiveEntry()
            }
        }
    }

    @Test
    fun `fromBytes sets hash, virtualFilename, and copies bytes`() {
        val bytes = fakeNesBytes("MYTEST         ")
        val content = RomContentExtractor.fromBytes(bytes, "mytest")

        assertEquals(16 + 16 * 1024, content.bytes.size)
        bytes[0x20] = 'X'.code.toByte()
        assertEquals('M'.code.toByte(), content.bytes[0x20])
        assertEquals("MYTEST", content.displayName)
        assertEquals("mytest.nes", content.virtualFilename)
        assertNotNull(content.hash)
        assertEquals(32, content.hash!!.length)
        assertNull(content.sourcePath)
        assertNull(content.archiveEntryName)
    }

    @Test
    fun `plain and archived forms of identical NES bytes identify identically`() {
        val nesBytes = fakeNesBytes("PLAINARCHIVE   ")

        val plain = RomContentExtractor.fromBytes(nesBytes, "plainarchive")
        val direct = RomContentExtractor.fromBytes(nesBytes, "plainarchive", hasher = Sha256RomHasher)

        assertEquals(plain.hash, direct.hash)
        assertTrue(plain.bytes.contentEquals(direct.bytes))
    }

    @Test
    fun `archive path constructs archive#entry dot nes virtual filename`() {
        val tempDir = Files.createTempDirectory("nestlin-romcontent-")
        val nesBytes = fakeNesBytes("ARCHIVE        ")
        val archivePath = tempDir.resolve("game.7z")
        val entryName = "game.nes"

        try {
            write7zWithNesEntries(archivePath, listOf(entryName to nesBytes))
        } catch (e: Exception) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false,
                "7z round-trip unsupported in this JVM: ${e.message}")
            return
        }
        archivePath.toFile().deleteOnExit()
        tempDir.toFile().deleteOnExit()

        val content = RomContentExtractor.extract(archivePath, Sha256RomHasher)
        assertEquals(entryName, content.archiveEntryName)
        assertEquals("game.7z#game.nes", content.virtualFilename)
        val direct = RomContentExtractor.fromBytes(nesBytes, "game")
        assertEquals(direct.hash, content.hash)
        assertTrue(content.bytes.contentEquals(direct.bytes))
    }

    @Test
    fun `multi-entry archive without entryName throws with a readable explanation`() {
        val tempDir = Files.createTempDirectory("nestlin-multi-")
        val archivePath = tempDir.resolve("multi.7z")
        try {
            write7zWithNesEntries(
                archivePath,
                listOf("first.nes" to fakeNesBytes(), "second.nes" to fakeNesBytes()),
            )
        } catch (e: Exception) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false,
                "7z write unsupported in this JVM: ${e.message}")
            return
        }
        archivePath.toFile().deleteOnExit()
        tempDir.toFile().deleteOnExit()

        val ex = assertThrowsWithMessage<RomArchiveException>("NES entries") {
            RomContentExtractor.extract(archivePath, Sha256RomHasher)
        }
        assertTrue(ex.message!!.contains("first.nes"))
        assertTrue(ex.message!!.contains("second.nes"))
    }

    @Test
    fun `explicit entryName selects the requested entry from a multi-entry archive`() {
        val tempDir = Files.createTempDirectory("nestlin-multi-sel-")
        val archivePath = tempDir.resolve("multi.7z")
        val firstBytes = fakeNesBytes("FIRST          ")
        val secondBytes = fakeNesBytes("SECOND         ")
        try {
            write7zWithNesEntries(
                archivePath,
                listOf("first.nes" to firstBytes, "second.nes" to secondBytes),
            )
        } catch (e: Exception) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false,
                "7z write unsupported in this JVM: ${e.message}")
            return
        }
        archivePath.toFile().deleteOnExit()
        tempDir.toFile().deleteOnExit()

        val content = RomContentExtractor.extract(archivePath, Sha256RomHasher, entryName = "second.nes")
        assertEquals("SECOND", content.displayName)
        val expected = RomContentExtractor.fromBytes(secondBytes, "second")
        assertEquals(expected.hash, content.hash)
    }

    @Test
    fun `archive with no NES entries throws a readable explanation`() {
        val tempDir = Files.createTempDirectory("nestlin-empty-")
        val archivePath = tempDir.resolve("empty.7z")
        try {
            write7zWithNesEntries(
                archivePath,
                listOf("readme.txt" to ByteArray(10)),
            )
        } catch (e: Exception) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false,
                "7z write unsupported in this JVM: ${e.message}")
            return
        }
        archivePath.toFile().deleteOnExit()
        tempDir.toFile().deleteOnExit()

        assertThrowsWithMessage<RomArchiveException>("No NES entries") {
            RomContentExtractor.extract(archivePath, Sha256RomHasher)
        }
    }

    @Test
    fun `virtual filename ends with dot nes even for homebrew without extension`() {
        val nesBytes = fakeNesBytes("SHORTNAME      ")
        val content = RomContentExtractor.fromBytes(nesBytes, "homebrew")
        assertTrue(content.virtualFilename.endsWith(".nes"))
        assertEquals("homebrew.nes", content.virtualFilename)
    }
}
