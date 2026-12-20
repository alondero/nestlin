package com.github.alondero.nestlin.lint

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class SaveStateStreamLintTest {

    @Test
    fun `accepts a symmetric stream`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    out.writeBoolean(enabled)
                    out.writeInt(count)
                }
                fun loadState(input: DataInput) {
                    enabled = input.readBoolean()
                    count = input.readInt()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors, equalTo(emptyList<String>()))
    }

    @Test
    fun `catches a missing read`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    out.writeBoolean(enabled)
                    out.writeInt(count)
                }
                fun loadState(input: DataInput) {
                    enabled = input.readBoolean()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("writeInt"), equalTo(true))
    }

    @Test
    fun `catches reordered fields`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    out.writeBoolean(enabled)
                    out.writeInt(count)
                }
                fun loadState(input: DataInput) {
                    count = input.readInt()
                    enabled = input.readBoolean()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("order"), equalTo(true))
    }

    @Test
    fun `catches mismatched primitive types`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    out.writeInt(count)
                }
                fun loadState(input: DataInput) {
                    count = input.readByte().toInt()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("Int"), equalTo(true))
        assertThat(errors.single().contains("Byte"), equalTo(true))
    }

    @Test
    fun `catches mismatched version guards`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput, version: Int) {
                    if (version >= 9) out.writeInt(count)
                }
                fun loadState(input: DataInput, version: Int) {
                    if (version >= 10) count = input.readInt()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("version >= 9"), equalTo(true))
        assertThat(errors.single().contains("version >= 10"), equalTo(true))
    }

    @Test
    fun `expands same-file stream helpers`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    writeActive(out)
                }
                fun loadState(input: DataInput) {
                    readActive(input)
                }
                private fun writeActive(out: DataOutput) {
                    out.writeInt(count)
                    out.writeBoolean(enabled)
                }
                private fun readActive(input: DataInput) {
                    count = input.readInt()
                    enabled = input.readBoolean()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors, equalTo(emptyList<String>()))
    }

    @Test
    fun `permits trailing legacy migration reads`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    out.writeBoolean(enabled)
                }
                fun loadState(input: DataInput, version: Int) {
                    enabled = input.readBoolean()
                    if (version == 8) {
                        input.readInt()
                    }
                }
            }
            """.trimIndent(),
        )

        assertThat(errors, equalTo(emptyList<String>()))
    }


    @Test
    fun `catches a missing nested state read`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    component.saveState(out)
                }
                fun loadState(input: DataInput) {
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("CALL:component:STATE"), equalTo(true))
    }

    @Test
    fun `catches a missing super state read`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(out: DataOutput) {
                    super.saveState(out)
                }
                fun loadState(input: DataInput) {
                }
            }
            """.trimIndent(),
        )

        assertThat(errors.size, equalTo(1))
        assertThat(errors.single().contains("CALL:super:STATE"), equalTo(true))
    }

    @Test
    fun `accepts non-standard stream parameter names`() {
        val errors = SaveStateStreamScanner.scanSource(
            """
            class Example {
                fun saveState(output: DataOutput) {
                    output.writeInt(count)
                }
                fun loadState(source: DataInput) {
                    count = source.readInt()
                }
            }
            """.trimIndent(),
        )

        assertThat(errors, equalTo(emptyList<String>()))
    }

    @Test
    fun `production save state streams are symmetric`() {
        assertThat(SaveStateStreamScanner.scanProductionTree(), equalTo(emptyList<String>()))
    }
}
