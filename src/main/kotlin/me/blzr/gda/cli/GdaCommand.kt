package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption

class GdaCommand : CoreCliktCommand(name = "gda") {
    init {
        versionOption("0.1.0")
        subcommands(AnalyzeCommand(), McpCommand())
    }

    override fun help(context: Context) =
        "Analyze the dependency structure of a Gradle multi-module project."

    override fun run() = Unit
}
