package com.github.alondero.nestlin.compare

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.extension.ConditionEvaluationResult
import org.junit.jupiter.api.extension.ExecutionCondition
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.extension.ExtensionContext

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag("mesen")
@ExtendWith(RequiresMesen2Condition::class)
annotation class RequiresMesen2

class RequiresMesen2Condition : ExecutionCondition {
    override fun evaluateExecutionCondition(context: ExtensionContext): ConditionEvaluationResult {
        if (Mesen2StateCapturer.isMesen2Available()) {
            return ConditionEvaluationResult.enabled("Mesen2 found at ${Mesen2StateCapturer.getMesen2Path()}")
        }

        val resolvedPath = Mesen2StateCapturer.getMesen2Path().toAbsolutePath()
        val strict = System.getenv("NESTLIN_REQUIRE_MESEN2")
        if (!strict.isNullOrBlank()) {
            throw IllegalStateException(
                "Mesen2 required but not found at $resolvedPath (NESTLIN_REQUIRE_MESEN2 strict mode)"
            )
        }

        return ConditionEvaluationResult.disabled(
            "MESEN2 NOT AVAILABLE: resolved path $resolvedPath does not exist. " +
                "Set MESEN2_PATH (or -Dmesen2.path) to your Mesen2 executable, or set " +
                "NESTLIN_REQUIRE_MESEN2=1 to make this a hard failure instead of a skip. " +
                "Remember the Gradle daemon may hold stale env: ./gradlew --stop, then re-run."
        )
    }
}
