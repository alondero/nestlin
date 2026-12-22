package com.github.alondero.nestlin

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

data class EmulatorConfig(
    var speedThrottlingEnabled: Boolean = true,

    var paused: Boolean = false,

    var regionOverride: Region? = null,

    var rewindEnabled: Boolean = true,

    var rewindCapacityFrames: Int = 600,

    var batchedExecution: Boolean = true
) {
    companion object {
        private val configDir = File(System.getProperty("user.home"), ".config/nestlin")
        private val recentRomsFile = File(configDir, "recent_roms.json")
        private const val MAX_RECENT_ROMS = 10

        private val gson = com.google.gson.GsonBuilder().create()

        fun addRecentRom(path: Path): List<Path> {
            val recentRoms = getRecentRoms().toMutableList()
            recentRoms.remove(path)
            recentRoms.add(0, path)
            val trimmed = recentRoms.take(MAX_RECENT_ROMS)
            saveRecentRoms(trimmed)
            return trimmed
        }

        fun getRecentRoms(): List<Path> {
            return try {
                val json = recentRomsFile.readText()
                val paths: List<String> = gson.fromJson(json, object : com.google.gson.reflect.TypeToken<List<String>>() {}.type)
                paths.mapNotNull { pathStr ->
                    val path = Paths.get(pathStr)
                    if (Files.exists(path)) path else null
                }
            } catch (e: Exception) {
                println("[CONFIG] Error loading recent ROMs: ${e.message}")
                emptyList()
            }
        }

        private fun saveRecentRoms(roms: List<Path>) {
            try {
                if (!configDir.exists()) configDir.mkdirs()
                val pathsAsStrings = roms.map { it.toAbsolutePath().toString() }
                recentRomsFile.writeText(gson.toJson(pathsAsStrings))
            } catch (e: Exception) {
                println("[CONFIG] Error saving recent ROMs: ${e.message}")
            }
        }
    }
}
