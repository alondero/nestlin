package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.StallSource
import com.github.alondero.nestlin.cheat.CheatEngine
import com.github.alondero.nestlin.gamepak.GamePak
import com.github.alondero.nestlin.gamepak.Mapper
import com.github.alondero.nestlin.input.FourScoreDevice
import com.github.alondero.nestlin.input.InputDevice
import com.github.alondero.nestlin.input.NoDevice
import com.github.alondero.nestlin.input.StandardGamepad
import com.github.alondero.nestlin.ppu.PpuAddressedMemory
import com.github.alondero.nestlin.ppu.PpuInternalMemory
import com.github.alondero.nestlin.apu.DmaPort
import java.io.DataInput
import java.io.DataOutput

class Memory : DmaPort {
    class InputConfiguration internal constructor(
        internal val port1Device: InputDevice,
        internal val port2Device: InputDevice,
    )

    enum class CpuBusOperation { READ, WRITE }

    data class CpuBusAccess(
        val operation: CpuBusOperation,
        val address: Int,
        val value: Byte,
    )

    var cpuBusObserver: ((CpuBusAccess) -> Unit)? = null

    internal val internalRam = ByteArray(0x800)
    internal val cheatEngine = CheatEngine()
    val ppuAddressedMemory = PpuAddressedMemory()

    val controller1 = Controller()
    val controller2 = Controller()
    val controller3 = Controller()
    val controller4 = Controller()

    internal val fourScorePort1 = FourScoreDevice(controller1, controller3, signatureBit = 19)
    internal val fourScorePort2 = FourScoreDevice(controller2, controller4, signatureBit = 18)

    @Volatile
    var port1: InputDevice = StandardGamepad(controller1)
        private set

    @Volatile
    var port2: InputDevice = StandardGamepad(controller2)
        private set

    @Volatile
    private var zapperTrigger: () -> Boolean = { false }
    @Volatile
    private var zapperLight: () -> Boolean = { false }

    @Volatile
    private var zapperLightSnapshot: () -> Boolean = { false }

    private data class ZapperInputOverride(
        val trigger: () -> Boolean,
        val light: () -> Boolean,
        val lightSnapshot: () -> Boolean,
    )

    @Volatile
    private var zapperInputOverride: ZapperInputOverride? = null

    fun setZapperProviders(
        trigger: () -> Boolean,
        light: () -> Boolean,
        lightSnapshot: () -> Boolean = { false },
    ) {
        zapperTrigger = trigger
        zapperLight = light
        zapperLightSnapshot = lightSnapshot
    }

    fun setZapperInputOverride(
        trigger: () -> Boolean,
        light: () -> Boolean,
        lightSnapshot: () -> Boolean,
    ) {
        zapperInputOverride = ZapperInputOverride(trigger, light, lightSnapshot)
    }

    fun clearZapperInputOverride() {
        zapperInputOverride = null
    }

    fun useFourScore() {
        port1 = fourScorePort1
        port2 = fourScorePort2
    }

    fun usesFourScore(): Boolean = port1 === fourScorePort1 && port2 === fourScorePort2

    fun useStandardGamepad(index: Int) = setPortType(index, InputDevice.DeviceType.STANDARD_GAMEPAD)

    fun useZapper(index: Int) = setPortType(index, InputDevice.DeviceType.ZAPPER)

    fun useNoDevice(index: Int) = setPortType(index, InputDevice.DeviceType.NONE)

    fun snapshotInputConfiguration(): InputConfiguration = InputConfiguration(port1, port2)

    fun restoreInputConfiguration(configuration: InputConfiguration) {
        port1 = configuration.port1Device
        port2 = configuration.port2Device
        clearZapperInputOverride()
    }

    fun portType(index: Int): InputDevice.DeviceType = when (index) {
        0 -> portDeviceType(port1)
        1 -> portDeviceType(port2)
        else -> throw IllegalArgumentException("Port index must be 0 or 1, got $index")
    }

    private fun portDeviceType(device: InputDevice): InputDevice.DeviceType = when (device) {
        is StandardGamepad -> InputDevice.DeviceType.STANDARD_GAMEPAD
        is com.github.alondero.nestlin.input.Zapper -> InputDevice.DeviceType.ZAPPER
        is FourScoreDevice -> InputDevice.DeviceType.FOURSCORE
        else -> InputDevice.DeviceType.NONE
    }

