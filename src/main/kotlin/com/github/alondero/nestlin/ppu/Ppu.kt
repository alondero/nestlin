package com.github.alondero.nestlin.ppu

import com.github.alondero.nestlin.*
import com.github.alondero.nestlin.gamepak.BankWindows
import com.github.alondero.nestlin.ui.FrameListener
import java.io.DataInput
import java.io.DataOutput

const val RESOLUTION_WIDTH = 256
const val RESOLUTION_HEIGHT = 240

const val POST_RENDER_SCANLINE = 240

internal fun beamHasDrawnRow(targetY: Int, beamScanline: Int): Boolean = beamScanline > targetY

class Ppu(var memory: Memory) {

    private var cycle = 0
    private var scanline = 0

    val currentScanline: Int get() = scanline
    val currentCycle: Int get() = cycle

    fun aimBrightness(x: Int, y: Int): Int {
        if (x < 0 || y < 0 || x >= RESOLUTION_WIDTH || y >= RESOLUTION_HEIGHT) return -1
        if (!beamHasDrawnRow(y, scanline)) return 0
        val rgb = frame[x, y]
        return ((rgb shr 16) and 0xFF) + ((rgb shr 8) and 0xFF) + (rgb and 0xFF)
    }

    var region: Region = Region.NTSC

    var ticksElapsed: Long = 0L
        private set

    private fun reverseBits(value: Int): Int {
        var result = 0
        var v = value
        for (i in 0..7) {
            result = (result shl 1) or (v and 1)
            v = v shr 1
        }
        return result
    }

    private var patternShiftLow: Int = 0
    private var patternShiftHigh: Int = 0

    private var paletteShiftLow: Int = 0
    private var paletteShiftHigh: Int = 0

    private var patternLatchLow: Byte = 0
    private var patternLatchHigh: Byte = 0
    private var paletteLatch: Int = 0

    private class SpriteSlot {
        var index: Int = 0
        var y: Int = 0
        var tileIndex: Byte = 0
        var attributes: Byte = 0
        var x: Int = 0
        var tileY: Int = 0
        var tileDataLow: Byte = 0
        var tileDataHigh: Byte = 0
        var shiftLow: Int = 0
        var shiftHigh: Int = 0
        var xCounter: Int = 0
        var isActive: Boolean = false

        val paletteIndex: Int get() = attributes.toUnsignedInt() and 0x03
        val priority: Int get() = (attributes.toUnsignedInt() shr 5) and 0x01
        val horizontalFlip: Boolean get() = attributes.toUnsignedInt() and 0x40 != 0
        val verticalFlip: Boolean get() = attributes.toUnsignedInt() and 0x80 != 0

        fun copyOamFrom(other: SpriteSlot) {
            index = other.index
            y = other.y
            tileIndex = other.tileIndex
            attributes = other.attributes
            x = other.x
        }
    }

    private var activeSpriteBuffer = Array(8) { SpriteSlot() }
    private var activeSpriteCount = 0
    private val secondaryOam = Array(8) { SpriteSlot() }
    private var secondaryOamCount = 0
    private var nextScanlineSprites = Array(8) { SpriteSlot() }
    private var nextScanlineSpriteCount = 0

    private var spriteTileLowLatch: Byte = 0
    private var spriteTileHighLatch: Byte = 0
    private var spritePatternAddrLatch: Int = 0

    private val frameListeners = java.util.concurrent.CopyOnWriteArrayList<FrameListener>()
    private val frameCompletionListeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private var vBlank = false

    private val frameA = Frame()
    private val frameB = Frame()
    private var frame: Frame = frameA

    @Volatile
    var publishedFrame: Frame = frameB
        private set

    private var frameCount = 0

    private var lastNametableByte: Byte = 0

    private var frameCompletedThisTick = false

    fun tick() {
        ticksElapsed++

        val renderingEnabled = rendering()
        val renderingActive = renderingEnabled && (scanline in 0 until RESOLUTION_HEIGHT || scanline == region.preRenderScanline)

        if (renderingActive) {
            if (cycle == 0) {
                preloadFirstTwoTiles()
            }

            if (cycle == 256) {
                with(memory.ppuAddressedMemory) {
                    vRamAddress.coarseXScroll = tempVRamAddress.coarseXScroll
                    vRamAddress.horizontalNameTable = tempVRamAddress.horizontalNameTable
                }
            }

            if (cycle == 64) {
                evaluateSpritesForTargetScanline(targetScanlineForSpriteEval())
            }

            when (cycle) {
                in 0..255 -> fetchData()
                in 256..319 -> fetchSpriteTile()
                in 320..335 -> fetchData()
            }
            if (scanline < RESOLUTION_HEIGHT && cycle in 1..256) renderPixel()
            checkAndSetVerticalAndHorizontalData()

        } else if (scanline < RESOLUTION_HEIGHT && cycle in 1..256) {
            frame[cycle - 1, scanline] = resolveColor(backdropPaletteAddress())
        }

        if (scanline == 241 && cycle == 0) {
            vBlank = true
            memory.ppuAddressedMemory.setVBlank()
        }

        if (scanline == region.preRenderScanline && cycle == 0) {memory.ppuAddressedMemory.clearVBlankAtPreRender()}


        if (renderingActive && cycle % 8 == 0 && cycle > 0 && ((cycle <= 255) || (cycle >= 328 && cycle <= 336))) {
            patternShiftLow = (patternShiftLow and 0xFF00) or patternLatchLow.toUnsignedInt()
            patternShiftHigh = (patternShiftHigh and 0xFF00) or patternLatchHigh.toUnsignedInt()

            paletteShiftLow = (paletteShiftLow and 0xFF00) or (if ((paletteLatch and 0x01) != 0) 0xFF else 0x00)
            paletteShiftHigh = (paletteShiftHigh and 0xFF00) or (if ((paletteLatch and 0x02) != 0) 0xFF else 0x00)
        }



        if (cycle < 339) {
            cycle++
        } else if (
            cycle == 340 ||
            (scanline == region.preRenderScanline &&
                renderingEnabled &&
                region == Region.NTSC &&
                (frameCount and 1) == 1)
        ) {
            endLine()
        } else {
            cycle++
        }
    }

