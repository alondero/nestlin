import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import com.google.gson.GsonBuilder
import java.io.StringWriter
import java.net.URL
import java.nio.file.Files
import java.util.zip.ZipInputStream

plugins {
    kotlin("jvm") version "1.9.22"
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
    id("com.github.johnrengelman.shadow") version "8.1.1"
}

repositories {
    mavenCentral()
}

buildscript {
    dependencies {
        classpath("com.google.code.gson:gson:2.10.1")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

javafx {
    version = "21.0.1"
    modules = listOf("javafx.controls", "javafx.graphics")
}

application {
    mainClass.set("com.github.alondero.nestlin.ui.ApplicationKt")
}

tasks.named<ShadowJar>("shadowJar") {
    archiveFileName.set("nestlin-all.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.named("jar") {
    dependsOn(copyNativeRa, writeNativeRaManifest)
}

tasks.named("test") {
    dependsOn(copyNativeRa, writeNativeRaManifest)
}

tasks.register("uberJar") {
    group = "build"
    description = "Builds the standalone runnable fat JAR (build/libs/nestlin-all.jar)"
    dependsOn("shadowJar")
}

tasks.register("docsLint") {
    group = "verification"
    description = "Checks documentation structure and links, tracked files, and the agent-instruction budget"
    doLast {
        val configuredPython = System.getenv("PYTHON")?.takeIf { it.isNotBlank() }
        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
        val python = configuredPython ?: if (isWindows) "python" else "python3"
        listOf("tools/docs_lint.py", "tools/repo_lint.py").forEach { script ->
            exec { commandLine(python, layout.projectDirectory.file(script).asFile.absolutePath) }
        }
    }
}

tasks.named("check") {
    dependsOn("docsLint")
}

val nativeRaOutputDir = layout.buildDirectory.dir("native-ra")
val nativeRaHostDir = nativeRaOutputDir.map {
    when {
        org.gradle.internal.os.OperatingSystem.current().isWindows -> it.dir("windows")
        org.gradle.internal.os.OperatingSystem.current().isMacOsX -> it.dir("macos")
        else -> it.dir("linux")
    }
}

val nativeRaPlatformId: String = when {
    org.gradle.internal.os.OperatingSystem.current().isWindows -> "windows-x86_64"
    org.gradle.internal.os.OperatingSystem.current().isMacOsX -> "macos-universal"
    else -> "linux-x86_64"
}

val nativeRaReleaseTag: String =
    (System.getenv("NESTLIN_RA_RELEASE_TAG") ?: "latest")
val nativeRaRepo: String =
    (System.getenv("NESTLIN_RA_REPO") ?: "alondero/nestlin")

tasks.register("buildNative") {
    group = "build"
    description = "Compiles the native RetroAchievements façade + vendored rcheevos v12.4.0"
    val rchDir = file("${project.projectDir}/native/rcheevos")
    val facadeDir = file("${project.projectDir}/native/ra_facade")

    inputs.files(rchDir)
    inputs.files(facadeDir)
    inputs.files("tools/build-native-ra.ps1", "tools/build-native-ra.sh")
    outputs.dir(nativeRaHostDir)

    doLast {
        val outDir = nativeRaHostDir.get().asFile
        outDir.mkdirs()

        val isWindows = org.gradle.internal.os.OperatingSystem.current().isWindows
        val cmd = if (isWindows) {
            val script = file("${project.projectDir}/tools/build-native-ra.ps1")
            listOf(
                "powershell.exe", "-ExecutionPolicy", "Bypass",
                "-File", script.absolutePath,
                "-OutputDir", outDir.absolutePath,
                "-RchDir", rchDir.absolutePath,
                "-FacadeDir", facadeDir.absolutePath,
            )
        } else {
            val script = file("${project.projectDir}/tools/build-native-ra.sh")
            listOf(
                "bash", script.absolutePath,
                "-o", outDir.absolutePath,
                "-r", rchDir.absolutePath,
                "-f", facadeDir.absolutePath,
            )
        }
        val proc = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .start()
        proc.inputStream.bufferedReader().forEachLine { println(it) }
        val rc = proc.waitFor()
        if (rc == 2) {
            logger.warn("[buildNative] No C compiler on PATH; native RA lib not built. JNA will fall back to NoOp.")
        } else if (rc != 0) {
            throw GradleException("buildNative failed (exit=$rc). See output above.")
        }
    }
}

val copyNativeRa = tasks.register("copyNativeRa") {
    group = "build"
    description = "Copies the built native RA library into the resources tree"
    dependsOn("buildNative", "fetchNativeRa")
    val resDir = layout.buildDirectory.dir("resources/main/native-ra")
    inputs.files(nativeRaHostDir)
    outputs.dir(resDir)
    doLast {
        val src = nativeRaHostDir.get().asFile
        if (!src.exists()) {
            logger.warn("[copyNativeRa] No built artifact at $src; skipping (JNA will fall back to NoOp).")
            return@doLast
        }
        val hostSegment = when (nativeRaPlatformId) {
            "windows-x86_64" -> "windows"
            "linux-x86_64" -> "linux"
            "macos-universal" -> "macos"
            else -> error("Unknown platformId: $nativeRaPlatformId")
        }
        val dst = resDir.get().asFile.resolve(hostSegment)
        dst.mkdirs()
        src.listFiles()?.forEach { f ->
            if (f.isFile) f.copyTo(dst.resolve(f.name), overwrite = true)
        }
    }
}

val fetchNativeRa = tasks.register("fetchNativeRa") {
    group = "build"
    description = "Downloads the pre-built native RA library from GitHub Releases when no local build exists"
    val outDir = nativeRaHostDir
    outputs.dir(outDir)
    doLast {
        val hostDir = outDir.get().asFile
        val existingLib = hostDir.listFiles()?.firstOrNull { f ->
            f.isFile && (f.name.endsWith(".dll") || f.name.endsWith(".so") || f.name.endsWith(".dylib"))
        }
        if (existingLib != null) {
            logger.lifecycle("[fetchNativeRa] Local native lib already present at $existingLib; skipping download.")
            return@doLast
        }
        val releaseUrl = if (nativeRaReleaseTag == "latest") {
            "https://api.github.com/repos/$nativeRaRepo/releases/latest"
        } else {
            "https://api.github.com/repos/$nativeRaRepo/releases/tags/$nativeRaReleaseTag"
        }
        val assetName = "rcheevos_facade-$nativeRaPlatformId.zip"
        logger.lifecycle("[fetchNativeRa] Fetching release metadata from $releaseUrl")
        try {
            val releaseJson = URL(releaseUrl).openStream().use { stream ->
                stream.bufferedReader().readText()
            }
            val slurper = groovy.json.JsonSlurper()
            val release = try {
                slurper.parseText(releaseJson) as? Map<*, *>
            } catch (e: Exception) {
                logger.warn("[fetchNativeRa] Release JSON not parseable: ${e.message}")
                return@doLast
            }
            if (release == null) return@doLast
            @Suppress("UNCHECKED_CAST")
            val assets = release["assets"] as? List<Map<*, *>> ?: emptyList()
            val assetUrl = assets.firstOrNull { (it["name"] as? String) == assetName }
                ?.get("browser_download_url") as? String
            if (assetUrl == null) {
                logger.warn("[fetchNativeRa] Release does not include asset '$assetName' " +
                    "(platform=$nativeRaPlatformId). JNA will fall back to NoOp.")
                return@doLast
            }
            logger.lifecycle("[fetchNativeRa] Downloading $assetUrl")
            val zipBytes = URL(assetUrl).openStream().use { stream ->
                stream.readAllBytes()
            }
            hostDir.mkdirs()
            val tmpZip = File.createTempFile("native-ra-", ".zip")
            tmpZip.writeBytes(zipBytes)
            try {
                ZipInputStream(tmpZip.inputStream()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val target = File(hostDir, entry.name)
                            target.outputStream().use { out -> zis.copyTo(out) }
                        }
                        entry = zis.nextEntry
                    }
                }
            } finally {
                tmpZip.delete()
            }
            logger.lifecycle("[fetchNativeRa] Downloaded and extracted to $hostDir")
        } catch (e: Throwable) {
            logger.warn("[fetchNativeRa] Pre-built native lib unavailable " +
                "(${e.javaClass.simpleName}: ${e.message}). JNA will fall back to NoOp.")
        }
    }
}

val writeNativeRaManifest = tasks.register("writeNativeRaManifest") {
    group = "build"
    description = "Aggregates per-platform MANIFEST.fragment.json into a single MANIFEST.json in resources"
    dependsOn("buildNative", "fetchNativeRa")
    val manifestOut = layout.buildDirectory.file("resources/main/native-ra/MANIFEST.json")
    inputs.files(layout.buildDirectory.dir("native-ra"))
    outputs.file(manifestOut)
    doLast {
        val fragments = mutableListOf<java.io.File>()
        val nativeRaRoot = layout.buildDirectory.dir("native-ra").get().asFile
        if (!nativeRaRoot.exists()) {
            logger.warn("[writeNativeRaManifest] No native-ra build dir at $nativeRaRoot; " +
                "skipping (RaManifest will report MANIFEST_MISSING at runtime).")
            return@doLast
        }
        nativeRaRoot.listFiles()?.forEach { hostDir ->
            if (hostDir.isDirectory) {
                val frag = hostDir.resolve("MANIFEST.fragment.json")
                if (frag.exists()) fragments += frag
            }
        }
        if (fragments.isEmpty()) {
            logger.warn("[writeNativeRaManifest] No MANIFEST.fragment.json files found under $nativeRaRoot; " +
                "skipping. (Older build scripts may not emit fragments; rebuild with the latest tools/build-native-ra.*)")
            return@doLast
        }
        val merged = mergeFragments(fragments)
        val dst = manifestOut.get().asFile
        dst.parentFile.mkdirs()
        Files.write(dst.toPath(), merged.toByteArray(Charsets.UTF_8))
        logger.lifecycle("[writeNativeRaManifest] Wrote $dst (${fragments.size} platform(s))")
    }
}

fun mergeFragments(fragments: List<java.io.File>): String {
    val slurper = groovy.json.JsonSlurper()
    val merged: MutableMap<String, Any?> = LinkedHashMap()
    merged["schemaVersion"] = 1
    merged["rcheevosVersion"] = "12.4.0"
    merged["facadeVersion"] = "1.1.0"
    merged["platforms"] = mutableListOf<Map<String, Any?>>()
    @Suppress("UNCHECKED_CAST")
    val mergedPlatforms = merged["platforms"] as MutableList<Map<String, Any?>>

    fragments.forEach { frag ->
        val text = Files.readString(frag.toPath(), Charsets.UTF_8)
        val parsed = try {
            slurper.parseText(text) as? Map<*, *>
        } catch (e: Exception) {
            logger.warn("[writeNativeRaManifest] Skipping malformed fragment $frag: ${e.message}")
            return@forEach
        }
        if (parsed == null) return@forEach
        @Suppress("UNCHECKED_CAST")
        val platforms = parsed["platforms"] as? List<Map<*, *>> ?: return@forEach
        platforms.forEach { rawEntry ->
            @Suppress("UNCHECKED_CAST")
            val entry = rawEntry as Map<String, Any?>
            val id = entry["platformId"] as? String ?: return@forEach
            if (mergedPlatforms.none { (it as Map<*, *>)["platformId"] == id }) {
                mergedPlatforms += entry
            }
        }
    }
    return GsonBuilder().setPrettyPrinting().create().toJson(merged)
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    dependsOn(copyNativeRa, writeNativeRaManifest)
}

tasks.named<Jar>("jar") {
    dependsOn(writeNativeRaManifest)
}

afterEvaluate {
    tasks.named("processResources") {
        dependsOn(writeNativeRaManifest)
    }
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    dependsOn(copyNativeRa)
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:1.9.22")
    implementation("org.apache.commons:commons-compress:1.25.0")
    implementation("org.tukaani:xz:1.9")

    implementation("net.java.jinput:jinput:2.0.10")
    runtimeOnly("net.java.jinput:jinput:2.0.10:natives-all")

    implementation("com.google.code.gson:gson:2.10.1")

    implementation("net.java.dev.jna:jna:5.14.0")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.2")
    testImplementation("com.natpryce:hamkrest:1.8.0.1")

    testImplementation("com.lemonappdev:konsist:0.13.0")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    kotlinOptions {
        jvmTarget = "21"
    }
}


tasks.test {
    useJUnitPlatform {
        excludeTags("mesen", "externalRom", "nativeRa", "performance")
    }
}

val testPerformance = tasks.register<Test>("testPerformance") {
    group = "verification"
    description = "Checks rendering, sprite-scratch, frame-conversion and audio-drain allocation budgets in an isolated JVM"
    dependsOn(copyNativeRa, writeNativeRaManifest)
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("performance") }
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
}

