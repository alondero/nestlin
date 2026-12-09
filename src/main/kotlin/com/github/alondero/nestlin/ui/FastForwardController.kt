package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.EmulatorConfig

class FastForwardController(private val config: EmulatorConfig) {

    var active: Boolean = false
        private set

    private var savedThrottling: Boolean = config.speedThrottlingEnabled

    fun engage() {
        if (active) return
        savedThrottling = config.speedThrottlingEnabled
        config.speedThrottlingEnabled = false
        active = true
    }

    fun release() {
        if (!active) return
        config.speedThrottlingEnabled = savedThrottling
        active = false
    }
}