    private val chrPages = IntArray(BankWindows.CHR_PAGES)
    private var chrData = ByteArray(0)
    private val nametables = Array(4) { memory.ppuAddressedMemory.ppuInternalMemory.nametableAt(it) }
    private var nametableMirroring: PpuInternalMemory.Mirroring? = null
    private val colours = IntArray(32)
    private var coloursPaletteVersion = -1
    private var coloursMask = -1
    private var coloursRegion = region
    private val spritePixels = IntArray(8)
    private val spriteLines = LongArray(RESOLUTION_HEIGHT + 1)
    private var spriteLinesVersion = -1
    private var spriteLinesHeight = 0

    internal var completedFrames = 0L
        private set

    internal val isRendering: Boolean get() = rendering()

    internal fun usesBankWindows(windows: BankWindows): Boolean {
        chrData = windows.chrData
        for (page in chrPages.indices) {
            val offset = windows.chrOffset(page)
            if (offset < 0 || offset + BankWindows.CHR_PAGE_SIZE > chrData.size) return false
            chrPages[page] = offset
        }
        return true
    }

    internal fun advance(dots: Int) {
        refreshCaches()
        val rendering = rendering()
        var left = dots
        while (left > 0) {
            val used = when {
                scanline < RESOLUTION_HEIGHT ->
                    if (rendering) advanceRenderedLine(left) else advanceBackdropLine(left)
                cycle == 0 || (scanline == region.preRenderScanline && rendering) -> 0
                else -> advanceIdleLine(left)
            }
            if (used == 0) {
                tick()
                left--
            } else {
                ticksElapsed += used
                left -= used
            }
        }
    }

    private fun refreshCaches() {
        val registers = memory.ppuAddressedMemory
        val internal = registers.ppuInternalMemory
        if (internal.mirroring !== nametableMirroring) {
            nametableMirroring = internal.mirroring
            for (quadrant in nametables.indices) nametables[quadrant] = internal.nametableAt(quadrant)
        }
        val mask = registers.mask.register.toInt() and 0xE1
        if (internal.paletteVersion != coloursPaletteVersion || mask != coloursMask || region != coloursRegion) {
            coloursPaletteVersion = internal.paletteVersion
            coloursMask = mask
            coloursRegion = region
            val source = NesPalette.emphasised(emphasisBits(registers.mask))
            val indexMask = if (registers.mask.greyscale()) 0x30 else 0x3F
            for (entry in colours.indices) colours[entry] = source[internal.paletteEntry(entry) and indexMask]
        }
    }

    private fun advanceIdleLine(left: Int): Int {
        val used = minOf(left, DOTS_PER_LINE - cycle)
        moveWithinLine(used)
        return used
    }

    private fun advanceBackdropLine(left: Int): Int {
        val used = minOf(left, DOTS_PER_LINE - cycle)
        val from = maxOf(cycle, 1) - 1
        val until = minOf(cycle + used, RESOLUTION_WIDTH + 1) - 1
        if (until > from) frame.scanlines[scanline].fill(resolveColor(backdropPaletteAddress()), from, until)
        moveWithinLine(used)
        return used
    }

    private fun moveWithinLine(dots: Int) {
        cycle += dots
        if (cycle == DOTS_PER_LINE) endLine()
    }

    private fun advanceRenderedLine(left: Int): Int {
        val start = cycle
        return when {
            start < 256 -> {
                val tiles = minOf((256 - start) shr 3, left shr 3)
                if (start and 7 != 0 || tiles == 0) return 0
                renderTiles(start, tiles)
                cycle += tiles * 8
                tiles * 8
            }
            start < 288 -> {
                val slots = minOf((288 - start) shr 2, left shr 2)
                if (start and 3 != 0 || slots == 0) return 0
                fetchSpriteSlots(start, slots)
                cycle += slots * 4
                slots * 4
            }
            start < 320 -> {
                val used = minOf(left, 320 - start)
                cycle += used
                used
            }
            start < 336 -> {
                if (start and 7 != 0 || left < 8) return 0
                if (start == 328) reloadShifters()
                prefetchTile()
                cycle += 8
                8
            }
            start == 336 -> {
                reloadShifters()
                cycle++
                1
            }
            else -> {
                val used = minOf(left, DOTS_PER_LINE - start)
                moveWithinLine(used)
                used
            }
        }
    }

    private fun reloadShifters() {
        patternShiftLow = (patternShiftLow and 0xFF00) or patternLatchLow.toUnsignedInt()
        patternShiftHigh = (patternShiftHigh and 0xFF00) or patternLatchHigh.toUnsignedInt()
        paletteShiftLow = (paletteShiftLow and 0xFF00) or (if ((paletteLatch and 0x01) != 0) 0xFF else 0x00)
        paletteShiftHigh = (paletteShiftHigh and 0xFF00) or (if ((paletteLatch and 0x02) != 0) 0xFF else 0x00)
    }

    private fun patternByte(address: Int): Byte =
        chrData[chrPages[address shr 10] + (address and 0x3FF)]

    private fun prefetchTile() {
        val registers = memory.ppuAddressedMemory
        val internal = registers.ppuInternalMemory
        val v = registers.vRamAddress.asAddress()
        val table = nametables[(v shr 10) and 3]
        lastNametableByte = table[v and 0x3FF]
        val attribute = table[0x3C0 or ((v shr 4) and 0x38) or ((v shr 2) and 0x07)].toInt()
        paletteLatch = (attribute shr (((v shr 4) and 4) or (v and 2))) and 0x03
        val base = registers.controller.backgroundPatternTableAddress()
        val pattern = base + (lastNametableByte.toUnsignedInt() shl 4) + (v shr 12)
        patternLatchLow = patternByte(pattern)
        patternLatchHigh = patternByte(pattern + 8)
        if (base == 0) internal.fetchA12Low(4) else {
            internal.fetchA12Low(2)
            internal.fetchA12High()
        }
    }