tasks.named("check") { dependsOn(testPerformance) }

tasks.register<Test>("testNativeRa") {
    group = "verification"
    description = "Runs native RetroAchievements contract tests (loads rcheevos_facade via JNA)"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    dependsOn("buildNative", "copyNativeRa", "writeNativeRaManifest")
    useJUnitPlatform {
        includeTags("nativeRa")
    }
    systemProperty("nestlin.test.nativeRa", "true")
    val nativeDir = nativeRaHostDir.get().asFile
    if (nativeDir.exists()) {
        systemProperty("jna.library.path", nativeDir.absolutePath)
    }
    testLogging {
        events("passed", "failed", "skipped", "standard_out", "standard_error")
        showStandardStreams = true
    }
}

tasks.register<Test>("testMesenComparison") {
    group = "verification"
    description = "Runs Mesen comparison tests that require Mesen2 to be installed"
    useJUnitPlatform {
        includeTags("mesen")
    }
    val mesen2Path = System.getenv("MESEN2_PATH")
    if (mesen2Path != null) {
        environment("MESEN2_PATH", mesen2Path)
    }
    val fireEmblemRom = System.getenv("NESTLIN_FIRE_EMBLEM_ROM")
    if (fireEmblemRom != null) {
        environment("NESTLIN_FIRE_EMBLEM_ROM", fireEmblemRom)
    }
    val microMachinesRom = System.getenv("NESTLIN_MICRO_MACHINES_ROM")
    if (microMachinesRom != null) {
        environment("NESTLIN_MICRO_MACHINES_ROM", microMachinesRom)
    }
    val donDokoDonRom = System.getenv("NESTLIN_DON_DOKO_DON_ROM")
    if (donDokoDonRom != null) {
        environment("NESTLIN_DON_DOKO_DON_ROM", donDokoDonRom)
    }
    val requireMesen2 = System.getenv("NESTLIN_REQUIRE_MESEN2")
    if (requireMesen2 != null) {
        environment("NESTLIN_REQUIRE_MESEN2", requireMesen2)
    }
    testLogging {
        events("passed", "failed", "skipped", "standard_out", "standard_error")
        showStandardStreams = true
    }
}

