package com.github.alondero.nestlin.testutil

import org.opentest4j.AssertionFailedError


inline fun <reified T : Throwable> assertThrowsWithMessage(
    messageSubstring: String,
    block: () -> Unit,
): T {
    val expectedType = T::class.java
    try {
        block()
    } catch (e: Throwable) {
        if (!expectedType.isInstance(e)) {
            throw AssertionError(
                "Expected ${expectedType.simpleName}, got ${e.javaClass.name}: ${e.message}",
                e,
            )
        }
        val message = e.message ?: ""
        if (!message.contains(messageSubstring)) {
            throw AssertionError(
                "Expected ${expectedType.simpleName} message to contain " +
                    "\"$messageSubstring\", got: \"$message\"",
                e,
            )
        }
        @Suppress("UNCHECKED_CAST")
        return e as T
    }
    throw AssertionError(
        "Expected ${expectedType.simpleName} (\"$messageSubstring\"), " +
            "but no exception was thrown",
    )
}

inline fun <reified T : Throwable> assertThrowsType(
    block: () -> Unit,
): T {
    val expectedType = T::class.java
    try {
        block()
    } catch (e: Throwable) {
        if (!expectedType.isInstance(e)) {
            throw AssertionError(
                "Expected ${expectedType.simpleName}, got ${e.javaClass.name}: ${e.message}",
                e,
            )
        }
        @Suppress("UNCHECKED_CAST")
        return e as T
    }
    throw AssertionError(
        "Expected ${expectedType.simpleName}, but no exception was thrown",
    )
}

fun failTest(message: String): Nothing = throw AssertionFailedError(message)
