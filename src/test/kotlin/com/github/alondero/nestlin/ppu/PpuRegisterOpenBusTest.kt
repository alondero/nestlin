package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.SaveState
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.toSignedByte
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class PpuRegisterOpenBusTest {


    @ParameterizedTest(name = "write-only register {0} returns openBus, not its backing field")
    @CsvSource(
        "0, 0xA5, 0x3F",
        "1, 0xA5, 0x1E",
        "3, 0xA5, 0x12",
        "5, 0xA5, 0x77",
        "6, 0xA5, 0x42",
    )
    fun `write-only register read returns openBus not stored value`(
        register: Int,
        busSeed: Int,
        backingFieldValue: Int,
    ) {
        val ppu = PpuAddressedMemory()
        when (register) {
            0 -> ppu.controller.register = backingFieldValue.toSignedByte()
            1 -> ppu.mask.register = backingFieldValue.toSignedByte()
            3 -> ppu.oamAddress = backingFieldValue.toSignedByte()
            5 -> ppu.scroll = backingFieldValue.toSignedByte()
            6 -> ppu.address = backingFieldValue.toSignedByte()
        }
        ppu[7] = busSeed.toSignedByte()

        val result = ppu[register]
        assertThat(
            "register $register read returned the bus (0x${"%02X".format(busSeed)}), " +
                "not its backing field (0x${"%02X".format(backingFieldValue)})",
            result.toInt() and 0xFF,
            equalTo(busSeed),
        )
    }

    @Test
    fun `writing distinct values to PPUCTRL and PPUMASK does not leak them on subsequent reads`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0x80.toSignedByte()
        ppu[1] = 0x1E.toSignedByte()

        assertThat("$2000 read", ppu[0].toInt() and 0xFF, equalTo(0x1E))
        assertThat("$2001 read", ppu[1].toInt() and 0xFF, equalTo(0x1E))
    }

    @Test
    fun `read of write-only register does not change openBus`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0xA5.toSignedByte()
        val first = ppu[0].toInt() and 0xFF
        val second = ppu[0].toInt() and 0xFF
        val third = ppu[0].toInt() and 0xFF
        assertThat(first, equalTo(0xA5))
        assertThat(second, equalTo(0xA5))
        assertThat(third, equalTo(0xA5))
    }


    @Test
    fun `$2002 read returns status high bits with prior open-bus low bits`() {
        val ppu = PpuAddressedMemory()
        ppu[1] = 0xAB.toSignedByte()
        ppu.status.register = 0b1110_0000.toSignedByte()

        val result = ppu[2]
        assertThat("bit 7 = vblank", (result.toInt() shr 7) and 1, equalTo(1))
        assertThat("bit 6 = sprite 0 hit", (result.toInt() shr 6) and 1, equalTo(1))
        assertThat("bit 5 = sprite overflow", (result.toInt() shr 5) and 1, equalTo(1))
        assertThat("low 5 bits = prior bus (0xAB & 0x1F = 0x0B)",
            result.toInt() and 0x1F, equalTo(0x0B))
    }

    @Test
    fun `chained read - $2002 then $2000 sees the combined $2002 return value`() {
        val ppu = PpuAddressedMemory()
        ppu[1] = 0x25.toSignedByte()
        ppu.status.register = 0b1110_0000.toSignedByte()

        val statusRead = ppu[2]
        assertThat("status read combined = 0xE5",
            statusRead.toInt() and 0xFF, equalTo(0xE5))

        assertThat("$2000 sees the combined $2002 return value",
            ppu[0].toInt() and 0xFF, equalTo(0xE5))
    }

    @Test
    fun `$2004 read latches OAM byte onto openBus`() {
        val ppu = PpuAddressedMemory()
        ppu.objectAttributeMemory[0] = 0x42.toSignedByte()
        ppu[0] = 0x11.toSignedByte()

        val result = ppu[4]
        assertThat("OAM byte returned", result.toInt() and 0xFF, equalTo(0x42))

        assertThat("$2000 sees the OAM-driven bus",
            ppu[0].toInt() and 0xFF, equalTo(0x42))
    }

    @Test
    fun `$2007 read latches the returned byte onto openBus`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0x11.toSignedByte()
        ppu.ppuInternalMemory[0x2000] = 0x77.toSignedByte()
        ppu[6] = 0x20.toSignedByte()
        ppu[6] = 0x00.toSignedByte()

        val firstRead = ppu[7]
        ppu[0]
        assertThat("$2000 sees the $2007-driven bus",
            ppu[0].toInt() and 0xFF, equalTo(firstRead.toInt() and 0xFF))
    }


    @Test
    fun `peek of write-only registers returns openBus without mutating it`() {
        val ppu = PpuAddressedMemory()
        ppu.controller.register = 0x3F.toSignedByte()
        ppu.mask.register = 0x1E.toSignedByte()
        ppu.oamAddress = 0x12.toSignedByte()
        ppu.scroll = 0x77.toSignedByte()
        ppu.address = 0x42.toSignedByte()
        ppu[7] = 0xA5.toSignedByte()

        assertThat("peek(0)", ppu.peek(0).toInt() and 0xFF, equalTo(0xA5))
        assertThat("peek(1)", ppu.peek(1).toInt() and 0xFF, equalTo(0xA5))
        assertThat("peek(3)", ppu.peek(3).toInt() and 0xFF, equalTo(0xA5))
        assertThat("peek(5)", ppu.peek(5).toInt() and 0xFF, equalTo(0xA5))
        assertThat("peek(6)", ppu.peek(6).toInt() and 0xFF, equalTo(0xA5))

        assertThat("peek left openBus unchanged", ppu.openBus.toInt() and 0xFF, equalTo(0xA5))
    }

    @Test
    fun `peek of $2002 does not change openBus`() {
        val ppu = PpuAddressedMemory()
        ppu[0] = 0x55.toSignedByte()
        ppu.status.register = 0b1110_0000.toSignedByte()

        ppu.peek(2)

        assertThat("peek(2) left openBus at 0x55",
            ppu.openBus.toInt() and 0xFF, equalTo(0x55))
    }


    @Test
    fun `openBus survives save and load`() {
        val nes = com.github.alondero.nestlin.Nestlin()
        nes.loadBytes(TestRoms.nestestBytes())
        nes.powerReset()

        repeat(50) {
            repeat(3) { nes.ppu.tick() }
            nes.apu.tick()
            nes.cpu.tick()
        }

        nes.memory[0x2005] = 0xA5.toSignedByte()

        val readBefore = nes.memory[0x2000].toInt() and 0xFF
        assertThat("read-back before save matches bus", readBefore, equalTo(0xA5))

        val snapshot = ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

        val freshNes = com.github.alondero.nestlin.Nestlin()
        freshNes.loadBytes(TestRoms.nestestBytes())
        freshNes.powerReset()
        freshNes.loadState(ByteArrayInputStream(snapshot))

        assertThat("openBus round-tripped",
            freshNes.memory.ppuAddressedMemory.openBus.toInt() and 0xFF, equalTo(0xA5))

        assertThat("$2000 read on restored instance",
            freshNes.memory[0x2000].toInt() and 0xFF, equalTo(0xA5))
    }

    @Test
    fun `version field reflects v11 format bump`() {
        val nes = com.github.alondero.nestlin.Nestlin()
        nes.loadBytes(TestRoms.nestestBytes())
        nes.powerReset()
        val bytes = ByteArrayOutputStream().also { nes.saveState(it) }.toByteArray()

        val version = ((bytes[4].toInt() and 0xFF) shl 24) or
            ((bytes[5].toInt() and 0xFF) shl 16) or
            ((bytes[6].toInt() and 0xFF) shl 8) or
            (bytes[7].toInt() and 0xFF)

        assertThat("save-state version", version, equalTo(SaveState.VERSION))
    }
}