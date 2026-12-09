package com.github.alondero.nestlin.cli

import com.github.alondero.nestlin.session.RaEvent
import com.github.alondero.nestlin.session.RaFacadeBindings
import com.github.alondero.nestlin.session.RaHttpRequestSlot
import com.github.alondero.nestlin.session.RaLoginOutcome
import com.github.alondero.nestlin.session.RaManifest
import com.github.alondero.nestlin.session.RaStatus
import com.github.alondero.nestlin.util.Redactor
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

object NativeRaSmoke {

    enum class Verdict(val exitCode: Int) {
        PASS(0),
        FAIL(1),
        SKIPPED_LIB_MISSING(3),
    }

    data class StepResult(
        val index: Int,
        val name: String,
        val verdict: Verdict,
        val message: String,
    )

    fun run(out: Appendable = System.out, romPath: Path? = null): Verdict {
        val results = mutableListOf<StepResult>()

        results += runStep(1, "manifest") {
            when (val pre = RaManifest.loadForCurrentPlatform()) {
                is RaManifest.LoadResult.Failure -> StepResult(
                    index = 0, name = "manifest", verdict = Verdict.FAIL,
                    message = pre.message,
                )
                is RaManifest.LoadResult.Success -> StepResult(
                    index = 0, name = "manifest", verdict = Verdict.PASS,
                    message = "platformId=${pre.entry.platformId} " +
                        "sha256=${pre.actualSha256Hex.take(12)}… " +
                        "size=${pre.entry.sizeBytes}B",
                )
            }
        }

        val lib: RaFacadeBindings = RaFacadeBindings.load() ?: run {
            results += StepResult(2, "load", Verdict.FAIL,
                "Native library unavailable — see prior diagnostic. (Smoke cannot continue.)")
            results.forEach { printStep(it, out) }
            return Verdict.SKIPPED_LIB_MISSING
        }
        results += StepResult(2, "load", Verdict.PASS,
            "Native library loaded; rcheevos=${lib.ra_facade_rcheevos_version()} " +
                "facade=${lib.ra_facade_version()}")

        results += runStep(3, "version") {
            val rcheevos = lib.ra_facade_rcheevos_version()
            val facade = lib.ra_facade_version()
            val ok = rcheevos == "12.4.0" && facade == "1.1.0"
            StepResult(0, "version", if (ok) Verdict.PASS else Verdict.FAIL,
                "rcheevos='$rcheevos' facade='$facade' (expected 12.4.0 / 1.1.0)")
        }

        val handle: Pointer = lib.ra_facade_create(null, null) ?: run {
            results += StepResult(4, "client-lifetime", Verdict.FAIL,
                "ra_facade_create returned null")
            results.forEach { printStep(it, out) }
            return Verdict.FAIL
        }
        val destroyRc = try {
            lib.ra_facade_destroy(handle)
        } catch (t: Throwable) {
            -1
        }
        val lifetimeOk = destroyRc == RaStatus.OK
        results += StepResult(4, "client-lifetime", if (lifetimeOk) Verdict.PASS else Verdict.FAIL,
            "create=non-null destroy=$destroyRc (RA_OK expected on a bare client)")

        results += runStep(5, "nes-hashing") {
            val fixture: ByteArray = try {
                romPath?.let { Files.readAllBytes(it).take(16384).toByteArray() }
                    ?: SYNTHETIC_INES_FIXTURE
            } catch (e: Throwable) {
                return@runStep StepResult(0, "nes-hashing", Verdict.FAIL,
                    "Could not read ROM: ${Redactor.redactMessage(e.message)}")
            }
            val out1 = ByteArray(33)
            val rc = lib.ra_facade_hash_nes_rom(fixture, fixture.size, out1)
            if (rc != RaStatus.OK) {
                StepResult(0, "nes-hashing", Verdict.FAIL,
                    "ra_facade_hash_nes_rom returned $rc")
            } else {
                val nulIdx = out1.indexOfFirst { it == 0.toByte() }
                val digest = if (nulIdx >= 0) out1.copyOf(nulIdx).toString(Charsets.US_ASCII)
                             else out1.toString(Charsets.US_ASCII).trim()
                val out2 = ByteArray(33)
                lib.ra_facade_hash_nes_rom(fixture, fixture.size, out2)
                val nulIdx2 = out2.indexOfFirst { it == 0.toByte() }
                val digest2 = if (nulIdx2 >= 0) out2.copyOf(nulIdx2).toString(Charsets.US_ASCII)
                              else out2.toString(Charsets.US_ASCII).trim()
                val ok = digest.matches(Regex("[0-9a-f]{32}")) && digest == digest2
                StepResult(0, "nes-hashing", if (ok) Verdict.PASS else Verdict.FAIL,
                    "digest='$digest' deterministic=${digest == digest2} (bytes=${fixture.size})")
            }
        }

        results += runStep(6, "mock-login") {
            val hStep6: Pointer? = lib.ra_facade_create(null, null)
            if (hStep6 == null) {
                return@runStep StepResult(0, "mock-login", Verdict.FAIL,
                    "ra_facade_create returned null")
            }
            try {
                if (lib.ra_facade_is_signed_in(hStep6) != 0) {
                    return@runStep StepResult(0, "mock-login", Verdict.FAIL,
                        "isSignedIn=true after create (softcore should be forced off)")
                }
                lib.ra_facade_begin_login_with_password(hStep6, "smoke", "smoke-password")
                val slot = RaHttpRequestSlot().also { it.write() }
                val dequeued = lib.ra_facade_dequeue_http_request(hStep6, slot)
                slot.read()
                val body = cString(slot.postData)
                if (dequeued == 0 || !body.startsWith("r=login2&u=smoke&")) {
                    return@runStep StepResult(0, "mock-login", Verdict.FAIL,
                        "login request missing or malformed (dequeued=$dequeued, method ok=${body.startsWith("r=login2")})")
                }
                val response = """{"Success":true,"User":"smoke","Token":"0123456789abcdef"}""".toByteArray(Charsets.UTF_8)
                lib.ra_facade_complete_http_request(hStep6, slot.requestId, 200, response, response.size)
                val outcome = lib.ra_facade_take_login_result(hStep6, IntByReference(0), ByteArray(256), 256)
                val signedIn = lib.ra_facade_is_signed_in(hStep6) != 0
                val ok = outcome == RaLoginOutcome.SUCCEEDED && signedIn
                StepResult(0, "mock-login", if (ok) Verdict.PASS else Verdict.FAIL,
                    "offline login round trip: outcome=$outcome signedIn=$signedIn")
            } finally {
                lib.ra_facade_destroy(hStep6)
            }
        }

        results += runStep(7, "memory-events") {
            val hStep7 = lib.ra_facade_create(null, null)
                ?: return@runStep StepResult(0, "memory-events", Verdict.FAIL,
                    "ra_facade_create returned null")
            try {
                val ev = RaEvent()
                val polled = lib.ra_facade_poll_event(hStep7, ev)
                val ok = polled == 0
                StepResult(0, "memory-events", if (ok) Verdict.PASS else Verdict.FAIL,
                    "eventsPolled=$polled (expected 0 on no-game path; " +
                        "callback registration covered by JUnit MemoryPeekRaReaderTest)")
            } finally {
                lib.ra_facade_destroy(hStep7)
            }
        }

        results += runStep(8, "progress-serialization") {
            val hStep8: Pointer? = lib.ra_facade_create(null, null)
            if (hStep8 == null) {
                return@runStep StepResult(0, "progress-serialization", Verdict.FAIL,
                    "ra_facade_create returned null")
            }
            try {
                val size = lib.ra_facade_progress_size(hStep8)
                val buf = ByteArray(64)
                val written = lib.ra_facade_serialize_progress(hStep8, buf, buf.size)
                val ok = size == 0 && written == 0
                StepResult(0, "progress-serialization", if (ok) Verdict.PASS else Verdict.FAIL,
                    "progress_size=$size serialize_wrote=$written (expected 0/0 on the no-game path)")
            } finally {
                lib.ra_facade_destroy(hStep8)
            }
        }

        results += runStep(9, "callback-teardown") {
            val hStep9 = lib.ra_facade_create(null, null)
                ?: return@runStep StepResult(0, "callback-teardown", Verdict.FAIL,
                    "ra_facade_create returned null")
            var drainedEvents = 0
            val destroyRc: Int
            try {
                val ev = RaEvent()
                while (lib.ra_facade_poll_event(hStep9, ev) != 0) drainedEvents++
            } finally {
                destroyRc = lib.ra_facade_destroy(hStep9)
            }
            val version = try {
                lib.ra_facade_rcheevos_version()
            } catch (t: Throwable) {
                null
            }
            val ok = version != null && destroyRc == RaStatus.OK
            StepResult(0, "callback-teardown", if (ok) Verdict.PASS else Verdict.FAIL,
                "drainedEvents=$drainedEvents destroy=$destroyRc rcheevos_version=" +
                    "${version ?: "(call failed)"}")
        }

        results.forEach { printStep(it, out) }
        val overall = if (results.all { it.verdict == Verdict.PASS }) Verdict.PASS else Verdict.FAIL
        out.appendLine("OVERALL: $overall " +
            "(${results.count { it.verdict == Verdict.PASS }}/${results.size} steps passed)")
        return overall
    }

