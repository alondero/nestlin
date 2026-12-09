package com.github.alondero.nestlin.compare

import java.nio.file.Files
import java.nio.file.Path

object Mesen2Process {

    private val ARGS = listOf("--doNotSaveSettings")

    fun mesen2Path(): Path = Mesen2Session.mesen2Path()

    fun isAvailable(): Boolean = mesen2Path().toFile().exists()

    fun runScript(lua: String, romPath: Path, scriptName: String): Path {
        val mesen = mesen2Path()
        val mesenDir = mesen.parent.toFile()
        val runDir = Files.createTempDirectory("mesen_${scriptName}_")
        val scriptPath = runDir.resolve("$scriptName.lua")
        Files.writeString(scriptPath, lua)
        try {
            val process = ProcessBuilder().apply {
                command(mesen.toString(), *ARGS.toTypedArray(),
                        scriptPath.toAbsolutePath().toString(),
                        romPath.toAbsolutePath().toString())
                directory(mesenDir)
                redirectError(ProcessBuilder.Redirect.INHERIT)
                redirectOutput(ProcessBuilder.Redirect.INHERIT)
            }.start()
            val exitCode = process.waitFor()
            if (exitCode != 0) {
                throw Mesen2ExecutionException(
                    "Mesen2 exited with code $exitCode. " +
                    "Make sure I/O access is enabled in Script → Settings → " +
                    "Script Window → Restrictions → Allow access to I/O and OS functions."
                )
            }
            return mesen.parent.resolve("LuaScriptData").resolve(scriptName)
        } finally {
            runDir.toFile().deleteRecursively()
        }
    }
}
