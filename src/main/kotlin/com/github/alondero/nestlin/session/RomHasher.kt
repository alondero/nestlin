package com.github.alondero.nestlin.session

import java.security.MessageDigest

fun interface RomHasher {
    fun hash(bytes: ByteArray): String

    companion object {
        fun sha256(): RomHasher = Sha256RomHasher
    }
}

object Sha256RomHasher : RomHasher {
    override fun hash(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }.substring(0, 32)
    }
}
