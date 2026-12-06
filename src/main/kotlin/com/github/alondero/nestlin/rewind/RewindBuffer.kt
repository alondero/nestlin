package com.github.alondero.nestlin.rewind

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * A bounded ring buffer of emulator savestate snapshots backing the hold-Backspace
 * rewind feature (issue #52).
 *
 * Each entry is an opaque savestate blob (`SaveState.save` output). One snapshot is
 * captured per emulated frame; at 60 fps a 10-second window is 600 entries of ~10 KB,
 * roughly 6 MB. When the buffer is full, the OLDEST snapshot is dropped to make room —
 * standard ring behaviour, so the window always covers "the last N frames".
 *
 * Snapshot backing arrays are owned by this buffer. A backing array is reused only after
 * its snapshot has left the active timeline, so every retained snapshot remains stable
 * for as long as it is reachable through the buffer. The production capture path writes
 * into a detached write slot and rotates evicted or scrubbed-out slots back into that
 * write slot; only a snapshot's valid prefix is exposed for restore.
 *
 * ### Rewind semantics
 *
 * The newest snapshot sits at the *head* of the timeline. [rewind] walks the playhead
 * backward by removing the newest snapshot(s) and returning the one now at the head — the
 * caller loads that snapshot to move the machine into the past. The single oldest snapshot
 * is a floor: [rewind] never removes it, so a user who holds Backspace past the start of
 * the buffer simply parks on the oldest available state rather than running off the end.
 *
 * Capturing again after a rewind appends onto the (now shorter) timeline, which is exactly
 * the "rewrote history" behaviour you want: frames the user scrubbed past are gone.
 *
 * ### Threading
 *
 * [capture] and [rewind] run on the emulation thread; [clear] runs on the JavaFX thread but
 * only while the emulation thread is stopped (Load Game / Hard Reset go through
 * `stopEmulation()` first). All methods are nonetheless `@Synchronized` so the structure is
 * self-contained and safe even if a future caller relaxes that ordering.
 */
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

    /** Number of snapshots currently retained. */
    val size: Int
        @Synchronized get() = entries.size

    /** True when at least two snapshots remain, i.e. [rewind] can still move further back. */
    val canRewind: Boolean
        @Synchronized get() = entries.size > 1

    /** Append [state] as the newest snapshot, evicting the oldest if at [capacity]. */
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

    /**
     * Move the playhead back by up to [steps] snapshots and return the snapshot now at the
     * head of the timeline (the most-recent survivor). Removes up to [steps] of the newest
     * snapshots but never drops below the single oldest snapshot (the rewind floor).
     *
     * Returns `null` only when the buffer is empty.
     */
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

    /** Drop every snapshot. Called when the ROM identity changes (Load Game / Hard Reset). */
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
