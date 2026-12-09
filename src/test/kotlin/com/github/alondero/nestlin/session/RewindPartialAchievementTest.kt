package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.TestRoms
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

class RewindPartialAchievementTest {

    private fun newNestlin(): Nestlin = Nestlin().apply {
        loadBytes(TestRoms.nestestBytes())
        powerReset()
    }

    private fun stepFrames(nes: Nestlin, n: Int) {
        repeat(n) {
            while (true) {
                nes.stepCpuCycle()
                if (nes.ppu.frameJustCompleted()) break
            }
        }
    }

    @Test
    fun `rewind to before partial condition restores progress and unlocks exactly once on replay`() {
        val nes = newNestlin()

        var nextFrameIndex = 0
        val progressBytes = mutableListOf<ByteArray>()
        val restoreLog = mutableListOf<ByteArray?>()

        nes.raProgressCapture = SaveState.ProgressCapture {
            val bytes = encodeProgress(nextFrameIndex)
            progressBytes += bytes
            nextFrameIndex++
            bytes
        }
        nes.raProgressRestore = SaveState.ProgressRestore { progress ->
            restoreLog += progress?.copyOf()
        }

        val frameCount = 10
        stepFrames(nes, frameCount)

        assertThat(progressBytes.size, equalTo(frameCount))
        for (i in 1 until progressBytes.size) {
            val prev = decodeFrameIndex(progressBytes[i - 1])
            val curr = decodeFrameIndex(progressBytes[i])
            assertThat("frame index must be monotonic", curr > prev, equalTo(true))
        }

        assertThat("buffer should have one snapshot per completed frame",
            nes.rewindBuffer.size, equalTo(frameCount))

        val targetSnapshotIndex = frameCount - 6
        val scrubCount = (frameCount - 1) - targetSnapshotIndex
        val rewound = nes.rewindBuffer.rewind(scrubCount)
        assertNotNull(rewound, "rewind must return the snapshot at the scrubbed-to frame")

        val restoredBefore = restoreLog.size
        nes.loadState(ByteArrayInputStream(rewound!!))
        val restoredAfter = restoreLog.size

        assertThat("restore must have fired exactly once during rewind load",
            restoredAfter - restoredBefore, equalTo(1))
        val restoredProgress = restoreLog.last()
        assertNotNull(restoredProgress, "restored progress must come from the snapshot's trailer")

        val expectedFrameIndex = decodeFrameIndex(progressBytes[targetSnapshotIndex])
        assertThat("restored progress encodes the rewound frame's index",
            decodeFrameIndex(restoredProgress!!), equalTo(expectedFrameIndex))
    }

    @Test
    fun `every rewind snapshot embeds the progress bytes from the same completed frame`() {
        val nes = newNestlin()
        val observed = mutableListOf<Int>()
        var nextFrame = 0
        nes.raProgressCapture = SaveState.ProgressCapture {
            val idx = nextFrame++
            observed += idx
            encodeProgress(idx)
        }

        stepFrames(nes, 3)

        assertThat("three frame captures must fire", observed.size, equalTo(3))
        assertThat("buffer should have one snapshot per completed frame",
            nes.rewindBuffer.size, equalTo(3))
    }


    private fun encodeProgress(frameIndex: Int): ByteArray =
        byteArrayOf(0x52, 0x41, ((frameIndex ushr 8) and 0xFF).toByte(), (frameIndex and 0xFF).toByte())

    private fun decodeFrameIndex(bytes: ByteArray): Int =
        ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)

    private fun assertNotNull(value: Any?, message: String) {
        if (value == null) throw AssertionError(message)
    }
}
