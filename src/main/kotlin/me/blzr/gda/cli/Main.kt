package me.blzr.gda.cli

import com.github.ajalt.clikt.core.main

fun main(args: Array<String>) {
    // The Tooling API logs through SLF4J, and gda ships no provider: silence SLF4J's "no providers" warning.
    System.setProperty("slf4j.internal.verbosity", "ERROR")
    GdaCommand().main(args)
}
