package com.github.alondero.nestlin.session

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.nio.file.Files
import java.nio.file.Path

object RomArchiveReader {

    fun readPlain(romPath: Path): ByteArray {
        require(romPath.toString().lowercase().endsWith(".nes")) {
            "readPlain requires a .nes path, got '$romPath'"
        }
        val bytes = Files.readAllBytes(romPath)
        if (bytes.size < 16) {
            throw RomArchiveException(
                "ROM file is too small to be a valid iNES image: ${romPath.fileName} (${bytes.size} bytes)"
            )
        }
        validateNesMagic(bytes, romPath.fileName.toString())
        return bytes
    }

    fun listNesEntries(archivePath: Path): List<String> {
        require(archivePath.toString().lowercase().endsWith(".7z")) {
            "listNesEntries requires a .7z path, got '$archivePath'"
        }
        val entries = mutableListOf<String>()
        SevenZFile(archivePath.toFile()).use { sz ->
            var entry = sz.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name != null && name.lowercase().endsWith(".nes") && !entry.isDirectory) {
                    entries += name
                }
                entry = sz.nextEntry
            }
        }
        return entries
    }

    fun readArchiveEntry(archivePath: Path, entryName: String? = null): ArchiveReadResult {
        require(archivePath.toString().lowercase().endsWith(".7z")) {
            "readArchiveEntry requires a .7z path, got '$archivePath'"
        }
        val entries = listNesEntries(archivePath)
        if (entries.isEmpty()) {
            throw RomArchiveException(
                "No NES entries found in archive: ${archivePath.fileName}"
            )
        }
        val chosen = if (entryName != null) {
            entries.firstOrNull { it == entryName || it.endsWith("/$entryName") }
                ?: throw RomArchiveException(
                    "Requested entry '$entryName' not found in archive '${archivePath.fileName}'. " +
                        "Available NES entries: ${entries.joinToString(", ")}"
                )
        } else if (entries.size == 1) {
            entries.first()
        } else {
            throw RomArchiveException(
                "Archive '${archivePath.fileName}' contains ${entries.size} NES entries " +
                    "(${entries.joinToString(", ")}). Specify which entry to load."
            )
        }
        val bytes = SevenZFile(archivePath.toFile()).use { sz ->
            var entry = sz.nextEntry
            var found: ByteArray? = null
            while (entry != null) {
                if (entry.name == chosen || entry.name?.endsWith("/$chosen") == true) {
                    val buf = ByteArray(entry.size.toInt())
                    val read = sz.read(buf)
                    found = if (read == buf.size) buf else buf.copyOf(read)
                    break
                }
                entry = sz.nextEntry
            }
            found ?: throw RomArchiveException(
                "Failed to extract entry '$chosen' from archive '${archivePath.fileName}'"
            )
        }
        validateNesMagic(bytes, chosen)
        return ArchiveReadResult(bytes = bytes, entryName = chosen)
    }

    private fun validateNesMagic(bytes: ByteArray, label: String) {
        if (bytes.size < 16) {
            throw RomArchiveException(
                "ROM '$label' is too small to be a valid iNES image (${bytes.size} bytes)"
            )
        }
        if (bytes[0] != 'N'.code.toByte() ||
            bytes[1] != 'E'.code.toByte() ||
            bytes[2] != 'S'.code.toByte() ||
            bytes[3] != 0x1A.toByte()
        ) {
            throw RomArchiveException(
                "ROM '$label' is missing the NES magic (expected 'NES' + 0x1A)"
            )
        }
    }

    data class ArchiveReadResult(val bytes: ByteArray, val entryName: String) {
        init {
            require(bytes.isNotEmpty()) { "ArchiveReadResult bytes must not be empty" }
            require(entryName.isNotEmpty()) { "ArchiveReadResult entryName must not be empty" }
        }
    }
}

class RomArchiveException(message: String) : RuntimeException(message)
