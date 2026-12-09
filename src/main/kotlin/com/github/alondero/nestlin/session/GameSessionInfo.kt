package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.Region
import com.github.alondero.nestlin.gamepak.GamePak
import java.nio.file.Path

data class GameSessionInfo(
    val displayName: String,
    val virtualFilename: String,
    val sourcePath: Path?,
    val romBytes: ByteArray,
    val nesHash: String?,
    val region: Region,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GameSessionInfo) return false
        if (displayName != other.displayName) return false
        if (virtualFilename != other.virtualFilename) return false
        if (sourcePath != other.sourcePath) return false
        if (nesHash != other.nesHash) return false
        if (!romBytes.contentEquals(other.romBytes)) return false
        if (region != other.region) return false
        return true
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + virtualFilename.hashCode()
        result = 31 * result + (sourcePath?.hashCode() ?: 0)
        result = 31 * result + (nesHash?.hashCode() ?: 0)
        result = 31 * result + romBytes.contentHashCode()
        result = 31 * result + region.hashCode()
        return result
    }

    companion object {
        fun from(content: RomContent, region: Region): GameSessionInfo = GameSessionInfo(
            displayName = content.displayName,
            virtualFilename = content.virtualFilename,
            sourcePath = content.sourcePath,
            romBytes = content.bytes.copyOf(),
            nesHash = content.hash,
            region = region,
        )

        fun fromLegacy(loaded: LoadedRom, region: Region): GameSessionInfo {
            val virtualFilename = loaded.sourcePath?.fileName?.toString()
                ?: "${loaded.gamePak.name}.nes"
            val hash = if (loaded.gamePak.rawBytes.size >= 16) {
                Sha256RomHasher.hash(loaded.gamePak.rawBytes)
            } else null
            return GameSessionInfo(
                displayName = loaded.gamePak.name,
                virtualFilename = if (virtualFilename.lowercase().endsWith(".nes")) virtualFilename
                else "$virtualFilename.nes",
                sourcePath = loaded.sourcePath,
                romBytes = loaded.gamePak.rawBytes.copyOf(),
                nesHash = hash,
                region = region,
            )
        }
    }
}