    private fun fetchSpriteSlots(start: Int, slots: Int) {
        val registers = memory.ppuAddressedMemory
        val internal = registers.ppuInternalMemory
        if (start == 256) {
            with(registers) {
                vRamAddress.coarseXScroll = tempVRamAddress.coarseXScroll
                vRamAddress.horizontalNameTable = tempVRamAddress.horizontalNameTable
            }
            renderPixel()
        }
        val first = (start - 256) shr 2
        for (slot in first until first + slots) {
            val entry = if (slot < secondaryOamCount) secondaryOam[slot] else null
            val address = resolveSpritePatternAddress(entry)
            spritePatternAddrLatch = address
            internal.fetchA12Low(2)
            if (address + 8 < 0x2000) {
                if (address < 0x1000 && address + 8 >= 0x1000) {
                    internal.fetchA12Low(1)
                    internal.fetchA12High()
                } else if (address < 0x1000) {
                    internal.fetchA12Low(2)
                } else {
                    internal.fetchA12High()
                }
                spriteTileLowLatch = patternByte(address)
                spriteTileHighLatch = patternByte(address + 8)
            } else {
                spriteTileLowLatch = internal[address]
                spriteTileHighLatch = internal[address + 8]
            }
            if (entry != null) buildActiveSprite(entry, spriteTileLowLatch, spriteTileHighLatch)
        }
    }

    private fun renderTiles(start: Int, tiles: Int) {
        val registers = memory.ppuAddressedMemory
        val internal = registers.ppuInternalMemory

        val base = registers.controller.backgroundPatternTableAddress()
        if (base == 0) internal.fetchA12Low(4 * (if (start == 0) tiles + 2 else tiles)) else {
            internal.fetchA12Low(2)
            internal.fetchA12High()
        }

        val row = frame.scanlines[scanline]
        val mask = registers.mask
        val backgroundMask = if (mask.showBackground()) 0xFF else 0
        val leftMask = if (mask.backgroundInLeftmost8px()) backgroundMask else 0
        val nextBit = 9 - registers.fineXScroll
        val chr = chrData
        val pages = chrPages
        val palette = colours
        val expand = EXPANDED_BITS

        var v = registers.vRamAddress.asAddress()
        val fineY = v shr 12
        var shiftLow = patternShiftLow
        var shiftHigh = patternShiftHigh
        var attributeLow = paletteShiftLow
        var attributeHigh = paletteShiftHigh
        var latchLow = patternLatchLow.toInt() and 0xFF
        var latchHigh = patternLatchHigh.toInt() and 0xFF
        var latchPalette = paletteLatch
        var nametableByte = 0

        if (start == 0) {
            repeat(2) {
                val table = nametables[(v shr 10) and 3]
                val attribute = table[0x3C0 or ((v shr 4) and 0x38) or ((v shr 2) and 0x07)].toInt()
                latchPalette = (attribute shr (((v shr 4) and 4) or (v and 2))) and 0x03
                val pattern = base + ((table[v and 0x3FF].toInt() and 0xFF) shl 4) + fineY
                val offset = pages[pattern shr 10] + (pattern and 0x3FF)
                shiftLow = ((shiftLow shl 8) and 0xFF00) or (chr[offset].toInt() and 0xFF)
                shiftHigh = ((shiftHigh shl 8) and 0xFF00) or (chr[offset + 8].toInt() and 0xFF)
                attributeLow = ((attributeLow shl 8) and 0xFF00) or (-(latchPalette and 1) and 0xFF)
                attributeHigh = ((attributeHigh shl 8) and 0xFF00) or (-(latchPalette shr 1) and 0xFF)
                v = if (v and 0x1F == 0x1F) (v and 0x1F.inv()) xor 0x400 else v + 1
            }
        }

        for (dot in start until start + tiles * 8 step 8) {
            if (dot == 64) selectSpritesForLine(scanline + 1)

            var low = 0
            var high = 0
            var paletteLow = 0
            var paletteHigh = 0
            if (dot != 0) {
                val firstBit = nextBit + 6
                low = ((shiftLow shr firstBit) and 1) shl 7
                high = ((shiftHigh shr firstBit) and 1) shl 7
                paletteLow = ((attributeLow shr firstBit) and 1) shl 7
                paletteHigh = ((attributeHigh shr firstBit) and 1) shl 7
                shiftLow = ((shiftLow shl 1) and 0xFF00) or latchLow
                shiftHigh = ((shiftHigh shl 1) and 0xFF00) or latchHigh
                attributeLow = ((attributeLow shl 1) and 0xFF00) or (-(latchPalette and 1) and 0xFF)
                attributeHigh = ((attributeHigh shl 1) and 0xFF00) or (-(latchPalette shr 1) and 0xFF)
            }
            low = low or ((shiftLow shr nextBit) and 0x7F)
            high = high or ((shiftHigh shr nextBit) and 0x7F)
            paletteLow = paletteLow or ((attributeLow shr nextBit) and 0x7F)
            paletteHigh = paletteHigh or ((attributeHigh shr nextBit) and 0x7F)
            shiftLow = (shiftLow shl 7) and 0xFFFF
            shiftHigh = (shiftHigh shl 7) and 0xFFFF
            attributeLow = (attributeLow shl 7) and 0xFFFF
            attributeHigh = (attributeHigh shl 7) and 0xFFFF

            val visible = when {
                dot >= 16 -> backgroundMask
                dot == 0 -> leftMask
                else -> (leftMask and 0x80) or (backgroundMask and 0x7F)
            }
            val opaque = (low or high) and visible
            val pixels = expand[low and visible] or (expand[high and visible] shl 1) or
                (expand[paletteLow and opaque] shl 2) or (expand[paletteHigh and opaque] shl 3)
            val x = dot - 1
            if (dot != 0) row[x] = palette[(pixels ushr 56).toInt()]
            row[x + 1] = palette[(pixels ushr 48).toInt() and 0xF]
            row[x + 2] = palette[(pixels ushr 40).toInt() and 0xF]
            row[x + 3] = palette[(pixels ushr 32).toInt() and 0xF]
            row[x + 4] = palette[(pixels ushr 24).toInt() and 0xF]
            row[x + 5] = palette[(pixels ushr 16).toInt() and 0xF]
            row[x + 6] = palette[(pixels ushr 8).toInt() and 0xF]
            row[x + 7] = palette[pixels.toInt() and 0xF]
            if (activeSpriteCount != 0) overlaySprites(row, dot, opaque)

            val table = nametables[(v shr 10) and 3]
            nametableByte = table[v and 0x3FF].toInt() and 0xFF
            val attribute = table[0x3C0 or ((v shr 4) and 0x38) or ((v shr 2) and 0x07)].toInt()
            latchPalette = (attribute shr (((v shr 4) and 4) or (v and 2))) and 0x03
            val pattern = base + (nametableByte shl 4) + fineY
            val offset = pages[pattern shr 10] + (pattern and 0x3FF)
            latchLow = chr[offset].toInt() and 0xFF
            latchHigh = chr[offset + 8].toInt() and 0xFF
            v = if (v and 0x1F == 0x1F) (v and 0x1F.inv()) xor 0x400 else v + 1
        }

        patternShiftLow = shiftLow
        patternShiftHigh = shiftHigh
        paletteShiftLow = attributeLow
        paletteShiftHigh = attributeHigh
        patternLatchLow = latchLow.toByte()
        patternLatchHigh = latchHigh.toByte()
        paletteLatch = latchPalette
        lastNametableByte = nametableByte.toByte()
        registers.vRamAddress.setAddress(v)
        if (start + tiles * 8 == 256) registers.vRamAddress.incrementVerticalPosition()
    }

