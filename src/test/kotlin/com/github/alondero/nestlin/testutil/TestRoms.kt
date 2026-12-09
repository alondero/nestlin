package com.github.alondero.nestlin.testutil

import java.io.InputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempDirectory

object TestRoms {

    private const val NESTEST_RESOURCE = "nestest.nes"

    fun nestestResource(): URL {
        return TestRoms::class.java.classLoader.getResource(NESTEST_RESOURCE)
            ?: raiseMissing()
    }

    fun nestestBytes(): ByteArray {
        val stream: InputStream = TestRoms::class.java.classLoader.getResourceAsStream(NESTEST_RESOURCE)
            ?: raiseMissing()
        return stream.use { it.readAllBytes() }
    }

    fun nestestPath(): Path {
        val source: URL = nestestResource()
        val dir: Path = createTempDirectory("nestlin-test-rom-")
        val target: Path = dir.resolve("nestest.nes")
        source.openStream().use { input ->
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING)
        }
        return target
    }

    fun cleanupNestestTempFiles() {
        val tmp = Path.of(System.getProperty("java.io.tmpdir"))
        if (!Files.exists(tmp)) return
        Files.newDirectoryStream(tmp, "nestlin-test-rom-*").use { stream ->
            stream.forEach { dir ->
                runCatching { dir.toFile().deleteRecursively() }
            }
        }
    }

    private fun raiseMissing(): Nothing = error(
        "Test resource '$NESTEST_RESOURCE' was not on the test classpath. " +
            "Searched from classloader of ${TestRoms::class.java.name}. " +
            "Expected it at 'src/test/resources/$NESTEST_RESOURCE'. " +
            "If you just added the file, try `./gradlew --stop` then re-run — the Gradle " +
            "daemon sometimes holds a stale classpath snapshot."
    )
}
