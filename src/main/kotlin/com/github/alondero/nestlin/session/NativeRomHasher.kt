package com.github.alondero.nestlin.session

internal class NativeRomHasher(
    private val bindings: RaFacadeBindings,
) : RomHasher {

    override fun hash(bytes: ByteArray): String {
        val outHash = ByteArray(RA_FACADE_HASH_LEN)
        val rc = try {
            bindings.ra_facade_hash_nes_rom(bytes, bytes.size, outHash)
        } catch (e: UnsatisfiedLinkError) {
            return Sha256RomHasher.hash(bytes)
        }
        if (rc != RaStatus.OK) {
            return Sha256RomHasher.hash(bytes)
        }
        val end = outHash.indexOf(0)
        val trimmed = if (end >= 0) outHash.copyOf(end) else outHash
        return String(trimmed, Charsets.US_ASCII)
    }

    companion object {
        const val RA_FACADE_HASH_LEN = 33

        fun loadOrFallback(): RomHasher {
            val bindings = RaFacadeBindings.load() ?: return Sha256RomHasher
            return NativeRomHasher(bindings)
        }
    }
}