    private fun selectSpritesForLine(target: Int) {
        val registers = memory.ppuAddressedMemory
        val oam = registers.objectAttributeMemory
        val height = if (registers.controller.spriteSize() == Control.SpriteSize.X_8_16) 16 else 8
        if (oam.version != spriteLinesVersion || height != spriteLinesHeight) {
            spriteLinesVersion = oam.version
            spriteLinesHeight = height
            spriteLines.fill(0L)
            for (index in 0 until 64) {
                val y = oam[index * 4].toUnsignedInt()
                for (line in y + 1..minOf(y + height, RESOLUTION_HEIGHT)) {
                    spriteLines[line] = spriteLines[line] or (1L shl index)
                }
            }
        }
        secondaryOamCount = 0
        val startIndex = (registers.oamAddress.toUnsignedInt() shr 2) and 0x3F
        var candidates = java.lang.Long.rotateRight(spriteLines[target], startIndex)
        while (candidates != 0L) {
            if (secondaryOamCount == secondaryOam.size) {
                registers.status.register = registers.status.register.setBit(5)
                return
            }
            val index = (startIndex + java.lang.Long.numberOfTrailingZeros(candidates)) and 0x3F
            candidates = candidates and (candidates - 1)
            val slot = secondaryOam[secondaryOamCount++]
            slot.index = index
            slot.y = oam[index * 4].toUnsignedInt()
            slot.tileIndex = oam[index * 4 + 1]
            slot.attributes = oam[index * 4 + 2]
            slot.x = oam[index * 4 + 3].toUnsignedInt()
            val row = target - slot.y - 1
            slot.tileY = if (slot.verticalFlip) height - 1 - row else row
        }
    }

    private fun overlaySprites(row: IntArray, dot: Int, backgroundOpaque: Int) {
        val firstPixel = if (dot == 0) 1 else 0
        val pixelCount = 8 - firstPixel
        var covered = 0
        for (i in 0 until activeSpriteCount) {
            val sprite = activeSpriteBuffer[i]
            if (sprite.xCounter > pixelCount) {
                sprite.xCounter -= pixelCount
                continue
            }
            if (sprite.xCounter == 0 && sprite.shiftLow or sprite.shiftHigh == 0) continue
            covered = shiftSpriteAcrossTile(sprite, firstPixel, covered)
        }
        if (covered == 0) return
        val mask = memory.ppuAddressedMemory.mask
        if (!mask.showSprites()) return
        val showLeft = mask.spritesInLeftmost8px()
        val hitLeft = showLeft && mask.backgroundInLeftmost8px()
        for (pixel in firstPixel..7) {
            if ((covered shr (7 - pixel)) and 1 == 0) continue
            val x = dot - 1 + pixel
            if (x < 8 && !showLeft) continue
            val overlay = spritePixels[pixel]
            val behind = (backgroundOpaque shr (7 - pixel)) and 1 != 0
            if (behind && overlay and SPRITE_ZERO != 0 && x < 255 && (x >= 8 || hitLeft)) {
                val status = memory.ppuAddressedMemory.status
                status.register = status.register.setBit(6)
            }
            if (!behind || overlay and SPRITE_BEHIND_BACKGROUND == 0) row[x] = colours[overlay and 0x1F]
        }
    }

    private fun shiftSpriteAcrossTile(sprite: SpriteSlot, firstPixel: Int, alreadyCovered: Int): Int {
        var covered = alreadyCovered
        val tag = 0x10 or (sprite.paletteIndex shl 2) or
            (if (sprite.priority != 0) SPRITE_BEHIND_BACKGROUND else 0) or
            (if (sprite.index == 0) SPRITE_ZERO else 0)
        for (pixel in firstPixel..7) {
            if (sprite.xCounter > 0) {
                sprite.xCounter--
                if (sprite.xCounter == 0) sprite.isActive = true
            } else {
                sprite.shiftLow = (sprite.shiftLow shl 1) and 0xFF
                sprite.shiftHigh = (sprite.shiftHigh shl 1) and 0xFF
            }
            if (!sprite.isActive) continue
            val value = ((sprite.shiftHigh shr 6) and 2) or (sprite.shiftLow shr 7)
            val bit = 0x80 shr pixel
            if (value != 0 && covered and bit == 0) {
                covered = covered or bit
                spritePixels[pixel] = tag or value
            }
        }
        return covered
    }