    fun setPortType(index: Int, type: InputDevice.DeviceType) {
        if (type == InputDevice.DeviceType.FOURSCORE) {
            useFourScore()
            return
        }
        val newDevice: InputDevice = when (type) {
            InputDevice.DeviceType.STANDARD_GAMEPAD -> when (index) {
                0 -> StandardGamepad(controller1)
                1 -> StandardGamepad(controller2)
                else -> throw IllegalArgumentException("Port index must be 0 or 1, got $index")
            }
            InputDevice.DeviceType.ZAPPER -> com.github.alondero.nestlin.input.Zapper(
                triggerProvider = { zapperInputOverride?.trigger?.invoke() ?: zapperTrigger() },
                lightSensor = { zapperInputOverride?.light?.invoke() ?: zapperLight() },
                lightSnapshot = { zapperInputOverride?.lightSnapshot?.invoke() ?: zapperLightSnapshot() },
                isPort2 = index == 1,
            )
            InputDevice.DeviceType.NONE -> NoDevice()
            InputDevice.DeviceType.FOURSCORE -> error("unreachable")
        }
        when (index) {
            0 -> port1 = newDevice
            1 -> port2 = newDevice
            else -> throw IllegalArgumentException("Port index must be 0 or 1, got $index")
        }
    }

    lateinit var apu: Apu
        private set

    var stallSource: StallSource? = null

    var mapper: Mapper? = null

    var dataBus: Byte = 0

    @Volatile
    var dmaArbiter: DmaArbiter = DmaArbiter.NONE

    private var cartridgeHasBattery = false

    internal data class BatteryRamSnapshot(
        val bytes: ByteArray,
        val dirty: Boolean,
    )

    internal fun snapshotBatteryRam(): BatteryRamSnapshot? {
        if (!cartridgeHasBattery) return null
        val currentMapper = mapper ?: return null
        val ram = currentMapper.batteryBackedRam() ?: return null
        return BatteryRamSnapshot(ram.copyOf(), currentMapper.batteryDirty)
    }

    internal fun restoreBatteryRam(snapshot: BatteryRamSnapshot) {
        if (!cartridgeHasBattery) return
        val currentMapper = mapper ?: return
        val ram = currentMapper.batteryBackedRam() ?: return
        if (ram.size == snapshot.bytes.size) {
            snapshot.bytes.copyInto(ram)
        }
        currentMapper.batteryDirty = snapshot.dirty
    }

    fun readCartridge(data: GamePak) {
        val m = data.createMapper()
        cartridgeHasBattery = data.header.hasBattery
        mapper = m

        apu.clearExpansionChannels()
        m.expansionAudioChannels().forEach { apu.registerExpansionChannel(it) }

        ppuAddressedMemory.ppuInternalMemory.chrReadDelegate = PpuInternalMemory.ChrRead { addr ->
            val result = m.ppuRead(addr)
            dataBus = result
            result
        }
        ppuAddressedMemory.ppuInternalMemory.chrWriteDelegate = PpuInternalMemory.ChrWrite { addr, v -> m.ppuWrite(addr, v) }

        ppuAddressedMemory.ppuInternalMemory.nametableReadDelegate = PpuInternalMemory.NametableRead { addr ->
            m.readNametableOverride(addr)
        }
        ppuAddressedMemory.ppuInternalMemory.nametableWriteDelegate = PpuInternalMemory.NametableWrite { addr, v ->
            m.writeNametableOverride(addr, v)
        }

        ppuAddressedMemory.ppuInternalMemory.a12EdgeListener = { rising -> m.notifyA12Edge(rising) }
        ppuAddressedMemory.ppuInternalMemory.resetA12State()

        ppuAddressedMemory.ppuInternalMemory.loadChrRom(data.chrRom)

        applyMirroringFromMapper(m)
    }

    fun syncMirroringFromMapper() {
        mapper?.let { applyMirroringFromMapper(it) }
    }

