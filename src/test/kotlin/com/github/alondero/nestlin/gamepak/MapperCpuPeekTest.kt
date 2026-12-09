package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.testutil.testGamePak
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class MapperCpuPeekTest {

    @Test
    fun `default cpuPeek returns the same value as cpuRead`() {
        val mapper = testGamePak { mapper = 0; prgKb = 32; chrKb = 8 }.createMapper()

        for (addr in 0x8000..0xFFFF step 0x111) {
            assertThat(mapper.cpuPeek(addr), equalTo(mapper.cpuRead(addr)))
        }
    }
}