    internal fun dotsUntilVBlank(): Int = when {
        scanline < VBLANK_SCANLINE -> (VBLANK_SCANLINE - scanline) * DOTS_PER_LINE - cycle + 1
        scanline == VBLANK_SCANLINE && cycle == 0 -> 1
        else -> Int.MAX_VALUE
    }

    internal fun dotsUntilFrameEnd(): Int = (region.totalScanlines - scanline) * DOTS_PER_LINE - cycle - 1

    internal fun dotsUntilPreRender(): Int =
        if (scanline == region.preRenderScanline && cycle > 0) 0
        else (region.preRenderScanline - scanline) * DOTS_PER_LINE - cycle + 1

    internal val inVBlankLull: Boolean
        get() = scanline < region.preRenderScanline &&
            (scanline > VBLANK_SCANLINE || (scanline == VBLANK_SCANLINE && cycle > 0))

    internal fun dotsUntilStatusChange(): Int = when {
        inVBlankLull || (scanline == region.preRenderScanline && cycle == 0) -> dotsUntilPreRender()
        scanline == RESOLUTION_HEIGHT || scanline == VBLANK_SCANLINE -> dotsUntilVBlank()
        !rendering() && scanline < RESOLUTION_HEIGHT -> dotsUntilVBlank()
        else -> {
            var next = DOTS_PER_LINE - cycle + 1
            val status = memory.ppuAddressedMemory.status
            if (cycle <= 64 && !status.spriteOverflow()) next = 65 - cycle
            if (cycle <= 256 && scanline < RESOLUTION_HEIGHT && !status.sprite0Hit()) {
                for (i in 0 until activeSpriteCount) {
                    val sprite = activeSpriteBuffer[i]
                    if (sprite.index != 0) continue
                    if (sprite.xCounter == 0 && sprite.shiftLow or sprite.shiftHigh == 0) continue
                    next = minOf(next, maxOf(sprite.xCounter, 1))
                }
            }
            next
        }
    }

    internal fun dotsUntilA12Clocks(clocks: Int): Int {
        if (!rendering()) return Int.MAX_VALUE
        val controller = memory.ppuAddressedMemory.controller
        val perLine = if (controller.spriteSize() == Control.SpriteSize.X_8_16) 6 else 2
        val safeLines = clocks / perLine - 1
        if (safeLines > 0) return safeLines * DOTS_PER_LINE
        if (scanline in RESOLUTION_HEIGHT until region.preRenderScanline) return dotsUntilPreRender()
        val backgroundHigh = controller.backgroundPatternTableAddress() != 0
        val settled = !backgroundHigh || memory.ppuAddressedMemory.ppuInternalMemory.a12High
        return when {
            cycle < 256 && !settled -> 1
            cycle <= 258 -> 259 - cycle
            cycle < 288 -> 1
            backgroundHigh && cycle <= 324 -> 325 - cycle
            else -> DOTS_PER_LINE - cycle + 1
        }
    }

    private companion object {
        const val DOTS_PER_LINE = 341
        const val VBLANK_SCANLINE = 241
        const val SPRITE_BEHIND_BACKGROUND = 0x100
        const val SPRITE_ZERO = 0x200

        val EXPANDED_BITS = LongArray(256) { bits ->
            var expanded = 0L
            for (bit in 0..7) if ((bits shr bit) and 1 != 0) expanded = expanded or (1L shl (bit * 8))
            expanded
        }
    }

    private fun rendering() = with (memory.ppuAddressedMemory.mask) { showBackground() || showSprites() }

    private fun resolveColor(paletteAddr: Int): Int {
        val mask = memory.ppuAddressedMemory.mask
        var index = memory.ppuAddressedMemory.ppuInternalMemory[paletteAddr].toUnsignedInt()
        if (mask.greyscale()) index = index and 0x30
        return NesPalette.getRgb(index, emphasisBits(mask))
    }

    private fun emphasisBits(mask: Mask): Int {
        val bits = (mask.register.toUnsignedInt() shr 5) and 0x07
        return if (region == Region.PAL) {
            (bits and 0x4) or ((bits and 0x1) shl 1) or ((bits and 0x2) shr 1)
        } else bits
    }

    private fun backdropPaletteAddress(): Int {
        val v = memory.ppuAddressedMemory.vRamAddress.asAddress() and 0x3FFF
        return if (v >= 0x3F00) 0x3F00 or (v and 0x1F) else 0x3F00
    }

    private fun checkAndSetVerticalAndHorizontalData() {
        when (cycle) {
            255 -> memory.ppuAddressedMemory.vRamAddress.incrementVerticalPosition()
        }

        if (scanline == region.preRenderScanline && cycle in 279..303) {
            with (memory.ppuAddressedMemory) {
                vRamAddress.coarseYScroll = tempVRamAddress.coarseYScroll
                vRamAddress.verticalNameTable = tempVRamAddress.verticalNameTable
                vRamAddress.fineYScroll = tempVRamAddress.fineYScroll
            }
        }
    }

    private fun endLine() {
        val previous = activeSpriteBuffer
        activeSpriteBuffer = nextScanlineSprites
        nextScanlineSprites = previous
        activeSpriteCount = nextScanlineSpriteCount
        nextScanlineSpriteCount = 0
        secondaryOamCount = 0

        when (scanline) {
            region.totalScanlines - 1 -> endFrame()
            else -> scanline++
        }
        cycle = 0
    }

