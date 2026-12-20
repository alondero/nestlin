package com.github.alondero.nestlin.perf

import com.github.alondero.nestlin.ppu.Frame
import com.github.alondero.nestlin.ppu.RESOLUTION_HEIGHT
import com.github.alondero.nestlin.ppu.RESOLUTION_WIDTH
import com.github.alondero.nestlin.ui.RgbFrameBuffer
import com.sun.management.ThreadMXBean
import javafx.application.Platform
import javafx.scene.canvas.Canvas
import javafx.scene.image.PixelFormat
import javafx.scene.image.WritableImage
import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread
import kotlin.math.ceil

object UiFramePipelineBenchmark {
    private const val PRODUCER_PERIOD_NS = 16_639_000L
    private const val FX_PERIOD_NS = 16_666_666L
    private const val IDLE_PULSES = 60

    @JvmStatic
    fun main(args: Array<String>) {
        val frames = args.getOrNull(0)?.toIntOrNull() ?: 600
        val warmup = args.getOrNull(1)?.toIntOrNull() ?: 120
        val started = CountDownLatch(1)
        Platform.startup { started.countDown() }
        started.await()
        try {
            val legacy = runScenario(legacy = true, frames = frames, warmup = warmup)
            val modern = runScenario(legacy = false, frames = frames, warmup = warmup)
            printResult("before", legacy)
            printResult("after", modern)
        } finally {
            Platform.exit()
        }
    }

    private data class FxOutcome(
        val consumed: Boolean,
        val uploadNanos: Long,
        val endNanos: Long,
        val generationAtStart: Int,
        val consumedGeneration: Int,
    )

    private data class ScenarioResult(
        val producerTimes: LongArray,
        val allocationBytesPerFrame: Long,
        val uploadTimes: List<Long>,
        val pulses: Int,
        val deliveryLatencies: List<Long>,
    )

    private class LegacyRgbPipeline {
        private val lock = Any()
        private val nextFrame = ByteArray(RESOLUTION_HEIGHT * RESOLUTION_WIDTH * 3)
        private var generation = 0

        fun writeFrame(frame: Frame): Int {
            synchronized(lock) {
                frame.scanlines.withIndex().forEach { (y, scanline) ->
                    val rowBase = y * RESOLUTION_WIDTH * 3
                    scanline.withIndex().forEach { (x, pixel) ->
                        val idx = rowBase + x * 3
                        nextFrame[idx] = (pixel shr 16).toByte()
                        nextFrame[idx + 1] = (pixel shr 8).toByte()
                        nextFrame[idx + 2] = pixel.toByte()
                    }
                }
            }
            generation++
            return generation
        }

        fun upload(image: WritableImage) {
            synchronized(lock) {
                image.pixelWriter.setPixels(
                    0,
                    0,
                    RESOLUTION_WIDTH,
                    RESOLUTION_HEIGHT,
                    PixelFormat.getByteRgbInstance(),
                    nextFrame,
                    0,
                    RESOLUTION_WIDTH * 3,
                )
            }
        }
    }

