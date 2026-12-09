package com.github.alondero.nestlin.ui

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class ScreenshotManagerTest {
    @TempDir
    lateinit var tempFolder: Path

    @Test
    fun `should create screenshots directory if it does not exist`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        @Suppress("UNUSED_VARIABLE")
        val manager = ScreenshotManager(screenshotsDir)

        assertThat(Files.exists(screenshotsDir), equalTo(true))
    }

    @Test
    fun `should be idempotent when directory already exists`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        ScreenshotManager(screenshotsDir)

        @Suppress("UNUSED_VARIABLE")
        val manager = ScreenshotManager(screenshotsDir)

        assertThat(Files.exists(screenshotsDir), equalTo(true))
    }

    @Test
    fun `should generate screenshot filename with timestamp`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        val manager = ScreenshotManager(screenshotsDir)

        val filename = manager.generateScreenshotFilename()
        assert(filename.contains("screenshot-"))
        assert(filename.contains(".png"))
    }

    @Test
    fun `should save frame buffer as PNG file`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        val manager = ScreenshotManager(screenshotsDir)

        val testFrame = ByteArray(4 * 4 * 3) { i ->
            when (i % 3) {
                0 -> 255.toByte()
                else -> 0.toByte()
            }
        }

        val savedPath = manager.saveScreenshot(testFrame, width = 4, height = 4)

        assertThat(Files.exists(savedPath), equalTo(true))

        val readImage = ImageIO.read(savedPath.toFile())
        assertThat(readImage.width, equalTo(4))
        assertThat(readImage.height, equalTo(4))

        val pixelColor = readImage.getRGB(0, 0)
        assertThat(pixelColor, equalTo(0xFFFF0000.toInt()))
    }

    @Test
    fun `should throw exception for invalid dimensions`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        val manager = ScreenshotManager(screenshotsDir)

        val testFrame = ByteArray(12)

        val exception = try {
            manager.saveScreenshot(testFrame, width = 0, height = 2)
            null
        } catch (e: IllegalArgumentException) {
            e
        }

        assert(exception != null)
        assert(exception!!.message?.contains("positive") == true)
    }

    @Test
    fun `should throw exception for mismatched buffer size`() {
        val screenshotsDir = tempFolder.resolve("screenshots")
        val manager = ScreenshotManager(screenshotsDir)

        val testFrame = ByteArray(12)

        val exception = try {
            manager.saveScreenshot(testFrame, width = 4, height = 4)
            null
        } catch (e: IllegalArgumentException) {
            e
        }

        assert(exception != null)
        assert(exception!!.message?.contains("width × height × 3") == true)
    }
}
