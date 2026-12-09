package com.github.alondero.nestlin.apu

import com.github.alondero.nestlin.Apu
import java.util.concurrent.atomic.AtomicLong

class AudioHealthObserver {
    private val silentReads = AtomicLong(0L)

    fun wrap(apu: Apu): AudioSampleSource = Wrapped(apu, this)

    fun reset() { silentReads.set(0L) }

    fun silentReads(): Long = silentReads.get()

    private fun recordSilentRead() { silentReads.incrementAndGet() }

    interface AudioSampleSource {
        fun getAudioSamples(): ShortArray
    }

    private class Wrapped(
        private val apu: Apu,
        private val observer: AudioHealthObserver,
    ) : AudioSampleSource {
        override fun getAudioSamples(): ShortArray {
            val samples = apu.getAudioSamples()
            if (samples.isEmpty()) observer.recordSilentRead()
            return samples
        }
    }
}