tasks.register<JavaExec>("diverge") {
    group = "verification"
    description = "Runs the DivergenceLocalizer against a ROM (use -Prom=, optional -Pframe=, -Pout=)"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.compare.DivergeMainKt")

    val rom = project.findProperty("rom") as String?
    val frame = project.findProperty("frame") as String?
    val out = project.findProperty("out") as String?
    doFirst {
        if (rom == null) {
            throw GradleException("Missing -Prom=<path-to-rom>. Usage: ./gradlew diverge -Prom=rom.nes [-Pframe=120] [-Pout=DIR]")
        }
    }
    args = buildList {
        if (rom != null) add(rom)
        if (frame != null) { add("--frame"); add(frame) }
        if (out != null) { add("--out"); add(out) }
    }
    val mesen2Path = System.getenv("MESEN2_PATH")
    if (mesen2Path != null) {
        environment("MESEN2_PATH", mesen2Path)
    }
}

tasks.register<JavaExec>("coreBench") {
    group = "verification"
    description = "Measures full-core frame latency, allocation and deterministic state/frame/audio hashes"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.CoreBenchmark")
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
    args((project.findProperty("frames") ?: "600").toString(),
         (project.findProperty("warmup") ?: "300").toString())
}

tasks.register<JavaExec>("romBench") {
    group = "verification"
    description = "Measures whole-frame latency for a ROM or a directory of ROMs, one JVM per ROM (-Prom=path)"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.RomBenchmark")
    args("bench", (project.findProperty("rom") ?: "src/test/resources/nestest.nes").toString(),
         (project.findProperty("frames") ?: "1200").toString(),
         (project.findProperty("warmup") ?: "1200").toString())
}

