package com.github.alondero.nestlin.ui

import com.natpryce.hamkrest.absent
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import javafx.scene.input.KeyCode
import org.junit.jupiter.api.Test

class MemoryEditorWindowTest {

    @Test
    fun `grid covers the full 64 KB CPU bus at 16 bytes per row`() {
        assertThat(MemoryEditorWindow.ROWS, equalTo(4096))
        assertThat(MemoryEditorWindow.ROWS * 16, equalTo(0x10000))
    }

    @Test
    fun `formatRow renders the address column, 16 hex bytes, and the ASCII column`() {
        val peek: (Int) -> Byte = { addr -> (addr and 0xFF).toByte() }

        val row = MemoryEditorWindow.formatRow(0x10, peek)

        assertThat(row, equalTo("0100  00 01 02 03 04 05 06 07 08 09 0A 0B 0C 0D 0E 0F ................"))
    }

    @Test
    fun `formatRow peeks exactly the 16 addresses of its row`() {
        val peeked = mutableListOf<Int>()
        val peek: (Int) -> Byte = { addr -> peeked.add(addr); 0 }

        MemoryEditorWindow.formatRow(rowIndex = 0xFFF, peek = peek)

        assertThat(peeked, equalTo((0xFFF0..0xFFFF).toList()))
    }


    @Test
    fun `hexDigit maps number-row and numpad digits to their value`() {
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.DIGIT0), equalTo(0))
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.DIGIT9), equalTo(9))
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.NUMPAD0), equalTo(0))
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.NUMPAD9), equalTo(9))
    }

    @Test
    fun `hexDigit maps A-F to 10-15`() {
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.A), equalTo(0xA))
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.F), equalTo(0xF))
    }

    @Test
    fun `hexDigit returns null for non-hex keys`() {
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.G), absent())
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.LEFT), absent())
        assertThat(MemoryEditorWindow.hexDigit(KeyCode.ENTER), absent())
    }


    @Test
    fun `regionForAddress classifies the NES CPU bus into four regions`() {
        assertThat(MemoryEditorWindow.regionForAddress(0x0000), equalTo(MemoryRegion.RAM))
        assertThat(MemoryEditorWindow.regionForAddress(0x07FF), equalTo(MemoryRegion.RAM))
        assertThat(MemoryEditorWindow.regionForAddress(0x0800), equalTo(MemoryRegion.RAM))
        assertThat(MemoryEditorWindow.regionForAddress(0x1FFF), equalTo(MemoryRegion.RAM))
        assertThat(MemoryEditorWindow.regionForAddress(0x2000), equalTo(MemoryRegion.PPU))
        assertThat(MemoryEditorWindow.regionForAddress(0x2007), equalTo(MemoryRegion.PPU))
        assertThat(MemoryEditorWindow.regionForAddress(0x3FFF), equalTo(MemoryRegion.PPU))
        assertThat(MemoryEditorWindow.regionForAddress(0x4000), equalTo(MemoryRegion.APU_IO))
        assertThat(MemoryEditorWindow.regionForAddress(0x4017), equalTo(MemoryRegion.APU_IO))
        assertThat(MemoryEditorWindow.regionForAddress(0x401F), equalTo(MemoryRegion.APU_IO))
        assertThat(MemoryEditorWindow.regionForAddress(0x4020), equalTo(MemoryRegion.CART))
        assertThat(MemoryEditorWindow.regionForAddress(0xFFFF), equalTo(MemoryRegion.CART))
    }

    @Test
    fun `regionForAddress handles negative addresses defensively as CART`() {
        assertThat(MemoryEditorWindow.regionForAddress(-1), equalTo(MemoryRegion.CART))
    }

    @Test
    fun `regionColor returns distinct muted colours for all four regions`() {
        val regions = listOf(
            MemoryEditorWindow.regionColor(MemoryRegion.RAM),
            MemoryEditorWindow.regionColor(MemoryRegion.PPU),
            MemoryEditorWindow.regionColor(MemoryRegion.APU_IO),
            MemoryEditorWindow.regionColor(MemoryRegion.CART),
        )
        assertThat(regions.toSet().size, equalTo(regions.size))
        for ((r, g, b) in regions) {
            assertThat(r > 200 && g > 200 && b > 200, equalTo(true))
        }
    }


    @Test
    fun `formatAsciiColumn renders printable bytes as chars and others as dots`() {
        val bytes = byteArrayOf(
            0x20, 0x41, 0x7E,
            0x00, 0x1F,
            0x7F,
            0x80.toByte(), 0xFF.toByte(),
        )

        val ascii = MemoryEditorWindow.formatAsciiColumn(bytes)

        assertThat(ascii, equalTo(" A~....."))
    }

    @Test
    fun `formatAsciiColumn on empty input returns an empty string`() {
        assertThat(MemoryEditorWindow.formatAsciiColumn(byteArrayOf()), equalTo(""))
    }

    @Test
    fun `formatRow includes the 16-char ASCII column on the right`() {
        val peek: (Int) -> Byte = { addr ->
            val ch = "HELLO, WORLD!!!".toByteArray(Charsets.US_ASCII)
            val offset = addr - 0x100
            if (offset in ch.indices) ch[offset] else 0
        }

        val row = MemoryEditorWindow.formatRow(0x10, peek)

        assertThat(row, equalTo("0100  48 45 4C 4C 4F 2C 20 57 4F 52 4C 44 21 21 21 00 HELLO, WORLD!!!."))
    }


    @Test
    fun `parseAddress accepts plain hex strings`() {
        assertThat(MemoryEditorWindow.parseAddress("0000"), equalTo(0x0000))
        assertThat(MemoryEditorWindow.parseAddress("00A5"), equalTo(0x00A5))
        assertThat(MemoryEditorWindow.parseAddress("2000"), equalTo(0x2000))
        assertThat(MemoryEditorWindow.parseAddress("FFFF"), equalTo(0xFFFF))
    }

    @Test
    fun `parseAddress strips a leading dollar sign`() {
        assertThat(MemoryEditorWindow.parseAddress("\$00A5"), equalTo(0x00A5))
        assertThat(MemoryEditorWindow.parseAddress("\$2000"), equalTo(0x2000))
        assertThat(MemoryEditorWindow.parseAddress("\$FFFF"), equalTo(0xFFFF))
    }

    @Test
    fun `parseAddress is case-insensitive and tolerates surrounding whitespace`() {
        assertThat(MemoryEditorWindow.parseAddress("  2000  "), equalTo(0x2000))
        assertThat(MemoryEditorWindow.parseAddress("  \$00a5  "), equalTo(0x00A5))
    }

    @Test
    fun `parseAddress returns null for empty or whitespace-only input`() {
        assertThat(MemoryEditorWindow.parseAddress(""), absent())
        assertThat(MemoryEditorWindow.parseAddress("   "), absent())
    }

    @Test
    fun `parseAddress returns null for non-hex characters`() {
        assertThat(MemoryEditorWindow.parseAddress("ZZZZ"), absent())
        assertThat(MemoryEditorWindow.parseAddress("0x2000"), absent())
        assertThat(MemoryEditorWindow.parseAddress("2000h"), absent())
        assertThat(MemoryEditorWindow.parseAddress("20 00"), absent())
    }

    @Test
    fun `parseAddress returns null for out-of-range values`() {
        assertThat(MemoryEditorWindow.parseAddress("10000"), absent())
        assertThat(MemoryEditorWindow.parseAddress("FFFFF"), absent())
    }
}