    private fun runScenario(legacy: Boolean, frames: Int, warmup: Int): ScenarioResult {
        val totalFrames = frames + warmup
        val frame = Frame()
        frame.scanlines.forEach { it.fill(0x808080) }
        val image = fxCall { WritableImage(RESOLUTION_WIDTH, RESOLUTION_HEIGHT) }
        val canvas = fxCall { Canvas((RESOLUTION_WIDTH * 3).toDouble(), (RESOLUTION_HEIGHT * 3).toDouble()) }
        val legacyPipeline = LegacyRgbPipeline()
        val modernPipeline = RgbFrameBuffer()
        val publishTimes = LongArray(totalFrames)
        val publishGeneration = AtomicInteger()
        val producerTimes = LongArray(frames)
        val allocationBefore = AtomicLong(-1)
        val allocationAfter = AtomicLong(-1)
        val producerDone = CountDownLatch(1)

        val producer = thread(name = if (legacy) "legacy-frame-producer" else "modern-frame-producer") {
            try {
                val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
                bean.isThreadAllocatedMemoryEnabled = true
                val threadId = Thread.currentThread().threadId()
                var deadline = System.nanoTime() + PRODUCER_PERIOD_NS
                for (i in 0 until totalFrames) {
                    if (i == warmup) {
                        allocationBefore.set(bean.getThreadAllocatedBytes(threadId))
                    }
                    frame[i % RESOLUTION_WIDTH, (i / RESOLUTION_WIDTH) % RESOLUTION_HEIGHT] = i
                    val start = System.nanoTime()
                    val generation = if (legacy) {
                        legacyPipeline.writeFrame(frame)
                    } else {
                        modernPipeline.writeFrame(frame).toInt()
                    }
                    val end = System.nanoTime()
                    if (i >= warmup) {
                        producerTimes[i - warmup] = end - start
                    }
                    publishTimes[i] = end
                    publishGeneration.set(generation)
                    sleepUntil(deadline)
                    deadline += PRODUCER_PERIOD_NS
                }
                allocationAfter.set(bean.getThreadAllocatedBytes(threadId))
            } finally {
                producerDone.countDown()
            }
        }

        val uploadTimes = mutableListOf<Long>()
        val deliveryLatencies = mutableListOf<Long>()
        var pulses = 0
        var lastDeliveredGeneration = 0
        val consumer = thread(name = if (legacy) "legacy-fx-pacer" else "modern-fx-pacer") {
            var deadline = System.nanoTime() + FX_PERIOD_NS

            fun runPulse() {
                val outcome = fxCall {
                    val generationAtStart = publishGeneration.get()
                    val fxStart = System.nanoTime()
                    val consumption = if (legacy) {
                        legacyPipeline.upload(image)
                        true to generationAtStart
                    } else {
                        val generation = modernPipeline.consumeLatestIfNew { rgb ->
                            image.pixelWriter.setPixels(
                                0,
                                0,
                                RESOLUTION_WIDTH,
                                RESOLUTION_HEIGHT,
                                PixelFormat.getByteRgbInstance(),
                                rgb,
                                0,
                                RESOLUTION_WIDTH * 3,
                            )
                        }.toInt()
                        (generation != 0) to generation
                    }
                    val consumed = consumption.first
                    val consumedGeneration = consumption.second
                    val uploadEnd = System.nanoTime()
                    if (consumed) {
                        canvas.graphicsContext2D.drawImage(
                            image,
                            0.0,
                            0.0,
                            canvas.width,
                            canvas.height,
                        )
                    }
                    FxOutcome(consumed, uploadEnd - fxStart, System.nanoTime(), generationAtStart, consumedGeneration)
                }
                if (outcome.generationAtStart > warmup) {
                    pulses++
                    if (outcome.consumed) {
                        uploadTimes += outcome.uploadNanos
                    }
                }
                if (outcome.consumed && outcome.consumedGeneration > lastDeliveredGeneration) {
                    if (outcome.consumedGeneration > warmup) {
                        deliveryLatencies += outcome.endNanos - publishTimes[outcome.consumedGeneration - 1]
                    }
                    lastDeliveredGeneration = outcome.consumedGeneration
                }
                sleepUntil(deadline)
                deadline += FX_PERIOD_NS
            }

            while (producerDone.count > 0L || publishGeneration.get() > lastDeliveredGeneration) {
                runPulse()
            }
            repeat(IDLE_PULSES) { runPulse() }
        }

        producer.join()
        consumer.join()
        val allocated = allocationAfter.get() - allocationBefore.get()
        check(allocationBefore.get() >= 0 && allocated >= 0) {
            "producer allocation measurement failed: before=${allocationBefore.get()} after=${allocationAfter.get()}"
        }
        return ScenarioResult(
            producerTimes = producerTimes,
            allocationBytesPerFrame = allocated / frames,
            uploadTimes = uploadTimes,
            pulses = pulses,
            deliveryLatencies = deliveryLatencies,
        )
    }

    private fun printResult(label: String, result: ScenarioResult) {
        val uploadTotal = result.uploadTimes.sum()
        val uploadPerPulse = if (result.pulses == 0) 0.0 else uploadTotal.toDouble() / result.pulses / 1e6
        val uploadPerUpload = if (result.uploadTimes.isEmpty()) 0.0 else uploadTotal.toDouble() / result.uploadTimes.size / 1e6
        println(String.format(
            Locale.ROOT,
            "%s producerMs mean=%.3f p95=%.3f p99=%.3f allocationBytesPerFrame=%d " +
                "fxUploadMs perPulse=%.3f perUpload=%.3f deliveryMs p95=%.3f p99=%.3f " +
                "uploads=%d pulses=%d deliveries=%d",
            label,
            result.producerTimes.average() / 1e6,
            percentile(result.producerTimes.toList(), 95.0),
            percentile(result.producerTimes.toList(), 99.0),
            result.allocationBytesPerFrame,
            uploadPerPulse,
            uploadPerUpload,
            percentile(result.deliveryLatencies, 95.0),
            percentile(result.deliveryLatencies, 99.0),
            result.uploadTimes.size,
            result.pulses,
            result.deliveryLatencies.size,
        ))
    }

    private fun percentile(values: List<Long>, percentile: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val index = (ceil(sorted.size * percentile / 100.0).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[index] / 1e6
    }

    private fun sleepUntil(deadline: Long) {
        while (true) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) return
            LockSupport.parkNanos(remaining)
        }
    }

    private fun <T> fxCall(action: () -> T): T {
        val latch = CountDownLatch(1)
        val result = AtomicReference<T?>()
        val failure = AtomicReference<Throwable?>()
        Platform.runLater {
            try {
                result.set(action())
            } catch (t: Throwable) {
                failure.set(t)
            } finally {
                latch.countDown()
            }
        }
        latch.await()
        failure.get()?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result.get() as T
    }
}