tasks.register<JavaExec>("romVerify") {
    group = "verification"
    description = "Records or compares video/audio/state fingerprints for ROMs (-Prom=path -Pgolden=file)"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.RomBenchmark")
    project.findProperty("region")?.let { systemProperty("nestlin.bench.region", it.toString()) }
    args("verify", (project.findProperty("rom") ?: "src/test/resources/nestest.nes").toString(),
         (project.findProperty("frames") ?: "600").toString(), "0")
    project.findProperty("golden")?.let { args(it.toString()) }
}

tasks.register<JavaExec>("uiFrameBench") {
    group = "verification"
    description = "Measures JavaFX frame producer conversion, upload, allocation and delivery latency"
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.UiFramePipelineBenchmark")
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
    args((project.findProperty("frames") ?: "600").toString(),
         (project.findProperty("warmup") ?: "120").toString())
}

tasks.register<JavaExec>("audioBench") {
    group = "verification"
    description = "Measures audio producer/drain CPU time, allocation and PCM/state fingerprints"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.AudioBenchmark")
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
}

tasks.register<JavaExec>("audioDeviceBench") {
    group = "verification"
    description = "Measures actual Java Sound underflow events during paced full-core playback"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.AudioDeviceBenchmark")
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
    args((project.findProperty("audioSeconds") ?: "30").toString(),
         (project.findProperty("audioStallMs") ?: "0").toString())
}

