package com.github.alondero.nestlin.gamepak

import com.github.alondero.nestlin.readEnum

class BandaiEeprom(val sizeBytes: Int = 256) {

    val memory = ByteArray(sizeBytes) { 0xFF.toByte() }

    private var scl = false
    private var sda = false

    private var sdaOut = true

    private enum class State {
        IDLE,
        ADDRESS,
        ACK_AFTER_ADDR,
        WORD_ADDR,
        ACK_AFTER_WORD,
        DATA_TX,
        ACK_AFTER_TX,
        DATA_RX,
        ACK_AFTER_RX
    }
    private var state = State.IDLE

    private var shiftReg = 0
    private var bitCount = 0
    private var wordAddress = 0
    private var readMode = false

    private var ackPhase = 0

    fun write(value: Int) {
        val newScl = (value and 0x20) != 0
        val newSda = (value and 0x40) != 0

        if (scl && newScl && sda && !newSda) {
            state = State.ADDRESS
            bitCount = 0
            shiftReg = 0
            ackPhase = 0
        }
        else if (scl && newScl && !sda && newSda) {
            state = State.IDLE
            ackPhase = 0
        }
        else if (!scl && newScl) {
            when (state) {
                State.ADDRESS -> {
                    shiftReg = ((shiftReg shl 1) and 0xFF) or (if (newSda) 1 else 0)
                    bitCount++
                    if (bitCount == 8) {
                        val addr = (shiftReg ushr 1) and 0x7F
                        readMode = (shiftReg and 0x01) != 0
                        state = if (addr == 0x50) {
                            State.ACK_AFTER_ADDR
                        } else {
                            State.IDLE
                        }
                        ackPhase = 0
                    }
                }
                State.WORD_ADDR -> {
                    shiftReg = ((shiftReg shl 1) and 0xFF) or (if (newSda) 1 else 0)
                    bitCount++
                    if (bitCount == 8) {
                        wordAddress = shiftReg and 0xFF
                        state = State.ACK_AFTER_WORD
                        ackPhase = 0
                    }
                }
                State.DATA_TX -> {
                    shiftReg = ((shiftReg shl 1) and 0xFF) or (if (newSda) 1 else 0)
                    bitCount++
                    if (bitCount == 8) {
                        memory[wordAddress % sizeBytes] = shiftReg.toByte()
                        wordAddress = (wordAddress + 1) and 0xFF
                        state = State.ACK_AFTER_TX
                        ackPhase = 0
                    }
                }
                State.DATA_RX -> {
                    bitCount++
                    if (bitCount == 8) {
                        wordAddress = (wordAddress + 1) and 0xFF
                        state = State.ACK_AFTER_RX
                        ackPhase = 0
                    }
                }
                State.ACK_AFTER_ADDR, State.ACK_AFTER_WORD,
                State.ACK_AFTER_TX, State.ACK_AFTER_RX -> {
                }
                State.IDLE -> {  }
            }
        }
        else if (scl && !newScl) {
            when (state) {
                State.ACK_AFTER_ADDR -> {
                    if (ackPhase == 0) {
                        sdaOut = false
                        ackPhase = 1
                    } else {
                        state = if (readMode) State.DATA_RX else State.WORD_ADDR
                        bitCount = 0
                        shiftReg = 0
                        ackPhase = 0
                        if (readMode) {
                            val byte = memory[wordAddress % sizeBytes].toInt() and 0xFF
                            sdaOut = (byte and 0x80) != 0
                        } else {
                            sdaOut = true
                        }
                    }
                }
                State.ACK_AFTER_WORD -> {
                    if (ackPhase == 0) {
                        sdaOut = false
                        ackPhase = 1
                    } else {
                        sdaOut = true
                        state = State.DATA_TX
                        bitCount = 0
                        shiftReg = 0
                        ackPhase = 0
                    }
                }
                State.ACK_AFTER_TX -> {
                    if (ackPhase == 0) {
                        sdaOut = false
                        ackPhase = 1
                    } else {
                        sdaOut = true
                        state = State.DATA_TX
                        bitCount = 0
                        shiftReg = 0
                        ackPhase = 0
                    }
                }
                State.DATA_RX -> {
                    val byte = memory[wordAddress % sizeBytes].toInt() and 0xFF
                    sdaOut = (byte and (0x80 ushr bitCount)) != 0
                }
                State.ACK_AFTER_RX -> {
                    if (ackPhase == 0) {
                        sdaOut = true
                        ackPhase = 1
                    } else {
                        sdaOut = true
                        state = State.IDLE
                        ackPhase = 0
                    }
                }
                else -> {  }
            }
        }

        scl = newScl
        sda = newSda
    }

    fun read(): Int {
        var v = 0
        if (scl) v = v or 0x20
        if (sdaOut) v = v or 0x40
        return v
    }

    fun saveState(out: java.io.DataOutput) {
        out.writeInt(if (scl) 1 else 0)
        out.writeInt(if (sda) 1 else 0)
        out.writeInt(if (sdaOut) 1 else 0)
        out.writeInt(state.ordinal)
        out.writeInt(shiftReg)
        out.writeInt(bitCount)
        out.writeInt(wordAddress)
        out.writeInt(if (readMode) 1 else 0)
        out.writeInt(ackPhase)
        out.write(memory)
    }

    fun loadState(input: java.io.DataInput) {
        scl = input.readInt() != 0
        sda = input.readInt() != 0
        sdaOut = input.readInt() != 0
        state = input.readEnum<State>()
        shiftReg = input.readInt()
        bitCount = input.readInt()
        wordAddress = input.readInt()
        readMode = input.readInt() != 0
        ackPhase = input.readInt()
        input.readFully(memory)
    }
}
