package com.github.alondero.nestlin.testutil

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.file.load
import com.github.alondero.nestlin.gamepak.GamePak
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files

class TestRomsTest {

    private lateinit var originalUserDir: String

    @BeforeEach
    fun snapshotUserDir() {
        originalUserDir = System.getProperty("user.dir")
    }

    @AfterEach
    fun restoreUserDir() {
        System.setProperty("user.dir", originalUserDir)
    }

    @Test
    fun `nestestResource is on the classpath and points to a real entry`() {
        val url = TestRoms.nestestResource()
        assertNotNull(url, "nestest.nes must be on the test classpath")
        url.openStream().use {
            assertTrue(it.readAllBytes().isNotEmpty(), "nestest.nes resource should be non-empty")
        }
    }

    @Test
    fun `nestestBytes returns the full 24592-byte iNES image`() {
        val bytes = TestRoms.nestestBytes()
        assertEquals(24_592, bytes.size, "nestest.nes byte count drift — was the resource replaced?")
        val magic = String(bytes.copyOfRange(0, 3))
        assertEquals("NES", magic, "nestest.nes must start with the iNES magic header")
        assertEquals(0x1A.toByte(), bytes[3], "iNES byte 4 must be 0x1A (Format byte)")
    }

    @Test
    fun `nestestBytes and nestestPath agree byte-for-byte`() {
        val fromBytes = TestRoms.nestestBytes()
        val fromPath = Files.readAllBytes(TestRoms.nestestPath())
        assertArrayEquals(fromBytes, fromPath, "TestRoms.nestestBytes() and nestestPath() must read the same ROM")
    }

    @Test
    fun `nestestPath returns a real file that Nestlin_loadBytes can consume`() {
        val path = TestRoms.nestestPath()
        assertTrue(Files.exists(path), "nestestPath() must return an existing file")
        assertTrue(path.isAbsolute, "nestestPath() must return an absolute path so external processes can open it")

        val bytesFromPath = path.load()!!
        val pak = GamePak(bytesFromPath, "nestest")
        assertEquals("nestest", pak.name)
        assertEquals(0, pak.header.mapper)
    }

    @Test
    fun `lookup is independent of user_dir point to the filesystem root`() {
        val unreachableCwd = if (System.getProperty("os.name").lowercase().contains("windows"))
            "C:\\Windows"
        else
            "/"
        System.setProperty("user.dir", unreachableCwd)

        val bytes = TestRoms.nestestBytes()
        assertEquals(24_592, bytes.size, "nestestBytes() must not depend on user.dir")

        val path = TestRoms.nestestPath()
        assertTrue(Files.exists(path), "nestestPath() must not depend on user.dir — got $path")
    }

    @Test
    fun `Nestlin_loadBytes can boot the ROM end-to-end`() {
        val nes = Nestlin().apply {
            loadBytes(TestRoms.nestestBytes())
            powerReset()
        }
        assertEquals(0, nes.cpu.currentGame?.header?.mapper,
            "nestest is mapper 0 (NROM); loader must have wired it into cpu.currentGame")
    }
}
