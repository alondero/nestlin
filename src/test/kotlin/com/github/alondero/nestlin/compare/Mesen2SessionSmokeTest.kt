package com.github.alondero.nestlin.compare

import com.github.alondero.nestlin.testutil.TestRoms
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("mesen")
@RequiresMesen2
class Mesen2SessionSmokeTest {

    @Test
    fun sessionReusesOneProcessForTwoCapturesOnSameRom() {
        val rom = TestRoms.nestestPath()

        val first = Mesen2Session.forRom(rom).runToAndCaptureState(60)
        println("[session] nestest frame 60 PC=0x${first.cpu.pc.toString(16).uppercase()} " +
            "frameCount=${first.ppu.frameCount}")

        val second = Mesen2Session.forRom(rom).runToAndCaptureState(120)
        println("[session] nestest frame 120 PC=0x${second.cpu.pc.toString(16).uppercase()} " +
            "frameCount=${second.ppu.frameCount}")

        check(first.cpu.pc != 0) { "frame 60 PC should be non-zero" }
        check(first.ppu.frameCount > 0) { "frame 60 frameCount should be > 0" }
        check(second.cpu.pc != 0) { "frame 120 PC should be non-zero" }
        check(second.ppu.frameCount > first.ppu.frameCount) {
            "frame 120 frameCount (${second.ppu.frameCount}) should exceed frame 60 " +
                "(${first.ppu.frameCount}) — emulator ran backwards or RESET semantics broke"
        }
    }

    @Test
    fun forRomReplacesADeadInstance() {
        val rom = TestRoms.nestestPath()

        val dead = Mesen2Session.forRom(rom)
        dead.close(force = true)
        check(!dead.isAlive()) { "instance should be dead after force close" }

        val fresh = Mesen2Session.forRom(rom)
        check(fresh !== dead) { "forRom handed back the dead instance instead of re-booting" }
        check(fresh.isAlive()) { "re-booted instance should be alive" }

        val state = fresh.runToAndCaptureState(60)
        check(state.cpu.pc != 0) { "re-booted instance produced an all-zero snapshot" }
    }
}
