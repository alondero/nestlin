package com.github.alondero.nestlin.rewind

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.testutil.TestRoms
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class RewindCaptureTest {

    private fun newNestlinAtReset(): Nestlin {
        val nes = Nestlin()
        nes.loadBytes(TestRoms.nestestBytes())
        nes.powerReset()
        return nes
    }

    private fun runFrames(nes: Nestlin, n: Int) {
        repeat(n) {
            while (true) {
                nes.stepCpuCycle()
                if (nes.ppu.frameJustCompleted()) break
            }
        }
    }

    private fun snapshot(nes: Nestlin): ByteArray =
        ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

    @Test
    fun `one snapshot is captured per frame`() {
        val nes = newNestlinAtReset()
        assertThat("buffer starts empty after reset", nes.rewindBufferSize(), equalTo(0))
        runFrames(nes, 25)
        assertThat("each completed frame captures exactly one snapshot",
            nes.rewindBufferSize(), equalTo(25))
    }

    @Test
    fun `disabling rewind suppresses capture entirely`() {
        val nes = newNestlinAtReset()
        nes.config.rewindEnabled = false
        runFrames(nes, 25)
        assertThat("no snapshots captured while rewind is disabled",
            nes.rewindBufferSize(), equalTo(0))
    }

    @Test
    fun `power reset clears the rewind buffer`() {
        val nes = newNestlinAtReset()
        runFrames(nes, 25)
        assertTrue(nes.rewindBufferSize() > 0)
        nes.powerReset()
        assertThat("a power-cycle drops the prior boot's history",
            nes.rewindBufferSize(), equalTo(0))
    }

    @Test
    fun `loading a ROM clears the rewind buffer`() {
        val nes = newNestlinAtReset()
        runFrames(nes, 25)
        assertTrue(nes.rewindBufferSize() > 0)
        nes.loadBytes(TestRoms.nestestBytes())
        assertThat("swapping ROMs drops the previous ROM's history",
            nes.rewindBufferSize(), equalTo(0))
    }

    @Test
    fun `a snapshot pulled from the buffer is a valid restartable state`() {
        val nes = newNestlinAtReset()
        runFrames(nes, 20)

        val rewound = nes.rewindBuffer.rewind(5)!!
        nes.loadState(ByteArrayInputStream(rewound))

        runFrames(nes, 7)
        val pathA = snapshot(nes)

        nes.loadState(ByteArrayInputStream(rewound))
        runFrames(nes, 7)
        val pathB = snapshot(nes)

        assertArrayEquals(pathA, pathB,
            "Running forward from a buffered rewind snapshot must be deterministic")
    }
    @Test
    fun `a snapshot captured into a reused full-ring slot is a valid restartable state`() {
        val nes = newNestlinAtReset()
        runFrames(nes, 605)

        val rewound = nes.rewindBuffer.rewind(0)!!
        nes.loadState(ByteArrayInputStream(rewound))
        runFrames(nes, 3)
        val pathA = snapshot(nes)

        nes.loadState(ByteArrayInputStream(rewound))
        runFrames(nes, 3)
        val pathB = snapshot(nes)

        assertArrayEquals(pathA, pathB,
            "A full-ring snapshot written into reused storage must remain restartable")
    }

}
