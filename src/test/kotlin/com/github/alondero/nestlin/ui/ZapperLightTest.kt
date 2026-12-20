package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.ppu.Frame
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class ZapperLightTest {

    @Test
    fun `frame snapshot detects light only at the aimed pixel`() {
        val frame = Frame()
        frame[3, 2] = 0xFFFFFF

        assertThat(zapperLightDetected(frame, (3 shl 8) or 2), equalTo(true))
        assertThat(zapperLightDetected(frame, (4 shl 8) or 2), equalTo(false))
        assertThat(zapperLightDetected(frame, (3 shl 8) or 3), equalTo(false))
    }

    @Test
    fun `frame snapshot is dark when the zapper is not aimed at the screen`() {
        val frame = Frame()
        frame[3, 2] = 0xFFFFFF

        assertThat(zapperLightDetected(frame, -1), equalTo(false))
    }

    @Test
    fun `light snapshot is ignored when the aim moved after capture`() {
        val state = packZapperLightSnapshot(aim = (3 shl 8) or 2, detected = true)

        assertThat(zapperSnapshotLight(state, (3 shl 8) or 2), equalTo(true))
        assertThat(zapperSnapshotLight(state, (4 shl 8) or 2), equalTo(false))
        assertThat(zapperSnapshotLight(state, -1), equalTo(false))
    }
}
