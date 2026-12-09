package com.github.alondero.nestlin.rewind

class RewindBuffer(val capacity: Int) {

    init {
        require(capacity > 0) { "Rewind buffer capacity must be positive, was $capacity" }
    }

    private val entries = ArrayDeque<ByteArray>()

    val size: Int
        @Synchronized get() = entries.size

    val canRewind: Boolean
        @Synchronized get() = entries.size > 1

    @Synchronized
    fun capture(state: ByteArray) {
        if (entries.size >= capacity) entries.removeFirst()
        entries.addLast(state)
    }

    @Synchronized
    fun rewind(steps: Int = 1): ByteArray? {
        repeat(steps) {
            if (entries.size > 1) entries.removeLast()
        }
        return entries.lastOrNull()
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
