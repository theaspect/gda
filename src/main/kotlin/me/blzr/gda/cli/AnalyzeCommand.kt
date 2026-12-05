package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.requireObject
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.file
import me.blzr.gda.extractor.DependencyExtractor
import java.io.File

/** Options shared by every `analyze` subcommand. */
data class AnalyzeOptions(
    val projectDir: File,
    val configurations: List<String>,
)

class AnalyzeCommand : CoreCliktCommand(name = "analyze") {
    private val projectDir by option("--project", "-p", help = "Root directory of the Gradle project to analyze.")
        .file(mustExist = true, canBeFile = false)
        .default(File("."))

    private val configurations by option(
        "--configurations",
        help = "Comma-separated configuration names to analyze (default: all resolvable ones).",
    ).split(",").default(emptyList())

    init {
        subcommands(TreeCommand(), RecommendCommand(), ExportCommand())
    }

    override fun help(context: Context) = "Analyze a Gradle project."

    override fun run() {
        currentContext.findOrSetObject { AnalyzeOptions(projectDir.absoluteFile.normalize(), configurations) }
    }
}

class TreeCommand : CoreCliktCommand(name = "tree") {
    private val options by requireObject<AnalyzeOptions>()

    override fun help(context: Context) = "Print the dependency tree of each module."

    override fun run() {
        val build = DependencyExtractor().extract(options.projectDir, options.configurations)
        echo("Build: ${build.rootName}")
        for (project in build.projects) {
            echo(project.path)
            for ((name, message) in project.failures) {
                echo("  ! $name failed to resolve: $message", err = true)
            }
            for (graph in project.configurations) {
                echo("  ${graph.name}: ${graph.direct.size} direct, ${graph.all.size} total")
                for (component in graph.direct) {
                    echo("    + $component")
                }
            }
        }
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
