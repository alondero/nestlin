package com.github.alondero.nestlin.input

import com.github.alondero.nestlin.movie.PendingInputBuffer

sealed interface InputSource {
    fun snapshot(): Int

    data object None : InputSource {
        override fun snapshot(): Int = 0
    }

    class Live(private val provider: () -> Int) : InputSource {
        override fun snapshot(): Int = provider()
    }

    class FromPendingBuffer(private val buffer: PendingInputBuffer) : InputSource {
        override fun snapshot(): Int = buffer.value
    }

    class FixedBitmap(private val provider: () -> Int) : InputSource {
        override fun snapshot(): Int = provider()
    }

    class Composite(private val sources: List<InputSource>) : InputSource {
        override fun snapshot(): Int = sources.fold(0) { acc, src -> acc or src.snapshot() }
    }
}
