package com.github.alondero.nestlin


fun Int.toSignedByte(): Byte = toUByte().toByte()

fun Byte.toUnsignedInt(): Int = toUByte().toInt()

fun Int.toSignedShort(): Short = toUShort().toShort()

fun Short.toUnsignedInt(): Int = toUShort().toInt()

fun Short.toHexString() = "%04X".format(toUnsignedInt()).uppercase()
fun Byte.toHexString() = "%02X".format(toUnsignedInt()).uppercase()
fun Int.toHexString() = "%02X".format(this).uppercase()

fun Byte.isBitSet(i: Int): Boolean = toUInt() and (1u shl i) != 0u
fun Int.isBitSet(i: Int): Boolean = this and (1 shl i) != 0

fun Byte.setBit(i: Int): Byte = (toUInt() or (1u shl i)).toInt().toSignedByte()
fun Byte.clearBit(i: Int): Byte = (toUInt() and (1u shl i).inv()).toInt().toSignedByte()
fun Byte.toggleBit(i: Int): Byte = (toUInt() xor (1u shl i)).toInt().toSignedByte()
fun Byte.letBit(i: Int, on: Boolean): Byte = if (on) setBit(i) else clearBit(i)

fun Byte.shiftRight(): Byte = ((toInt() shr 1) and 0x7F).toSignedByte()
