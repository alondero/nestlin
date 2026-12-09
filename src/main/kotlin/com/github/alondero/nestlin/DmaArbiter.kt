package com.github.alondero.nestlin

interface DmaArbiter {
    val dmcReadInProgress: Boolean

    companion object {
        val NONE: DmaArbiter = object : DmaArbiter {
            override val dmcReadInProgress: Boolean = false
        }
    }
}
