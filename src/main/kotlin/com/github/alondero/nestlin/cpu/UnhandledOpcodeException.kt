package com.github.alondero.nestlin.cpu

class UnhandledOpcodeException(opcodeVal: Int) :
    Throwable("Opcode ${"%02X".format(opcodeVal)} not implemented")
