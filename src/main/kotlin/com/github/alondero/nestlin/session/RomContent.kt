package com.github.alondero.nestlin.session

import java.nio.file.Path

class RomContent(
    val bytes: ByteArray,
    val displayName: String,
    val virtualFilename: String,
    val sourcePath: Path?,
    val archiveEntryName: String? = null,
    val hash: String? = null,
) {
    init {
        require(bytes.isNotEmpty()) { "RomContent bytes must not be empty" }
        require(displayName.isNotEmpty()) { "RomContent displayName must not be empty" }
        require(virtualFilename.isNotEmpty()) { "RomContent virtualFilename must not be empty" }
        require(virtualFilename.endsWith(".nes", ignoreCase = true)) {
            "RomContent virtualFilename must end with .nes, got '$virtualFilename'"
        }
        if (hash != null) {
            require(hash.length == 32) { "RomContent hash must be 32 hex chars, got '$hash'" }
            require(hash.all { it.isDigit() || it in 'a'..'f' }) {
                "RomContent hash must be lowercase hex, got '$hash'"
            }
        }
    }

    fun bytesCopy(): ByteArray = bytes.copyOf()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RomContent) return false
        if (displayName != other.displayName) return false
        if (virtualFilename != other.virtualFilename) return false
        if (sourcePath != other.sourcePath) return false
        if (archiveEntryName != other.archiveEntryName) return false
        if (hash != other.hash) return false
        if (!bytes.contentEquals(other.bytes)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + virtualFilename.hashCode()
        result = 31 * result + (sourcePath?.hashCode() ?: 0)
        result = 31 * result + (archiveEntryName?.hashCode() ?: 0)
        result = 31 * result + (hash?.hashCode() ?: 0)
        result = 31 * result + bytes.contentHashCode()
        return result
    }

    override fun toString(): String =
        "RomContent(displayName='$displayName', virtualFilename='$virtualFilename', " +
            "bytes=${bytes.size}, hash=${hash ?: "<unhashed>"}, sourcePath=$sourcePath, " +
            "archiveEntryName=$archiveEntryName)"
}
