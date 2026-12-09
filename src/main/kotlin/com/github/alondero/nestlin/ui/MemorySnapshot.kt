package com.github.alondero.nestlin.ui

import com.github.alondero.nestlin.toUnsignedInt

enum class Direction { UNCHANGED, UP, DOWN }

data class MemorySnapshot(
    val bytes: ByteArray,
    val directions: Array<Direction>,
) {
    fun directionAt(index: Int): Direction =
        if (index in directions.indices) directions[index] else Direction.UNCHANGED

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MemorySnapshot) return false
        if (!bytes.contentEquals(other.bytes)) return false
        if (!directions.contentEquals(other.directions)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + directions.contentHashCode()
        return result
    }

    companion object {
        fun diff(previous: ByteArray, current: ByteArray): MemorySnapshot {
            require(previous.size == current.size) {
                "MemorySnapshot.diff: array size mismatch " +
                    "(previous=${previous.size}, current=${current.size})"
            }
            val dirs = Array(current.size) { i ->
                val p = previous[i].toUnsignedInt()
                val c = current[i].toUnsignedInt()
                when {
                    c > p -> Direction.UP
                    c < p -> Direction.DOWN
                    else -> Direction.UNCHANGED
                }
            }
            return MemorySnapshot(current, dirs)
        }

        fun allChanged(
            bytes: ByteArray,
            direction: Direction = Direction.UP,
        ): MemorySnapshot =
            MemorySnapshot(bytes, Array(bytes.size) { direction })
    }
}
