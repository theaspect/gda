package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption

class GdaCommand : CoreCliktCommand(name = "gda") {
    init {
        versionOption("0.1.0")
        subcommands(AnalyzeCommand(), McpCommand())
    }

    override fun help(context: Context) =
        "Analyze the dependency structure of a Gradle multi-module project."

    // Without a command: the help, and exit 2, wrong usage (a CI step that lost its command must not pass).
    override val invokeWithoutSubcommand = true

    override fun run() = helpWithoutCommand()
}

/** The command's help, then exit 2 when no subcommand was given. */
internal fun CoreCliktCommand.helpWithoutCommand() {
    if (currentContext.invokedSubcommand != null) return
    echo(getFormattedHelp())
    throw ProgramResult(2)
}
