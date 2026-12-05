package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.requireObject
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import me.blzr.gda.extractor.DependencyExtractor
import me.blzr.gda.render.Style
import me.blzr.gda.render.TreeRenderer
import java.io.File

/** Options shared by every `analyze` subcommand. */
data class AnalyzeOptions(
    val projectDir: File,
    val configurations: List<String>,
    /** Whether `--project` was given, so a saved run's own project may apply when it wasn't. */
    val projectGiven: Boolean = true,
)

class AnalyzeCommand : CoreCliktCommand(name = "analyze") {
    private val projectDir by option("--project", "-p", help = "Root directory of the Gradle project to analyze (default: .).")
        .file(mustExist = true, canBeFile = false)

    private val configurations by option(
        "--configurations",
        help = "Comma-separated configuration names to analyze (default: all resolvable ones).",
    ).split(",").default(emptyList())

    init {
        subcommands(TreeCommand(), RecommendCommand(), ExportCommand(), OptimizeCommand())
    }

    override fun help(context: Context) = "Analyze a Gradle project."

    override fun run() {
        val dir = projectDir ?: File(".")
        currentContext.findOrSetObject { AnalyzeOptions(dir.absoluteFile.normalize(), configurations, projectDir != null) }
    }
}

class TreeCommand : CoreCliktCommand(name = "tree") {
    private val options by requireObject<AnalyzeOptions>()

    private val color by option("--color", help = "Color the output: auto (an interactive terminal without NO_COLOR), always, never.")
        .choice("auto", "always", "never")
        .default("auto")

    override fun help(context: Context) =
        "Print each project's dependencies as one tree, tagged with the configurations that hold each edge."

    override fun run() {
        val build = DependencyExtractor().extract(options.projectDir, options.configurations)
        for (project in build.projects) {
            for ((name, message) in project.failures) {
                echo("warning: ${project.path} $name failed to resolve: $message", err = true)
            }
        }
        echo(TreeRenderer(Style(useColor())).render(build), trailingNewline = false)
    }

    private fun useColor() = when (color) {
        "always" -> true
        "never" -> false
        else -> System.console() != null && System.getenv("NO_COLOR").isNullOrEmpty()
    }
}

class RecommendCommand : CoreCliktCommand(name = "recommend") {
    override fun help(context: Context) = "Recommend dependency changes."

    override fun run() {
        echo("Not yet implemented")
    }
}

class ExportCommand : CoreCliktCommand(name = "export") {
    override fun help(context: Context) = "Export the dependency graph."

    override fun run() {
        echo("Not yet implemented")
    }
}