    private fun endFrame() {
        val published = frame
        frame = if (published === frameA) frameB else frameA
        publishedFrame = published

        for (listener in frameListeners) {
            listener.frameUpdated(published)
        }
        frameCount++

        frameCompletedThisTick = true
        completedFrames++
        for (listener in frameCompletionListeners) {
            listener.invoke()
        }

        scanline = 0
        vBlank = false

    }

    private fun targetScanlineForSpriteEval(): Int =
        if (scanline == region.preRenderScanline) 0 else scanline + 1

    private fun evaluateSpritesForTargetScanline(target: Int) {
        secondaryOamCount = 0
        val oam = memory.ppuAddressedMemory.objectAttributeMemory
        val spriteSize = memory.ppuAddressedMemory.controller.spriteSize()
        val spriteHeight = if (spriteSize == Control.SpriteSize.X_8_16) 16 else 8
        val startIndex = (memory.ppuAddressedMemory.oamAddress.toUnsignedInt() shr 2) and 0x3F

        for (n in 0 until 64) {
            val i = (startIndex + n) and 0x3F
            val y = oam[i * 4].toUnsignedInt()
            if (target > y && target <= y + spriteHeight) {
                if (secondaryOamCount >= secondaryOam.size) {
                    memory.ppuAddressedMemory.status.register =
                        memory.ppuAddressedMemory.status.register.setBit(5)
                    break
                }
                val s = secondaryOam[secondaryOamCount++]
                s.index = i
                s.y = y
                s.tileIndex = oam[i * 4 + 1]
                s.attributes = oam[i * 4 + 2]
                s.x = oam[i * 4 + 3].toUnsignedInt()
                val tileYOffset = target - y - 1
                s.tileY = if (s.verticalFlip) (spriteHeight - 1) - tileYOffset else tileYOffset
            }
        }
    }

    private fun fetchSpriteTile() {
        val slotIndex = (cycle - 256) / 4
        if (slotIndex >= 8) return
        val accessType = (cycle - 256) % 4

        val mem = memory.ppuAddressedMemory.ppuInternalMemory
        val entry = if (slotIndex < secondaryOamCount) secondaryOam[slotIndex] else null

        when (accessType) {
            0, 1 -> {
                val vramAddr = memory.ppuAddressedMemory.vRamAddress.asAddress()
                mem[0x2000 or (vramAddr and 0x0FFF)]
            }
            2 -> {
                spritePatternAddrLatch = resolveSpritePatternAddress(entry)
                spriteTileLowLatch = mem[spritePatternAddrLatch]
            }
            3 -> {
                spriteTileHighLatch = mem[spritePatternAddrLatch + 8]
                if (entry != null) {
                    buildActiveSprite(entry, spriteTileLowLatch, spriteTileHighLatch)
                }
            }
        }
    }

    private fun resolveSpritePatternAddress(entry: SpriteSlot?): Int {
        val controller = memory.ppuAddressedMemory.controller
        val spritePatternBase = controller.spritePatternTableAddress()
        if (entry == null) return spritePatternBase + (0xFF * 16)

        val tileIndex = entry.tileIndex.toUnsignedInt()
        return if (controller.spriteSize() == Control.SpriteSize.X_8_16) {
            val base = (tileIndex and 0x01) * 0x1000
            val tileNumber = (tileIndex and 0xFE) + if (entry.tileY >= 8) 1 else 0
            base + (tileNumber * 16) + (entry.tileY and 0x07)
        } else {
            spritePatternBase + (tileIndex * 16) + entry.tileY
        }
    }

    private fun buildActiveSprite(entry: SpriteSlot, low: Byte, high: Byte) {
        val active = nextScanlineSprites[nextScanlineSpriteCount++]
        active.copyOamFrom(entry)
        active.tileDataLow = low
        active.tileDataHigh = high
        active.xCounter = entry.x + 1
        active.isActive = false
        if (entry.horizontalFlip) {
            active.shiftLow = reverseBits(low.toUnsignedInt() and 0xFF)
            active.shiftHigh = reverseBits(high.toUnsignedInt() and 0xFF)
        } else {
            active.shiftLow = low.toUnsignedInt()
            active.shiftHigh = high.toUnsignedInt()
        }
    }

    private fun preloadFirstTwoTiles() {
        with(memory.ppuAddressedMemory) {
            for (tileNum in 0..1) {
                val nametableByte = ppuInternalMemory[0x2000 or (vRamAddress.asAddress() and 0x0FFF)]

                val v = vRamAddress.asAddress()
                val attributeAddr = 0x23C0 or (v and 0x0C00) or ((v shr 4) and 0x38) or ((v shr 2) and 0x07)
                val attributeByte = ppuInternalMemory[attributeAddr].toUnsignedInt()
                val shift = ((v shr 4) and 4) or (v and 2)
                val paletteData = ((attributeByte shr shift) and 0x03)

                val patternTableBase = controller.backgroundPatternTableAddress()
                val tileIndex = nametableByte.toUnsignedInt()
                val fineY = vRamAddress.fineYScroll
                val patternLowAddr = patternTableBase + (tileIndex * 16) + fineY
                val patternHighAddr = patternTableBase + (tileIndex * 16) + fineY + 8
                val patternLow = ppuInternalMemory[patternLowAddr]
                val patternHigh = ppuInternalMemory[patternHighAddr]

                if (tileNum == 0) {
                    patternShiftLow = patternLow.toUnsignedInt() shl 8
                    patternShiftHigh = patternHigh.toUnsignedInt() shl 8
                    paletteShiftLow = if ((paletteData and 0x01) != 0) 0xFF00 else 0x00
                    paletteShiftHigh = if ((paletteData and 0x02) != 0) 0xFF00 else 0x00
                } else {
                    patternShiftLow = patternShiftLow or patternLow.toUnsignedInt()
                    patternShiftHigh = patternShiftHigh or patternHigh.toUnsignedInt()
                    paletteShiftLow = paletteShiftLow or (if ((paletteData and 0x01) != 0) 0xFF else 0x00)
                    paletteShiftHigh = paletteShiftHigh or (if ((paletteData and 0x02) != 0) 0xFF else 0x00)
                    paletteLatch = paletteData
                }

                vRamAddress.incrementHorizontalPosition()
            }
        }
    }

