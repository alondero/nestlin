package com.github.alondero.nestlin

import com.github.alondero.nestlin.gamepak.Mapper
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object SaveRam {

    fun load(path: Path, mapper: Mapper) {
        val ram = mapper.batteryBackedRam() ?: return
        if (!Files.exists(path)) return
        val bytes = Files.readAllBytes(path)
        if (bytes.size != ram.size) {
            System.err.println("[SRAM] Skipping load: $path size ${bytes.size} != expected ${ram.size}")
            return
        }
        synchronized(ram) {
            System.arraycopy(bytes, 0, ram, 0, ram.size)
        }
        mapper.batteryDirty = false
    }

    fun save(path: Path, mapper: Mapper) {
        val ram = mapper.batteryBackedRam() ?: return
        val snapshot: ByteArray
        synchronized(ram) { snapshot = ram.copyOf() }
        Files.createDirectories(path.parent ?: Path.of("."))
        val tmp = path.resolveSibling("${path.fileName}.tmp")
        Files.write(tmp, snapshot)
        try {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING)
        }
        mapper.batteryDirty = false
    }
}
