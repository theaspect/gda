package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.requireObject
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.enum
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
import me.blzr.gda.extractor.DependencyExtractor
import me.blzr.gda.optimize.GreedyOptimizer
import me.blzr.gda.optimize.ScoredMove
import me.blzr.gda.structure.BytecodeReader
import me.blzr.gda.structure.Depth
import me.blzr.gda.structure.StructureAdapter
import me.blzr.gda.structure.StructureCache
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.time.TimeSource

class OptimizeCommand : CoreCliktCommand(name = "optimize") {
    private val options by requireObject<AnalyzeOptions>()

    private val config by option("--config", help = "A saved run (.properties); the options below override it.")
        .file(mustExist = true, canBeDir = false)

    private val depth by option("--depth", help = "How deep to look: module (fast) or package.")
        .enum<Depth> { it.name.lowercase() }

    private val include by option("--include", help = "Only this project and the projects it depends on, e.g. :app.")

    private val freeze by option("--freeze", help = "Comma-separated projects whose classes stay put, e.g. vendor or generated code.")
        .split(",")

    private val maxMoves by option("--max-moves", help = "Stop after this many moves (default 50).").int()

    private val refresh by option("--refresh", help = "Read the project again instead of using the cached read.").flag()

    override fun help(context: Context) =
        "Recommend class moves between modules (and packages) that make the structure cheaper. Compiles the projects."

    override fun run() {
        val saved = config?.let(RunConfig::load) ?: RunConfig()
        val run = saved.copy(
            project = if (options.projectGiven || saved.project == null) options.projectDir else saved.project,
            include = include ?: saved.include,
            freeze = freeze ?: saved.freeze,
            depth = depth ?: saved.depth,
            maxMoves = maxMoves ?: saved.maxMoves,
        )
        val projectDir = checkNotNull(run.project)
        echo("Run configuration:")
        run.describe().forEach { echo("  $it") }

        val clock = TimeSource.Monotonic.markNow()
        val cache = StructureCache.fileFor(projectDir, run.include)
        val (projects, bytecode) = if (cache.isFile && !refresh) {
            progress("using the cached read $cache (from ${java.time.Instant.ofEpochMilli(cache.lastModified())}); --refresh reads again")
            StructureCache.load(cache)
        } else {
            read(projectDir, run.include).also { (projects, bytecode) ->
                StructureCache.save(cache, projects, bytecode)
                progress("cached the read in $cache")
            }
        }
        val structure = StructureAdapter.problem(projects, bytecode, run.depth, run.freeze.toSet(), run.skipGenerated)
        val problem = structure.problem
        echo(
            "${projects.size} projects, ${problem.atoms.size} classes, ${problem.edges.size} edges " +
                "(${structure.references} references); read in ${clock.elapsedNow()}",
        )

        val result = GreedyOptimizer(maxMoves = run.maxMoves, progress = ::progress).optimize(problem, run.cost)
        echo("Cost ${format(result.startCost)} -> ${format(result.endCost)} in ${result.moves.size} moves; total ${clock.elapsedNow()}")
        result.moves.forEachIndexed { i, move -> echo("${i + 1}. ${describe(move, run.depth)}") }
    }

    /** Extracts, compiles and reads [include] and the projects it depends on. Runs the target's build. */
    private fun read(projectDir: java.io.File, include: String?): Pair<List<me.blzr.gda.model.ProjectInfo>, Map<String, me.blzr.gda.structure.Bytecode>> {
        val extractor = DependencyExtractor()
        progress("extracting the dependency graph of $projectDir")
        val build = extractor.extract(projectDir, listOf("compileClasspath"))
        val projects = StructureAdapter.selectProjects(build, include).filter { it.classesDirs.isNotEmpty() }
        progress("compiling ${projects.size} projects")
        extractor.compile(projectDir, projects.map { it.path })
        val bytecode = projects.withIndex().associate { (i, project) ->
            progress("reading bytecode ${i + 1}/${projects.size}: ${project.path}")
            project.path to BytecodeReader.read(project.classesDirs)
        }
        return projects to bytecode
    }

    /** A timestamped line on stderr, so it doesn't mix with the results. */
    private fun progress(message: String) = echo("[${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)}] $message", err = true)

    private fun describe(move: ScoredMove, depth: Depth): String {
        val what = when {
            move.level > 0 -> "package ${move.nodes.single().substringAfter('/')}"
            move.nodes.size == 1 -> move.nodes.single()
            else -> "${move.nodes.size} classes (${move.nodes.sorted().take(3).joinToString()}${if (move.nodes.size > 3) ", ..." else ""})"
        }
        val from = move.from.values.toSet().joinToString()
        val kind = if (move.level == 0 && depth == Depth.PACKAGE) "package" else "module"
        val to = if (move.created.isEmpty()) move.to else "a new $kind ${move.to}"
        return "move $what from $from to $to  delta ${format(move.delta)}"
    }

    private fun format(value: Double) = "%.1f".format(Locale.ROOT, value)
}