    private fun fetchData() {
        when (cycle % 8) {
            0 -> with (memory.ppuAddressedMemory){
                val ntAddr = 0x2000 or (vRamAddress.asAddress() and 0x0FFF)
                lastNametableByte = ppuInternalMemory[ntAddr]
            }
            2 -> with(memory.ppuAddressedMemory){
                val v = vRamAddress.asAddress()
                val attributeAddr = 0x23C0 or (v and 0x0C00) or ((v shr 4) and 0x38) or ((v shr 2) and 0x07)
                val attributeByte = ppuInternalMemory[attributeAddr].toUnsignedInt()

                val shift = ((v shr 4) and 4) or (v and 2)
                paletteLatch = ((attributeByte shr shift) and 0x03)

            }
            4 -> with(memory.ppuAddressedMemory) {
                val patternTableBase = controller.backgroundPatternTableAddress()
                val tileIndex = lastNametableByte.toUnsignedInt()
                val fineY = vRamAddress.fineYScroll
                val address = patternTableBase + (tileIndex * 16) + fineY
                patternLatchLow = ppuInternalMemory[address]
            }
            6 -> with(memory.ppuAddressedMemory) {
                val patternTableBase = controller.backgroundPatternTableAddress()
                val tileIndex = lastNametableByte.toUnsignedInt()
                val fineY = vRamAddress.fineYScroll
                val address = patternTableBase + (tileIndex * 16) + fineY + 8
                patternLatchHigh = ppuInternalMemory[address]
            }
        }

        if (cycle % 8 == 6 && cycle in 0..255) {
            with(memory.ppuAddressedMemory) {
                vRamAddress.incrementHorizontalPosition()
            }
        }


    }

    private fun renderPixel() {
        val x = cycle - 1

        val fineX = memory.ppuAddressedMemory.fineXScroll
        val shiftAmount = 15 - fineX

        val patternBit0 = (patternShiftLow shr shiftAmount) and 1
        val patternBit1 = (patternShiftHigh shr shiftAmount) and 1
        val pixelValue = (patternBit1 shl 1) or patternBit0

        val paletteBit0 = (paletteShiftLow shr shiftAmount) and 1
        val paletteBit1 = (paletteShiftHigh shr shiftAmount) and 1
        val paletteIndex = (paletteBit1 shl 1) or paletteBit0

        patternShiftLow = (patternShiftLow shl 1) and 0xFFFF
        patternShiftHigh = (patternShiftHigh shl 1) and 0xFFFF
        paletteShiftLow = (paletteShiftLow shl 1) and 0xFFFF
        paletteShiftHigh = (paletteShiftHigh shl 1) and 0xFFFF

        for (i in 0 until activeSpriteCount) {
            val sprite = activeSpriteBuffer[i]
            if (sprite.xCounter > 0) {
                sprite.xCounter--
                if (sprite.xCounter == 0) {
                    sprite.isActive = true
                }
            } else {
                sprite.shiftLow = (sprite.shiftLow shl 1) and 0xFF
                sprite.shiftHigh = (sprite.shiftHigh shl 1) and 0xFF
            }
        }

        var finalPixel = 0
        var finalPalette = 0
        var usedBackground = false

        val showBg = memory.ppuAddressedMemory.mask.showBackground()
        val showBgLeft = memory.ppuAddressedMemory.mask.backgroundInLeftmost8px()
        val pixelValueVisible = if (!showBg || (x < 8 && !showBgLeft)) 0 else pixelValue

        val paletteAddr = if (pixelValueVisible == 0) {
            0x3F00
        } else {
            usedBackground = true
            0x3F00 + (paletteIndex shl 2) + pixelValueVisible
        }

        var rgbColor = resolveColor(paletteAddr)

        val showSprites = memory.ppuAddressedMemory.mask.showSprites()
        val showSpritesLeft = memory.ppuAddressedMemory.mask.spritesInLeftmost8px()
        if (showSprites) for (i in 0 until activeSpriteCount) {
            val sprite = activeSpriteBuffer[i]
            val pixelX = cycle - 1
            if (pixelX < 8 && !showSpritesLeft) continue

            if (!sprite.isActive) continue

            val spriteBit0 = (sprite.shiftLow shr 7) and 1
            val spriteBit1 = (sprite.shiftHigh shr 7) and 1
            val spritePixel = (spriteBit1 shl 1) or spriteBit0

            if (spritePixel == 0) continue

            if (sprite.index == 0 && usedBackground && pixelX < 255) {
                val mask = memory.ppuAddressedMemory.mask
                var canHit = true
                if (pixelX < 8) {
                    if (!mask.backgroundInLeftmost8px() || !mask.spritesInLeftmost8px()) {
                        canHit = false
                    }
                }
                if (canHit) {
                    memory.ppuAddressedMemory.status.register =
                        memory.ppuAddressedMemory.status.register.setBit(6)
                }
            }

            if (sprite.priority == 0 || !usedBackground) {
                finalPixel = spritePixel
                finalPalette = sprite.paletteIndex
            }

            break
        }

        if (finalPixel != 0) {
            rgbColor = resolveColor(0x3F10 + (finalPalette shl 2) + finalPixel)
        }

        frame[x, scanline] = rgbColor
    }

    fun addFrameListener(listener: FrameListener) {
        frameListeners.add(listener)
    }

    fun removeFrameListener(listener: FrameListener) {
        frameListeners.remove(listener)
    }

    fun frameJustCompleted(): Boolean {
        val result = frameCompletedThisTick
        frameCompletedThisTick = false
        return result
    }

    fun addFrameCompletionListener(listener: () -> Unit) {
        frameCompletionListeners.add(listener)
    }