    fun saveRamState(out: DataOutput) {
        out.write(internalRam)
    }

    fun loadRamState(input: DataInput) {
        input.readFully(internalRam)
    }

    private fun applyMirroringFromMapper(m: Mapper) {
        ppuAddressedMemory.ppuInternalMemory.mirroring = when (m.currentMirroring()) {
            Mapper.MirroringMode.HORIZONTAL -> com.github.alondero.nestlin.ppu.PpuInternalMemory.Mirroring.HORIZONTAL
            Mapper.MirroringMode.VERTICAL -> com.github.alondero.nestlin.ppu.PpuInternalMemory.Mirroring.VERTICAL
            Mapper.MirroringMode.ONE_SCREEN_LOWER -> com.github.alondero.nestlin.ppu.PpuInternalMemory.Mirroring.ONE_SCREEN_LOWER
            Mapper.MirroringMode.ONE_SCREEN_UPPER -> com.github.alondero.nestlin.ppu.PpuInternalMemory.Mirroring.ONE_SCREEN_UPPER
            Mapper.MirroringMode.FOUR_SCREEN -> com.github.alondero.nestlin.ppu.PpuInternalMemory.Mirroring.FOUR_SCREEN
        }
    }

    operator fun set(address: Int, value: Byte) {
        when (address) {
            in 0x0000..0x1FFF -> internalRam[address%0x800] = value
            in 0x2000..0x3FFF -> ppuAddressedMemory[address%8] = value
            0x4016 -> {
                val strobeBit = (value.toInt() and 1) != 0
                port1.writeStrobe(strobeBit)
                port2.writeStrobe(strobeBit)
            }
            0x4014 -> {
                stallSource?.startOamDma(value.toUnsignedInt())
            }
            in 0x4000..0x401F -> apu.handleRegisterWrite(address - 0x4000, value)
            in 0x4020..0xFFFF -> {
                mapper?.cpuWrite(address, value)
                mapper?.let { applyMirroringFromMapper(it) }
            }
        }
        dataBus = value
        cpuBusObserver?.invoke(CpuBusAccess(CpuBusOperation.WRITE, address and 0xFFFF, value))
    }

    override operator fun get(address: Int): Byte {
        val result = cheatEngine.apply(address, readBus(address, peek = false))
        dataBus = result
        cpuBusObserver?.invoke(CpuBusAccess(CpuBusOperation.READ, address and 0xFFFF, result))
        return result
    }

    override fun stallCpu(cycles: Int): Boolean = stallSource?.stallFor(cycles) ?: true

    private fun readBus(address: Int, peek: Boolean): Byte = when (address) {
        in 0x0000..0x1FFF -> internalRam[address % 0x800]
        in 0x2000..0x3FFF -> if (peek) ppuAddressedMemory.peek(address % 8) else ppuAddressedMemory[address % 8]
        0x4016 -> if (peek) port1.peek() else port1.read()
        0x4017 -> if (peek) port2.peek() else port2.read()
        in 0x4000..0x401F -> if (peek) apu.peekRegisterRead(address - 0x4000) else apu.handleRegisterRead(address - 0x4000)
        in 0x4020..0xFFFF -> {
            if (peek) mapper?.cpuPeek(address) ?: 0 else {
                mapper?.dataBus = dataBus
                mapper?.cpuRead(address) ?: 0
            }
        }
        else -> 0
    }

    fun peek(address: Int): Byte = readBus(address, peek = true)

    fun poke(address: Int, value: Byte) {
        if (address == 0x4014 || address == 0x4016) return
        this[address] = value
    }

    operator fun get(address1: Int, address2: Int): Short {
        val addr1 = this[address1].toUnsignedInt()
        val addr2 = this[address2].toUnsignedInt() shl 8

        return (addr2 + addr1).toSignedShort()
    }

    fun clear() {
        internalRam.fill(0xFF.toSignedByte())
        ppuAddressedMemory.reset()
    }

    fun resetVector() = this[0xFFFC, 0xFFFD]

    companion object {
        fun createWithApu(): Pair<Memory, Apu> {
            val memory = Memory()
            val apu = Apu(memory)
            memory.apu = apu
            return memory to apu
        }
    }
}
