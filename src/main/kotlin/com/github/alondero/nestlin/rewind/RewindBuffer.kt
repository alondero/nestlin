package com.github.alondero.nestlin.rewind

import java.io.ByteArrayOutputStream
import java.io.OutputStream

class RewindBuffer(val capacity: Int) {

    init {
        require(capacity > 0) { "Rewind buffer capacity must be positive, was $capacity" }
    }

    internal class Snapshot(exactBytes: ByteArray = ByteArray(0)) {
        internal var bytes: ByteArray = exactBytes
        internal var length: Int = exactBytes.size
        private var writePosition = exactBytes.size

        internal val output: OutputStream = object : OutputStream() {
            override fun write(b: Int) {
                ensureCapacity(writePosition + 1)
                bytes[writePosition] = b.toByte()
                writePosition++
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (off < 0 || len < 0 || len > b.size - off) throw IndexOutOfBoundsException()
                if (len == 0) return
                ensureCapacity(writePosition + len)
                System.arraycopy(b, off, bytes, writePosition, len)
                writePosition += len
            }
        }

        internal fun replaceWithExact(exactBytes: ByteArray) {
            bytes = exactBytes
            length = exactBytes.size
            writePosition = exactBytes.size
        }

        internal fun prepareForWrite() {
            writePosition = 0
        }

        internal fun finishWrite() {
            length = writePosition
        }

        private fun ensureCapacity(required: Int) {
            if (required <= bytes.size) return
            val grown = ByteArray(maxOf(required, bytes.size + bytes.size / 2, 256))
            bytes.copyInto(grown, destinationOffset = 0, startIndex = 0, endIndex = writePosition)
            bytes = grown
        }
    }

    private val entries = ArrayDeque<Snapshot>()
    private val inactiveSlots = ArrayDeque<Snapshot>()
    private var writeSlot = Snapshot()
    private val captureScratch = ByteArrayOutputStream(INITIAL_SNAPSHOT_CAPACITY)

    val size: Int
        @Synchronized get() = entries.size

    val canRewind: Boolean
        @Synchronized get() = entries.size > 1

    @Synchronized
    fun capture(state: ByteArray) {
        if (entries.size >= capacity) entries.removeFirst()
        entries.addLast(Snapshot(state.copyOf()))
    }

    @Synchronized
    internal fun captureSerialized(write: (OutputStream) -> Unit) {
        val slot = writeSlot
        if (slot.bytes.isEmpty()) {
            captureScratch.reset()
            write(captureScratch)
            slot.replaceWithExact(captureScratch.toByteArray())
        } else {
            slot.prepareForWrite()
            write(slot.output)
            slot.finishWrite()
        }

        val evicted = if (entries.size >= capacity) entries.removeFirst() else null
        entries.addLast(slot)
        writeSlot = evicted ?: inactiveSlots.removeLastOrNull() ?: Snapshot()
    }

    @Synchronized
    fun rewind(steps: Int = 1): ByteArray? {
        val snapshot = rewindSnapshot(steps) ?: return null
        return snapshot.bytes.copyOf(snapshot.length)
    }

    @Synchronized
    internal fun rewindSnapshot(steps: Int = 1): Snapshot? {
        repeat(steps) {
            if (entries.size > 1) inactiveSlots.addLast(entries.removeLast())
        }
        return entries.lastOrNull()
    }

    @Synchronized
    fun clear() {
        entries.clear()
        inactiveSlots.clear()
        writeSlot = Snapshot()
    }

    private companion object {
        private const val INITIAL_SNAPSHOT_CAPACITY = 16 * 1024
    }
}
