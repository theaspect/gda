package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.requireObject
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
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
        subcommands(TreeCommand(), RecommendCommand(), ExportCommand(), OptimizeCommand(), AssessmentsCommand(), TestTimesCommand(), SurveyCommand(), JarCommand())
    }

    override fun help(context: Context) = "Analyze a Gradle project."

    override val invokeWithoutSubcommand = true

    override fun run() {
        val dir = projectDir ?: File(".")
        currentContext.findOrSetObject { AnalyzeOptions(dir.absoluteFile.normalize(), configurations, projectDir != null) }
        helpWithoutCommand()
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

/** A survey before the first run (Q25): committers, teams, the module hierarchy, vendors, generated code; a draft run. */
class SurveyCommand : CoreCliktCommand(name = "survey") {
    private val options by requireObject<AnalyzeOptions>()

    private val days by option("--days", help = "Days of git history to read (default 365).").int().default(365)

    private val out by option("--out", help = "Write the survey here (Markdown) instead of printing it.").file(canBeDir = false)

    override fun help(context: Context) =
        "Propose a first run configuration from the sources and the git history, without running the build."

    override fun run() {
        val text = me.blzr.gda.structure.Survey.report(me.blzr.gda.structure.Survey.read(options.projectDir, days), days)
        out?.writeText(text) ?: echo(text, trailingNewline = false)
        out?.let { echo("Survey: $it") }
    }
}

/**
 * Splitting one library jar into smaller jars, classes kept in their packages (D119): read as bytecode, its build never
 * run, so a third-party jar is safe to analyze.
 */
class JarCommand : CoreCliktCommand(name = "jar") {
    private val jar by argument(help = "The jar to analyze.").file(mustExist = true, canBeDir = false)

    private val root by option("--root", help = "The service's root package, dotted (its clients name every operation); default: the package of the jar's `*Client` interface.")

    private val uses by option("--uses", help = "Operations a user calls (`CreateModel,ListModels`), to size what it needs.").split(",").default(emptyList())

    private val out by option("--out", help = "Write the report here (Markdown) instead of printing it.").file(canBeDir = false)

    private val byResource by option("--by-resource", help = "One jar per resource (CreateModel, ListModels → Model) instead of per family (Model, ModelPackage, ModelCard… → Model).").flag()

    private val keepList by option("--keep-list", help = "Write the classes to keep for --uses at slimming level A (F039): class paths, one per line.").file(canBeDir = false)

    private val stubList by option("--stub-list", help = "With --keep-list: slimming level B, the unused operations' classes to replace by stubs written here; the keep list then leaves them out.").file(canBeDir = false)

    private val lists by option("--lists", help = "Also write each proposed jar's class list into this directory (core.txt, async.txt, family-*.txt, families.tsv).").file(canBeFile = false)

    override fun help(context: Context) = "Propose splitting a generated library jar into a core and per-family jars, sized in extracted bytes."

    override fun run() {
        val read = me.blzr.gda.structure.JarSplit.read(jar)
        val rootPackage = root?.replace('.', '/')
            ?: read.keys.filter { it.endsWith("Client") && !it.substringAfterLast('/').startsWith("Default") }.minByOrNull { it.length }?.substringBeforeLast('/')
            ?: throw com.github.ajalt.clikt.core.UsageError("No *Client class in ${jar.name}: give --root")
        val split = me.blzr.gda.structure.JarSplit.split(read, rootPackage, byResource)
        lists?.let { me.blzr.gda.structure.JarSplit.writeLists(split, it) }
        keepList?.let { file ->
            val usedOps = uses.map { it.trim().replaceFirstChar(Char::uppercase) }.filter { it.isNotEmpty() }.toSet()
            val levelA = me.blzr.gda.structure.JarSplit.keepList(read, rootPackage, usedOps)
            val stubs = if (stubList == null) emptySet() else me.blzr.gda.structure.JarSplit.stubs(read, levelA, usedOps)
            stubList?.writeText(stubs.sorted().joinToString("\n", postfix = "\n") { "$it.class" })
            stubList?.let { echo("Stub list: $it (${stubs.size} classes)") }
            val keep = levelA - stubs
            file.writeText(keep.sorted().joinToString("\n", postfix = "\n") { "$it.class" })
            echo("Keep list: $file (${keep.size} of ${read.size} classes, ${"%.1f".format(java.util.Locale.ROOT, keep.sumOf { read[it]?.size ?: 0L } / 1e6)} of ${"%.1f".format(java.util.Locale.ROOT, read.values.sumOf { it.size } / 1e6)} MB extracted)")
        }
        val text = me.blzr.gda.structure.JarSplit.report(split, jar.name, uses.map { it.trim().replaceFirstChar(Char::uppercase) }.filter { it.isNotEmpty() }.toSet())
        out?.writeText(text) ?: echo(text, trailingNewline = false)
        out?.let { echo("Report: $it") }
    }
}

/** The tests the build last ran, per module, from its JUnit reports: a change measured before and after (Q55). */
class TestTimesCommand : CoreCliktCommand(name = "test-times") {
    private val options by requireObject<AnalyzeOptions>()

    private val baseline by option("--baseline", help = "Test times written earlier (before the change), to compare with.")
        .file(mustExist = true, canBeDir = false)

    private val out by option("--out", help = "Write the times as a properties file, a later --baseline.").file(canBeDir = false)

    override fun help(context: Context) =
        "Sum the JUnit reports per module: tests, failures, seconds. Reads only; run the tests without the build cache first."

    override fun run() {
        val values = me.blzr.gda.verify.TestTimes.values(me.blzr.gda.verify.TestTimes.read(options.projectDir))
        val before = baseline?.let { file ->
            java.util.Properties().apply { file.reader().use(::load) }.let { p -> p.stringPropertyNames().associateWith { p.getProperty(it).trim().toDouble() } }
        }.orEmpty()
        echo(me.blzr.gda.verify.TestTimes.table(before, values), trailingNewline = false)
        out?.writeText(me.blzr.gda.verify.TestTimes.propertiesText(values))
    }
}

/** Takes the verdicts an agent wrote into a report into the triage file (D072), so later runs skip those moves. */
class AssessmentsCommand : CoreCliktCommand(name = "assessments") {
    private val report by argument(help = "A run's report with the agent's verdicts.").file(mustExist = true, canBeDir = false)

    private val file by option("--file", help = "The triage file (default: assessments.tsv next to the report).")
        .file(canBeDir = false)

    override fun help(context: Context) = "Record an assessed report's verdicts, so later runs skip the moves already judged."

    override fun run() {
        val target = file ?: File(report.absoluteFile.parentFile, "assessments.tsv")
        val run = report.name.substringBefore('-').substringBefore('.')
        val text = report.readText()
        val entries = me.blzr.gda.report.Assessments.harvest(text, run)
        val completed = me.blzr.gda.report.Assessments.completed(me.blzr.gda.report.Assessments.load(target), text)
        me.blzr.gda.report.Assessments.append(target, entries + completed)
        echo("Recorded ${entries.size} verdicts from $run in $target; completed ${completed.size} earlier ones with their move")
    }
}
