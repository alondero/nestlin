package com.github.alondero.nestlin.movie

import com.github.alondero.nestlin.Nestlin
import com.github.alondero.nestlin.SaveState
import java.io.ByteArrayOutputStream
import java.util.Base64

object MovieAnchor {
    fun capture(nestlin: Nestlin): String {
        val out = ByteArrayOutputStream()
        SaveState.save(nestlin, out)
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    internal fun decode(movie: Movie): ByteArray? {
        val encoded = movie.savestateBase64?.takeIf { it.isNotBlank() } ?: return null
        return try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid FM2 savestate header: value is not valid Base64")
        }
    }
}
