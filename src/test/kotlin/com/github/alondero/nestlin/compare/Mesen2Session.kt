package com.github.alondero.nestlin.compare

import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap

object Mesen2Session {

    private val sessions = ConcurrentHashMap<Path, Mesen2ProcessInstance>()

    private val strict: Boolean
        get() = !System.getenv("NESTLIN_REQUIRE_MESEN2").isNullOrBlank()

    init {
        Runtime.getRuntime().addShutdownHook(Thread {
            closeAll(force = true)
        })
    }

    fun mesen2Path(): Path {
        System.getenv("MESEN2_PATH")?.let { return Paths.get(it) }
        System.getProperty("mesen2.path")?.let { return Paths.get(it) }
        val absolute = Paths.get("X:/src/nestlin/tools/Mesen2/Mesen.exe")
        if (absolute.toFile().exists()) return absolute
        return Paths.get("tools/Mesen2/Mesen.exe")
    }

    fun isAvailable(): Boolean = mesen2Path().toFile().exists()

    fun forRom(rom: Path): Mesen2ProcessInstance {
        if (!isAvailable()) {
            val resolved = mesen2Path().toAbsolutePath()
            val message = "Mesen2 executable not found at $resolved. " +
                "Set MESEN2_PATH (or -Dmesen2.path) to your Mesen2.exe, " +
                "or unset NESTLIN_REQUIRE_MESEN2 to skip. " +
                "Remember the Gradle daemon may hold stale env: ./gradlew --stop, then re-run."
            if (strict) throw IllegalStateException(message)
            throw Mesen2NotFoundException(message)
        }
        val abs = rom.toAbsolutePath()
        while (true) {
            val instance = sessions.computeIfAbsent(abs) { Mesen2ProcessInstance(it) }
            if (instance.isAlive()) return instance
            if (sessions.remove(abs, instance)) {
                runCatching { instance.close(force = true) }
            }
        }
    }

    fun closeAll(force: Boolean = false) {
        val snapshot = sessions.values.toList()
        sessions.clear()
        for (instance in snapshot) {
            runCatching { instance.close(force) }
        }
    }
}
