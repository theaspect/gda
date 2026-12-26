package me.blzr.gda.cli

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.parse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Exit codes are an interface: 0 fine, 1 no, 2 can't tell or wrong usage. */
class CliExitTest {
    @Test
    fun `gda without a command prints its help and exits with 2`() {
        assertEquals(2, assertThrows<ProgramResult> { GdaCommand().parse(emptyList()) }.statusCode)
    }

    @Test
    fun `a wrong option is a wrong usage, exit 2, and a program's own result keeps its code`() {
        assertEquals(2, exitCode(assertThrows<com.github.ajalt.clikt.core.UsageError> { GdaCommand().parse(listOf("--bogus")) }))
        assertEquals(1, exitCode(ProgramResult(1)))
    }

    @Test
    fun `analyze without a command does too`() {
        assertEquals(2, assertThrows<ProgramResult> { GdaCommand().parse(listOf("analyze")) }.statusCode)
    }
}