    private inline fun runStep(idx: Int, name: String, block: () -> StepResult): StepResult {
        return try {
            block().copy(index = idx)
        } catch (e: Throwable) {
            StepResult(idx, name, Verdict.FAIL,
                "threw ${e.javaClass.simpleName}: ${Redactor.redactMessage(e.message)}")
        }
    }

    private fun printStep(step: StepResult, out: Appendable) {
        out.appendLine("STEP ${step.index} ${step.name}: ${step.verdict} — ${step.message}")
    }

    private val SYNTHETIC_INES_FIXTURE: ByteArray = byteArrayOf(
        0x4E, 0x45, 0x53, 0x1A,
        0x01, 0x01,
        0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )

    val USAGE = """
        usage: nestlin nra-smoke [--rom <path-to-nes>]

          --rom <path>    Optional ROM to feed the hashing step. When
                          omitted a 16-byte iNES fixture is used.

        Prints one 'STEP N name: PASS|FAIL — reason' line per step,
        then an 'OVERALL:' summary. Exits 0 on full pass, 1 on any
        step fail, 3 if the native library is missing.
    """.trimIndent()
}

object NativeRaSmokeCli {
    fun main(args: List<String>, out: Appendable = System.out): Int {
        var romPath: Path? = null
        var i = 0
        while (i < args.size) {
            when (val arg = args[i]) {
                "--rom" -> {
                    val v = args.getOrNull(++i) ?: return usage(out, "--rom requires a value")
                    romPath = Paths.get(v)
                }
                else -> {
                    if (arg.startsWith("--")) return usage(out, "unknown option '$arg'")
                    return usage(out, "unexpected positional argument '$arg'")
                }
            }
            i++
        }
        val verdict = NativeRaSmoke.run(out, romPath)
        return verdict.exitCode
    }

    private fun usage(out: Appendable, message: String): Int {
        out.appendLine("ERROR: $message")
        out.appendLine(NativeRaSmoke.USAGE)
        return 2
    }
}

fun main(args: Array<String>) {
    kotlin.system.exitProcess(NativeRaSmokeCli.main(args.toList()))
}

private fun cString(bytes: ByteArray): String {
    val end = bytes.indexOf(0)
    return String(if (end >= 0) bytes.copyOf(end) else bytes, Charsets.UTF_8)
}