    fun removeFrameCompletionListener(listener: () -> Unit) {
        frameCompletionListeners.remove(listener)
    }

    fun saveState(out: DataOutput, version: Int = SaveState.VERSION) {
        memory.ppuAddressedMemory.saveState(out, version)

        out.writeInt(cycle)
        out.writeInt(scanline)

        out.writeInt(patternShiftLow)
        out.writeInt(patternShiftHigh)
        out.writeInt(paletteShiftLow)
        out.writeInt(paletteShiftHigh)

        out.writeByte(patternLatchLow.toInt())
        out.writeByte(patternLatchHigh.toInt())
        out.writeInt(paletteLatch)

        out.writeBoolean(vBlank)
        out.writeInt(frameCount)
        out.writeByte(lastNametableByte.toInt())

        out.writeByte(spriteTileLowLatch.toInt())
        out.writeByte(spriteTileHighLatch.toInt())
        out.writeInt(spritePatternAddrLatch)

        writeActiveSprites(out, activeSpriteBuffer, activeSpriteCount)
        writeActiveSprites(out, nextScanlineSprites, nextScanlineSpriteCount)
        writeSecondaryOam(out)
    }

    fun loadState(input: DataInput, version: Int = SaveState.VERSION) {
        memory.ppuAddressedMemory.loadState(input, version)

        cycle = input.readInt()
        scanline = input.readInt()

        patternShiftLow = input.readInt()
        patternShiftHigh = input.readInt()
        paletteShiftLow = input.readInt()
        paletteShiftHigh = input.readInt()

        patternLatchLow = input.readByte()
        patternLatchHigh = input.readByte()
        paletteLatch = input.readInt()

        vBlank = input.readBoolean()
        frameCount = input.readInt()
        lastNametableByte = input.readByte()

        spriteTileLowLatch = input.readByte()
        spriteTileHighLatch = input.readByte()
        spritePatternAddrLatch = input.readInt()

        activeSpriteCount = readActiveSprites(input, activeSpriteBuffer)
        nextScanlineSpriteCount = readActiveSprites(input, nextScanlineSprites)
        secondaryOamCount = readSpriteCount(input)
        for (i in 0 until secondaryOamCount) {
            val entry = secondaryOam[i]
            readSpriteData(input, entry)
            entry.tileY = input.readInt()
        }
    }

    private fun writeActiveSprites(out: DataOutput, slots: Array<SpriteSlot>, count: Int) {
        out.writeInt(count)
        for (i in 0 until count) {
            val s = slots[i]
            writeSpriteData(out, s)
            out.writeByte(s.tileDataLow.toInt())
            out.writeByte(s.tileDataHigh.toInt())
            out.writeInt(s.shiftLow)
            out.writeInt(s.shiftHigh)
            out.writeInt(s.xCounter)
            out.writeBoolean(s.isActive)
        }
    }

    private fun readActiveSprites(input: DataInput, slots: Array<SpriteSlot>): Int {
        val count = readSpriteCount(input)
        for (i in 0 until count) {
            val s = slots[i]
            readSpriteData(input, s)
            s.tileDataLow = input.readByte()
            s.tileDataHigh = input.readByte()
            s.shiftLow = input.readInt()
            s.shiftHigh = input.readInt()
            s.xCounter = input.readInt()
            s.isActive = input.readBoolean()
        }
        return count
    }

    private fun writeSecondaryOam(out: DataOutput) {
        out.writeInt(secondaryOamCount)
        for (i in 0 until secondaryOamCount) {
            val e = secondaryOam[i]
            writeSpriteData(out, e)
            out.writeInt(e.tileY)
        }
    }

    private fun readSpriteCount(input: DataInput): Int {
        val count = input.readInt()
        if (count !in 0..8) {
            throw SaveState.IncompatibleSaveStateException("Invalid PPU sprite count $count (expected 0..8)")
        }
        return count
    }

    private fun writeSpriteData(out: DataOutput, s: SpriteSlot) {
        out.writeInt(s.index)
        out.writeInt(s.y)
        out.writeByte(s.tileIndex.toInt())
        out.writeByte(s.attributes.toInt())
        out.writeInt(s.x)
    }

    private fun readSpriteData(input: DataInput, s: SpriteSlot) {
        s.index = input.readInt()
        s.y = input.readInt()
        s.tileIndex = input.readByte()
        s.attributes = input.readByte()
        s.x = input.readInt()
    }
}


class ObjectAttributeMemory {
    internal var version = 0
        private set


    private val memory = ByteArray(0x100)





    operator fun get(addr: Int): Byte = memory[addr and 0xFF]
    operator fun set(addr: Int, value: Byte) {
        val index = addr and 0xFF
        version++
        memory[index] = if ((index and 0x03) == 2) {
            (value.toUnsignedInt() and 0xE3).toSignedByte()
        } else value
    }

    fun getSprite(index: Int): SpriteData {
        val base = (index and 0x3F) * 4
        return SpriteData(
            index = index,
            y = memory[base].toUnsignedInt(),
            tileIndex = memory[base + 1],
            attributes = memory[base + 2],
            x = memory[base + 3].toUnsignedInt()
        )
    }

    fun saveState(out: DataOutput) { out.write(memory) }
    fun loadState(input: DataInput) {
        input.readFully(memory)
        version++
        for (i in 2 until memory.size step 4) {
            memory[i] = (memory[i].toUnsignedInt() and 0xE3).toSignedByte()
        }
    }
}

data class SpriteData(
    val index: Int,
    val y: Int,
    val tileIndex: Byte,
    val attributes: Byte,
    val x: Int
) {
    val paletteIndex: Int get() = (attributes.toUnsignedInt() and 0x03)
    val priority: Int get() = (attributes.toUnsignedInt() shr 5) and 0x01
    val horizontalFlip: Boolean get() = (attributes.toUnsignedInt() shr 6) and 0x01 != 0
    val verticalFlip: Boolean get() = (attributes.toUnsignedInt() shr 7) and 0x01 != 0
}
