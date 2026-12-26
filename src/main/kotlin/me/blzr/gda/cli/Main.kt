package me.blzr.gda.cli

import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // The Tooling API logs through SLF4J, and gda ships no provider: silence SLF4J's "no providers" warning.
    System.setProperty("slf4j.internal.verbosity", "ERROR")
    val command = GdaCommand()
    try {
        command.parse(args)
    } catch (error: CliktError) {
        // clikt-core's own main() exits through a no-op, so every error exited with 0. Exit codes are an interface:
        // 0 fine, 1 no, 2 can't tell or wrong usage.
        command.echoFormattedHelp(error)
        exitProcess(exitCode(error))
    }
}

/** The process's exit code for a command's error: a wrong usage is 2, whatever Clikt's own code says. */
internal fun exitCode(error: CliktError): Int = if (error is UsageError) 2 else error.statusCode
