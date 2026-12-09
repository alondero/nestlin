package com.github.alondero.nestlin

import com.github.alondero.nestlin.cpu.UnhandledOpcodeException
import com.github.alondero.nestlin.testutil.TestRoms
import com.github.alondero.nestlin.testutil.assertThrowsWithMessage
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Paths

class GoldenLogTest {

    @Test
    fun compareToGoldenLog() {
        val nestlinOut = ByteArrayOutputStream()
        withRedirectedStdout(nestlinOut) {
            try {
                Nestlin().apply {
                    loadBytes(TestRoms.nestestBytes())
                    powerReset()
                    enableLogging()
                    start()
                }
            } catch (e: UnhandledOpcodeException) {
            }
        }

        println("START\n${nestlinOut}\nEND")

        val log = LogComparison(golden = Files.readAllLines(Paths.get("src/test/resources/nestest.log")), currLog = nestlinOut.toString().split(System.getProperty("line.separator")))

        (0..log.size - 1)
                .filter { !log.emptyLine(it) }
                .map { log.lineComparison(it) }
                .forEach {
                    line -> line.mismatchedTokens().firstOrNull()?.let {
                        throw AssertionError("Token mismatch on line ${line.line}, with address ${line.currLogTokens[0]}. Expected token:${it.tokenName()} to be ${line.goldenTokens[it]} but was ${line.currLogTokens[it]}.\nExpected line:\n${line.goldenLine}\nActual line:\n${line.currLogLine}")
                    }
                }
    }

    private inline fun withRedirectedStdout(buffer: ByteArrayOutputStream, block: () -> Unit) {
        val prevOut = System.out
        System.setOut(PrintStream(buffer))
        try {
            block()
        } finally {
            System.setOut(prevOut)
        }
    }

    @Test
    fun redirectedStdoutIsRestoredOnUncaughtException() {
        val originalOut = System.out
        val buffer = ByteArrayOutputStream()

        assertThrowsWithMessage<ArrayIndexOutOfBoundsException>("simulated bad ROM") {
            withRedirectedStdout(buffer) {
                throw ArrayIndexOutOfBoundsException("simulated bad ROM")
            }
        }

        assertSame(
            originalOut,
            System.out,
            "System.out should be restored even when the redirected block throws an uncaught exception",
        )
    }

    class LogComparison(val golden: List<String>, val currLog: List<String>) {
        val size = currLog.size

        fun lineComparison(line: Int) = LogLine(line, golden[line], currLog[line])
        fun emptyLine(line: Int) = currLog[line].isEmpty()
    }

    class LogLine(val line: Int, val goldenLine: String, val currLogLine: String) {
        val goldenTokens = split(goldenLine)
        val currLogTokens = split(currLogLine)

        fun mismatchedTokens() = (0..currLogTokens.size - 1)
                .filter { !currLogTokens[it].equals(goldenTokens[it]) }
                .filter { !(it == 5 && currLogTokens[it].contains("=")) }
                .filter { !(it == 6 && currLogTokens[1].equals("29")) }

        private fun split(line: String) = arrayOf(
                line.substring(0, 4),
                line.substring(6, 8),
                line.substring(9, 11),
                line.substring(12, 14),
                line.substring(16, 19),
                line.substring(20, 48),
                line.substring(50, 52),
                line.substring(55, 57),
                line.substring(60, 62),
                line.substring(65, 67),
                line.substring(71, 73),
                line.substring(74, 81))
    }

    private fun Int.tokenName() =
        when (this) {
            0 -> "PC"
            1 -> "O#"
            2 -> "M1"
            3 -> "M2"
            4 -> "M3"
            5 -> "OP"
            6 -> "A"
            7 -> "X"
            8 -> "Y"
            9 -> "P"
            10 -> "SP"
            else -> "CYC"
        }
}