tasks.register<JavaExec>("opcodeBench") {
    group = "verification"
    description = "Compares map/indexed opcode lookup and measures nestest CPU execution with correctness hashes"
    dependsOn("testClasses", copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.perf.OpcodeBenchmark")
    jvmArgs("-Xmx256m", "-XX:ActiveProcessorCount=2")
    args((project.findProperty("samples") ?: "600").toString(),
         (project.findProperty("warmup") ?: "300").toString())
}

tasks.register<JavaExec>("raBench") {
    group = "verification"
    description = "Runs the RA performance benchmark against a ROM (use -Prom=, optional -Pframes=, -Pwarmup=)"
    dependsOn(copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.cli.RaBenchKt")

    doFirst {
        val rom = project.findProperty("rom") as String?
            ?: throw GradleException("Missing -Prom=<path-to-rom>. Usage: ./gradlew raBench -Prom=rom.nes [-Pframes=1000] [-Pwarmup=120]")
        val frames = project.findProperty("frames") as String?
        val warmup = project.findProperty("warmup") as String?
        args = buildList {
            add("--rom"); add(rom)
            if (frames != null) { add("--frames"); add(frames) }
            if (warmup != null) { add("--warmup"); add(warmup) }
        }
    }
}

tasks.register<JavaExec>("nraSmoke") {
    group = "verification"
    description = "Runs the native RetroAchievements smoke runner (optional -Prom=)"
    dependsOn("buildNative", "copyNativeRa", "writeNativeRaManifest")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.cli.NativeRaSmokeKt")

    val rom = project.findProperty("rom") as String?
    args = buildList {
        if (rom != null) { add("--rom"); add(rom) }
    }
}

tasks.register<JavaExec>("bootcheck") {
    group = "verification"
    description = "Headless oracle-free boot verdict for a ROM (use -Prom=, optional -Pframes=)"
    dependsOn(copyNativeRa, writeNativeRaManifest)
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.github.alondero.nestlin.cli.BootCheckKt")

    val rom = project.findProperty("rom") as String?
    val frames = project.findProperty("frames") as String?
    doFirst {
        if (rom == null) {
            throw GradleException("Missing -Prom=<path-to-rom>. Usage: ./gradlew bootcheck -Prom=rom.nes [-Pframes=120]")
        }
    }
    args = buildList {
        if (rom != null) add(rom)
        if (frames != null) { add("--frames"); add(frames) }
    }
    isIgnoreExitValue = false
}

tasks.register("verifyTestEnv") {
    group = "verification"
    description = "Prints the resolved Mesen2 path, test ROM availability, and related env vars"
    doLast {
        val mesen2Env = System.getenv("MESEN2_PATH")
        val mesen2Prop = System.getProperty("mesen2.path")
        val resolved = mesen2Env ?: mesen2Prop ?: "tools/Mesen2/Mesen.exe"
        val resolvedFile = file(resolved)
        println("MESEN2_PATH env:            ${mesen2Env ?: "(not set)"}")
        println("mesen2.path property:       ${mesen2Prop ?: "(not set)"}")
        println("Resolved Mesen2 path:       ${resolvedFile.absolutePath}")
        println("Mesen2 exists:              ${resolvedFile.exists()}")
        println("nestest.nes bundled ROM:    ${file("src/test/resources/nestest.nes").exists()} (src/test/resources/nestest.nes)")
        println("External ROMs dir:          ${file("X:/src/nestlin/testroms").exists()} (X:/src/nestlin/testroms — parent-only, not in git)")
        println("NESTLIN_REQUIRE_MESEN2 set: ${!System.getenv("NESTLIN_REQUIRE_MESEN2").isNullOrBlank()}")
        println()
        println("Reminder: the Gradle daemon may hold STALE env vars from a previous shell.")
        println("If a value above looks wrong or a test SKIPs unexpectedly: ./gradlew --stop, then re-run.")
    }
}

tasks.register("validateTaskGraph") {
    group = "verification"
    description = "Runtime guard: asserts the native RA packaging DAG declares the required dependsOn edges (issue #312)"

    doLast {
        val required: Map<String, List<String>> = linkedMapOf(
            "jar" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "test" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "testPerformance" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "shadowJar" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "diverge" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "opcodeBench" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "coreBench" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "romBench" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "romVerify" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "raBench" to listOf("writeNativeRaManifest", "copyNativeRa"),
            "bootcheck" to listOf("writeNativeRaManifest", "copyNativeRa"),
        )

        fun transitiveDependencies(root: org.gradle.api.Task): Set<String> {
            val visited = linkedSetOf<org.gradle.api.Task>()
            val stack = ArrayDeque<org.gradle.api.Task>()
            stack.addLast(root)
            while (stack.isNotEmpty()) {
                val t = stack.removeLast()
                if (!visited.add(t)) continue
                for (dep in t.taskDependencies.getDependencies(t)) {
                    if (dep !in visited) stack.addLast(dep)
                }
            }
            return visited.map { it.name }.toSet()
        }

        val problems = mutableListOf<String>()
        for ((consumer, providers) in required) {
            val consumerTask = tasks.findByName(consumer)
            if (consumerTask == null) {
                problems += "  - task ':$consumer' does not exist (has it been renamed?)"
                continue
            }
            val reachable = transitiveDependencies(consumerTask)
            for (provider in providers) {
                if (provider !in reachable) {
                    problems += "  - task ':$consumer' cannot transitively reach ':$provider'; " +
                        "the consumer must declare an explicit dependsOn (direct or via an " +
                        "intermediate task) into the native RA chain. Reachable tasks from " +
                        "':$consumer': " + reachable.sorted().joinToString(", ")
                }
            }
        }

        if (problems.isNotEmpty()) {
            throw GradleException(
                "validateTaskGraph: native RA packaging DAG is missing required edges.\n" +
                    "Each missing edge is a Gradle 8.5 implicit-dependency warning that will\n" +
                    "fail `./gradlew build` / `./gradlew shadowJar`. The original regressions\n" +
                    "were fixed in PRs #303 and #307; see issue #312 for the background.\n" +
                    "Missing edges:\n" + problems.joinToString("\n")
            )
        }

        println("validateTaskGraph: PASS -- ${required.size} consumer tasks x ${required.values.sumOf { it.size }} required edges all reachable through the DAG")
        for ((consumer, providers) in required) {
            println("  :$consumer -> ${providers.joinToString(", ") { ":$it" }}")
        }
    }
}
