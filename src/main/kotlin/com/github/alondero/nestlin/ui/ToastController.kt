package com.github.alondero.nestlin.ui

enum class ToastSeverity(val durationMillis: Long) {
    INFO(1_000L),
    SUBTLE(1_200L),
    ERROR(2_500L),
}

data class ToastMessage(
    val text: String,
    val severity: ToastSeverity,
    val displayUntilMillis: Long,
)

class ToastController {
    @Volatile
    private var current: ToastMessage? = null

    fun show(text: String, severity: ToastSeverity, nowMillis: Long) {
        current = ToastMessage(
            text = text,
            severity = severity,
            displayUntilMillis = nowMillis + severity.durationMillis,
        )
    }

    fun currentToast(nowMillis: Long): ToastMessage? {
        val c = current ?: return null
        if (nowMillis >= c.displayUntilMillis) {
            current = null
            return null
        }
        return c
    }

    fun clear() {
        current = null
    }
}
