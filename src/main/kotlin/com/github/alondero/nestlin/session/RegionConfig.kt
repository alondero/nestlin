package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Region

data class RegionConfig(val region: Region) {

    val targetFps: Double get() = region.refreshRateHz

    val targetFrameTimeNanos: Long get() = (1_000_000_000.0 / targetFps).toLong()

    companion object {
        val NtscDefault = RegionConfig(Region.NTSC)
    }
}
