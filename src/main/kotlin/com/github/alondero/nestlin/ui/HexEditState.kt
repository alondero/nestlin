package com.github.alondero.nestlin.ui

class HexEditState {

    var selectedAddress: Int? = null
        private set

    var pendingNibble: Int? = null
        private set

    fun select(address: Int) {
        require(address in 0..0xFFFF) { "address must be a 16-bit CPU address, got $address" }
        selectedAddress = address
        pendingNibble = null
    }

    fun clearSelection() {
        selectedAddress = null
        pendingNibble = null
    }

    fun move(dCol: Int, dRow: Int) {
        val current = selectedAddress ?: return
        pendingNibble = null
        val target = current + dCol + dRow * 16
        if (target in 0..0xFFFF) {
            selectedAddress = target
        }
    }

    fun typeHexDigit(nibble: Int): Poke? {
        require(nibble in 0..15) { "nibble must be 0..15, got $nibble" }
        val address = selectedAddress ?: return null
        val high = pendingNibble
        return if (high == null) {
            pendingNibble = nibble
            null
        } else {
            pendingNibble = null
            Poke(address, (high shl 4) or nibble)
        }
    }

    data class Poke(val address: Int, val value: Int)
}
