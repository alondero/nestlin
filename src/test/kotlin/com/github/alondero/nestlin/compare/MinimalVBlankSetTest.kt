package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.toUnsignedInt
import com.github.alondero.nestlin.ui.FrameListener
import com.github.alondero.nestlin.ppu.Frame
import org.junit.jupiter.api.Test
import java.nio.file.Paths
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo

@org.junit.jupiter.api.Tag("externalRom")
class MinimalVBlankSetTest {

    @Test
    fun verifyVBlankBit7AndNmiOccurredIsSet() {
        val romPath = Paths.get("testroms/kirby.nes")
        val nestlin = Nestlin().apply {
            config.speedThrottlingEnabled = false
            load(romPath)
        }

        nestlin.powerReset()

        val initialStatus = nestlin.memory.ppuAddressedMemory.status.register.toUnsignedInt()
        assertThat("VBlank bit 7 should initially be 0",
            (initialStatus shr 7) and 1, equalTo(0))
        assertThat("nmiOccurred should initially be false",
            nestlin.memory.ppuAddressedMemory.nmiOccurred, equalTo(false))

        nestlin.memory.ppuAddressedMemory.setVBlank()

        val statusAfter = nestlin.memory.ppuAddressedMemory.status.register.toUnsignedInt()
        System.err.println("After setVBlank(): status.register = ${String.format("%02X", statusAfter)}")
        System.err.println("  bit 7 = ${(statusAfter shr 7) and 1}")
        System.err.println("  nmiOccurred = ${nestlin.memory.ppuAddressedMemory.nmiOccurred}")

        assertThat("VBlank bit 7 should be set after setVBlank()",
            (statusAfter shr 7) and 1, equalTo(1))

        assertThat("nmiOccurred should be true after setVBlank()",
            nestlin.memory.ppuAddressedMemory.nmiOccurred, equalTo(true))

        nestlin.stop()
    }
}