package com.github.alondero.nestlin.testutil

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError

class TestAssertsTest {


    @Test
    fun `happy path returns the throwable for further assertions`() {
        val thrown = assertThrowsWithMessage<IllegalStateException>("oops") {
            throw IllegalStateException("oops, something specific")
        }
        assertThat(thrown.message ?: "", equalTo("oops, something specific"))
    }

    @Test
    fun `matches subclasses of the expected type`() {
        val thrown = assertThrowsWithMessage<RuntimeException>("boom") {
            throw IllegalArgumentException("boom from a subclass")
        }
        assertThat(thrown::class.java.simpleName, equalTo("IllegalArgumentException"))
    }

    @Test
    fun `wrong type produces an AssertionError naming both expected and actual`() {
        val helperFailure = captureAssertionError {
            assertThrowsWithMessage<IllegalStateException>("anything") {
                throw IllegalArgumentException("different type")
            }
        }
        val message = helperFailure.message ?: ""
        assertThat(message, containsSubstring("IllegalStateException"))
        assertThat(message, containsSubstring("IllegalArgumentException"))
        assertThat(message, containsSubstring("different type"))
        assertThat(helperFailure.cause?.javaClass?.name ?: "", equalTo("java.lang.IllegalArgumentException"))
    }

    @Test
    fun `no throw produces an AssertionError naming the expected type and substring`() {
        val helperFailure = captureAssertionError {
            assertThrowsWithMessage<IllegalStateException>("would-have-said-this") {
            }
        }
        val message = helperFailure.message ?: ""
        assertThat(message, containsSubstring("IllegalStateException"))
        assertThat(message, containsSubstring("would-have-said-this"))
        assertThat(message, containsSubstring("no exception was thrown"))
    }

    @Test
    fun `message-substring mismatch reports both expected and actual`() {
        val helperFailure = captureAssertionError {
            assertThrowsWithMessage<IllegalStateException>("expected fragment") {
                throw IllegalStateException("totally different wording")
            }
        }
        val message = helperFailure.message ?: ""
        assertThat(message, containsSubstring("expected fragment"))
        assertThat(message, containsSubstring("totally different wording"))
        assertThat(helperFailure.cause?.message ?: "", equalTo("totally different wording"))
    }

    @Test
    fun `null exception message is treated as empty for the substring check`() {
        val helperFailure = captureAssertionError {
            assertThrowsWithMessage<IllegalStateException>("anything") {
                throw IllegalStateException()
            }
        }
        assertThat(helperFailure.message ?: "", containsSubstring("anything"))
    }


    @Test
    fun `failTest throws AssertionFailedError with the exact message`() {
        val thrown = captureThrowable { failTest("specific message") }
        assertThat(thrown::class.java.name, equalTo(AssertionFailedError::class.java.name))
        assertThat(thrown.message ?: "", equalTo("specific message"))
    }

    @Test
    fun `failTest return type Nothing lets the compiler treat callers as terminating`() {
        val triggerFail = false
        val result: Int = if (triggerFail) failTest("would terminate") else 42
        assertThat(result, equalTo(42))
    }


    private inline fun captureAssertionError(block: () -> Unit): AssertionError {
        try {
            block()
        } catch (e: AssertionError) {
            return e
        } catch (e: Throwable) {
            throw AssertionError("Expected AssertionError, got ${e.javaClass.name}: ${e.message}", e)
        }
        throw AssertionError("Expected AssertionError, but no exception was thrown")
    }

    private inline fun captureThrowable(block: () -> Unit): Throwable {
        try {
            block()
        } catch (e: Throwable) {
            return e
        }
        throw AssertionError("Expected a throwable, but none was thrown")
    }
}
