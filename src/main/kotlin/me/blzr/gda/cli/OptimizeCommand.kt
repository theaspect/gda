package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.core.requireObject
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.enum
import com.github.ajalt.clikt.parameters.types.file
import com.github.ajalt.clikt.parameters.types.int
import me.blzr.gda.extractor.DependencyExtractor
import me.blzr.gda.optimize.Checkpoint
import me.blzr.gda.optimize.GreedyOptimizer
import me.blzr.gda.optimize.ScoredMove
import me.blzr.gda.structure.BytecodeReader
import me.blzr.gda.structure.DeadCode
import me.blzr.gda.structure.Depth
import me.blzr.gda.optimize.Metrics
import me.blzr.gda.report.MoveReport
import me.blzr.gda.structure.RepositoryReads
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

    private val tryMoves by option(
        "--try",
        help = "A move to price at the start, as a report's move key (`0|a.B#2|=:core`); repeatable. Prints its delta and terms.",
    ).multiple()

    private val report by option(
        "--report",
        help = "Write a Markdown report explaining each move (default: next to --config, as <name>.report.md).",
    ).file(canBeDir = false)

    private val resume by option("--resume", help = "Continue from the run's checkpoint instead of starting over.").flag()

    private val refresh by option("--refresh", help = "Read the project again instead of using the cached read.").flag()

    private val metrics by option(
        "--metrics",
        help = "Only count plain metrics of the build as it is (D070) and write them next to --config, as <name>.metrics.properties.",
    ).flag()

    private val baseline by option("--baseline", help = "Metrics written earlier (say, on main), to compare with.")
        .file(mustExist = true, canBeDir = false)

    private val metricsFile by option(
        "--metrics-file",
        help = "Where --metrics writes (default: <run>.metrics.properties next to --config); say, a worktree's own file.",
    ).file(canBeDir = false)

    private val expect by option(
        "--expect",
        help = "A fingerprint to reproduce (a report or its .fingerprint file, RS2): says whether this run reached the same moves.",
    ).file(mustExist = true, canBeDir = false)

    private val applyMoves by option(
        "--apply",
        help = "Apply these moves of the run (numbers as in the report, `1,2`) to the checkout, which must be a clean git " +
            "worktree (D189): files moved, a new module's skeleton, dependencies; the rest as a checklist.",
    ).split(",")

    private val moduleNames by option(
        "--module-name",
        help = "A name for a module a move creates, as `new-1=:poi-metafile`; repeatable. Default: the run's name for it.",
    ).multiple()

    private val assessments by option(
        "--assessments",
        help = "The triage file of moves judged before (D072; default: assessments.tsv next to --config).",
    ).file(canBeDir = false)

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
        // RS2: a fingerprint to reproduce must be one, checked before the search rather than after it.
        expect?.let { if (me.blzr.gda.report.Reproduction.read(it).isEmpty()) throw com.github.ajalt.clikt.core.UsageError("${it.path} holds no fingerprint (start, end and move lines)") }
        // RS2: the commit this run reads, against the one the configuration was shared for.
        val targetCommit = me.blzr.gda.report.Reproduction.commit(projectDir)
        if (run.targetCommit.isNotBlank() && targetCommit?.startsWith(run.targetCommit) != true) {
            progress("the checkout is at ${targetCommit ?: "no git commit"}, the configuration names ${run.targetCommit}: results may differ")
        }

        pythonExecutable = run.pythonExecutable
        pythonModules = run.pythonModules
        val python = me.blzr.gda.python.PythonReader.isPythonProject(projectDir)
        val clock = TimeSource.Monotonic.markNow()
        // The whole build is read: projects outside the include still use classes that might move.
        val read = cachedRead(projectDir)
        val baseDir = config?.absoluteFile?.parentFile ?: java.io.File(".")
        // The team's other repositories (D087): each read as a build of its own (it runs their build scripts), cached apart.
        val repositoryDirs = run.repositories.mapValues { (_, path) -> java.io.File(baseDir, path).normalize() }
        val targetPaths = read.projects.map { it.path }
        val otherReads = repositoryDirs.mapValues { (name, dir) ->
            RepositoryReads.prefixed(name, cachedRead(dir), targetPaths, run.repositoryGroups[name])
        }
        val imports = otherReads.mapValues { (name, other) ->
            RepositoryReads.importedBy(other, targetPaths).also { progress("repository $name: ${other.projects.size} projects; imports ${it.sorted().joinToString()}") }
        }
        // Everything below reads the merged builds: R044's reach showed the sibling's projects without dependencies when
        // only its projects and bytecode were merged in.
        val merged = RepositoryReads.merge(read, otherReads.values.toList())
        val (projects, bytecode) = merged
        // PY9: a flat layout's packages sit at the project's root; the history keys their files by their own path.
        me.blzr.gda.history.Git.pythonPackages = if (!python) emptySet() else
            read.bytecode.values.flatMap { it.sources.values }.map { it.substringBefore('/') }.toSet()
        // The change history is read fresh each run: it is quick, and it moves on with the target.
        // A fixed window's end makes the history, and so the run, the same after new commits (D134).
        me.blzr.gda.history.Git.until = run.historyUntil.takeIf { it.isNotBlank() }?.let(java.time.OffsetDateTime::parse)
        // A project outside git has no history: the run goes on without it (SB7, R135: a copy without `.git` aborted here).
        val historyDays = if (run.historyDays > 0 && !me.blzr.gda.history.Git.isRepository(projectDir)) {
            progress("$projectDir is not a git repository: no history read (change frequency, teams, co-change, commit messages)")
            0
        } else run.historyDays
        val history = if (historyDays > 0 && (run.cost.rebuildWeight != 0.0 || metrics)) {
            me.blzr.gda.history.ChangeMetrics.named(run.historyMetric).read(projectDir, historyDays).also {
                progress("read ${it.size} changed source files from $historyDays days of git history (${run.historyMetric})")
            }
        } else emptyMap()
        val ownership = if (run.teams.isNotEmpty() && (run.cost.teamWeight != 0.0 || metrics) && historyDays > 0) {
            me.blzr.gda.history.TeamOwnership.read(projectDir, historyDays, run.teams).also {
                progress("read team ownership of ${it.size} source files (${run.teams.keys.joinToString()})")
            }
        } else emptyMap()
        // A consumer's copies of the target's classes (D068): identical ones are classes it takes from the target.
        val copies = run.consumerCopies.mapValues { (name, path) ->
            me.blzr.gda.structure.Copies.find(projectDir, java.io.File(baseDir, path).normalize()).also { found ->
                progress("$name holds ${found.size} files at the target's paths, ${found.count { it.identical }} identical")
            }
        }
        val classesOfSource = bytecode.values.flatMap { read -> read.sources.map { (cls, source) -> source to cls } }
            .groupBy({ it.first }, { it.second })
        val consumers = (run.consumers.keys + copies.keys).associateWith { name ->
            run.consumers[name].orEmpty() + copies[name].orEmpty().filter { it.identical }.flatMap { classesOfSource[it.key].orEmpty() }
        }
        val coChange = if (historyDays > 0 && (run.cost.coChangeWeight != 0.0 || metrics)) {
            me.blzr.gda.history.CoChange.read(projectDir, historyDays, run.coChangeMaxFiles).filterValues { it >= run.coChangeMin }.also {
                progress("read ${it.size} pairs of source files changed together at least ${run.coChangeMin} times")
            }
        } else emptyMap()
        // Commit subjects: tasks (D073) and fixes (D074); one quick log, read whenever there is history.
        val messages = if (historyDays > 0) me.blzr.gda.history.CommitMessages.read(projectDir, historyDays) else emptyList()
        val tasks = if (run.cost.featureScatterWeight != 0.0 || metrics) {
            me.blzr.gda.history.CommitMessages.tasks(messages, Regex(run.taskPattern)).also {
                progress("read ${it.size} tasks from ${messages.size} commit subjects")
            }
        } else emptyMap()
        val fixes = me.blzr.gda.history.CommitMessages.fixes(messages, Regex(run.fixPattern))
        // Inlined constants' uses, from the sources (D075): the bytecode can't show them. Across repositories too (D087).
        // A Python project has no JVM sources: walking its tree for them (vendored native code too) only costs time (PY10).
        val texts = (if (python) emptyMap() else me.blzr.gda.structure.InlinedConstants.texts(projectDir)) + repositoryDirs.flatMap { (name, dir) ->
            me.blzr.gda.structure.InlinedConstants.texts(dir).map { (key, text) -> "$name:$key" to text }
        }
        val constantUses = me.blzr.gda.structure.InlinedConstants.find(texts, classesOfSource)
            .also { progress("read ${it.size} uses of inlined constants from the sources") }
        // Another repository's copies of the target's classes (D068, D087): an identical one ties the original to it.
        val repositoryCopies = repositoryDirs.mapValues { (name, dir) ->
            me.blzr.gda.structure.Copies.find(projectDir, dir).also { found ->
                progress("repository $name holds ${found.size} files at the target's paths, ${found.count { it.identical }} identical")
            }
        }
        val copyUses = repositoryCopies.flatMap { (name, found) ->
            found.filter { it.identical }.flatMap { classesOfSource[it.key].orEmpty() }.mapNotNull { cls ->
                otherReads.getValue(name).bytecode.entries.firstOrNull { cls in it.value.classes }?.let { it.key to cls }
            }
        }
        val repositoryOf = otherReads.flatMap { (name, other) -> other.projects.map { it.path to name } }.toMap()
        // M1 (D101): classes doing unrelated things, split into one atom per method group; entry points and frozen code aside.
        // Groups of three methods or more, at most four parts a class: smaller groups stay in the class (R052: 2 369
        // parts from 306 classes slowed the search and split nothing worth it).
        // D107: types split apart for security are never split again.
        val guarded = me.blzr.gda.structure.Guarded(run.guarded)
        // A Python file's halves are small (a summary and its helper): groups of two there (PY16).
        val splits: MutableMap<String, List<Set<String>>> = if (!run.splitClasses) mutableMapOf() else me.blzr.gda.structure.Cohesion.find(bytecode, minMethods = if (python) 2 else 3)
            .filter { split -> !guarded.of(split.cls) && run.freeze.none { frozen -> bytecode[frozen]?.classes?.contains(split.cls) == true } }
            .associate { split -> split.cls to split.groups.take(4).map { it.methods.toSet() } }
            .also { progress("split ${it.size} classes into ${it.values.sumOf { groups -> groups.size }} parts (M1)") }
            .toMutableMap()
        // PY16c: a Python file's members a lower layer uses, with what they use, a part of its own; over a cohesion split.
        val userSplits = if (!python || !run.splitClasses) emptyMap() else me.blzr.gda.structure.UserSplits.find(bytecode, run.layers)
            .filterKeys { file -> !guarded.of(file) && run.freeze.none { frozen -> bytecode[frozen]?.classes?.contains(file) == true } }
            .also { progress("split ${it.size} files by their users in a lower layer (PY16c): ${it.keys.sorted().joinToString()}") }
        for ((file, split) in userSplits) splits[file] = split.groups
        // PY16b: a Python file's function alone importing a layer up, a part of its own; it wins over a cohesion split.
        val importSplits = if (!python || !run.splitClasses) emptyMap() else me.blzr.gda.structure.ImportSplits.find(bytecode, run.layers)
            .filterKeys { file -> !guarded.of(file) && run.freeze.none { frozen -> bytecode[frozen]?.classes?.contains(file) == true } }
            .also { progress("split ${it.size} files by an upward import (PY16b)") }
        for ((file, split) in importSplits) splits[file] = split.groups
        // PY21: a part's function whose statements divide between its upward import and the file's own members.
        val moduleOfFile = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        val phases = me.blzr.gda.structure.SplitPhase.find(importSplits, read.statements, moduleOfFile::get)
        // M1b (D103): core classes split by vendor; such a split wins over a cohesion one for its class.
        // Classes of API (contract) modules aside: their methods are a contract.
        val apiModules = run.apiModules.toSet().ifEmpty { projects.map { it.path }.filter { it.endsWith("-api") }.toSet() }
        val vendorSplits = if (!run.splitVendors || run.vendors.isEmpty) emptyMap() else me.blzr.gda.structure.VendorSplits.find(bytecode, { run.vendors.ofClass(it) })
            .filterKeys { cls -> !guarded.of(cls) && (run.freeze + apiModules).none { module -> bytecode[module]?.classes?.contains(cls) == true } }
            .also { progress("split ${it.size} core classes by vendor (M1b)") }
        for ((cls, split) in vendorSplits) splits[cls] = split.groups
        // Q64 (D104): interfaces split by their clients into role interfaces.
        if (run.splitInterfaces) {
            val roles = me.blzr.gda.structure.InterfaceSplits.find(bytecode)
                .filterKeys { cls -> !guarded.of(cls) && run.freeze.none { frozen -> bytecode[frozen]?.classes?.contains(cls) == true } }
            progress("split ${roles.size} interfaces by their clients (Q64)")
            for ((iface, groups) in roles) splits.putIfAbsent(iface, groups)
        }
        // An import split's part takes the label of the vendor module its import reaches (M1b's rule, PY16b).
        val splitVendors = vendorSplits.mapValues { it.value.vendors } + importSplits.mapNotNull { (file, split) ->
            val vendors = split.to.map { run.vendors.ofModule(it).singleOrNull() }
            if (vendors.all { it == null }) null else file to listOf(null) + vendors
        }.toMap()
        // What each split makes change: callers and tests (D102).
        val testReferences = merged.testReferences.values.flatten()
        val splitScopes = splits.mapValues { (cls, groups) -> me.blzr.gda.structure.SplitScope.of(cls, groups, bytecode, testReferences) }
        val outOfScope = read.outOfScope(run.include)
        if (outOfScope.isNotEmpty()) progress("frozen as outside ${run.include}: ${outOfScope.sorted().joinToString()}")
        val frozen = run.freeze.toSet() + outOfScope
        // A Python package's __init__ is the package itself: it can't move as a file, only with a renamed package (D154).
        val pinned = run.pin.toSet() + if (python) bytecode.values.flatMap { it.classes }.filter { it.endsWith(".__init__") } else emptyList()
        // Tables (D084) and which classes write and read each (ED1a, D176): the effects term's input (ED1c) and its report.
        val tableSources = if (python) emptyList() else me.blzr.gda.structure.TableOwnership.files(projectDir)
        val tables = me.blzr.gda.structure.TableOwnership.find(tableSources)
        // Another repository's database is its own: a table of the same name there is another table (D179).
        val effects = me.blzr.gda.structure.Effects.find(bytecode, tableSources, tables, repositoryOf.keys)
        // SL1: the providers registered for ServiceLoader, which no class refers to (D186).
        val services = if ((run.services || run.consumerServices.isNotEmpty()) && !python) me.blzr.gda.structure.Services.read(projects, projectDir) else emptyList()
        if (services.isNotEmpty()) progress("service providers: ${services.size} in ${services.map { it.project }.distinct().size} module(s)")
        val structure = StructureAdapter.problem(
            projects, bytecode, run.depth, frozen, run.skipGenerated, pinned, run.vendors, merged.dependsOn,
            merged.libraries, run.entry.takeIf { run.pinEntryPoints }, run.applications.toSet().takeIf { it.isNotEmpty() },
            run.wraps, merged.testUses, run.pinUnplaceable, run.apiModules.toSet().takeIf { it.isNotEmpty() },
            history, merged.testProjects, ownership, coChange, tasks, constantUses, consumers, run.consumerModules, run.consumerForbid,
            repositoryOf, imports, run.repositoryForbid, copyUses, run.pinAnnotations.toSet(), splits, splitScopes, splitVendors, run.extractContracts,
            tolerateCycles = python,
            deferredWeight = run.deferredImportWeight,
            typeOnlyWeight = run.typeOnlyImportWeight,
            layers = run.layers,
            forbid = run.forbid,
            effects = effects,
            closed = run.closed.toSet(),
            services = services,
            consumerServices = run.consumerServices.mapValues { it.value.toSet() },
            utilityFanIn = run.utilityFanIn,
            pairPullCap = run.pairPullCap,
            compatibleMoves = run.compatibleMoves,
            tables = tables,
            repositoryTables = me.blzr.gda.structure.Effects.repositories(tableSources).mapNotNull { (repository, entity) ->
                tables.firstOrNull { it.entity == entity }?.let { repository to it.name }
            }.toMap(),
            // A pin on a Python file keeps the file; the part a user or import split extracts is a new file (PY16c).
            extractable = (userSplits.keys + importSplits.keys).filterNot { it.endsWith(".__init__") }.toSet(),
        )
        if (run.vendors.fromContent) progress("vendor labels from content: ${structure.relabelled.size} classes relabelled")
        val problem = structure.problem.let { p ->
            val apps = p.applications
            if (!run.declaredDependencies || apps == null) return@let p
            // The target's own build files: a stale declaration keeps its module on the classpath whatever moves (Q86).
            val d = me.blzr.gda.structure.DeclaredDependencies
            val groups = p.groups.map { it.id }.toSet()
            val declared = d.declared(projectDir, read.projects.map { it.path })
            val used = d.used(read.bytecode)
            // One used through its `api` exports holds only while that use lasts (R079).
            val reexported = d.reexported(declared, used).filterKeys { (from, to) -> from in groups && to in groups }
            val stale = (d.stale(declared, used) - reexported.keys).filter { (from, to) -> from in groups && to in groups }.toSet()
            progress("stale project declarations on the classpaths: ${stale.size}; used through re-exports: ${reexported.size}")
            p.copy(applications = apps.copy(declaredArcs = stale, reexportArcs = reexported))
        }
        unlayered(problem).takeIf { it.isNotEmpty() }?.let { groups ->
            progress("in no layer, so above them all and every reference into them upward (D153): ${groups.take(10).joinToString(", ")}" +
                if (groups.size > 10) " and ${groups.size - 10} more" else "")
        }
        problem.applications?.consumerForbidden?.forEach { (consumer, atoms) -> progress("$consumer can't load ${atoms.size} classes") }
        problem.applications?.let { progress("applications: ${it.groups.sorted().joinToString()}") }
        if (metrics) {
            val moduleLevel = problem.levels.indexOfFirst { it.name == "module" }
            val values = Metrics.compute(me.blzr.gda.optimize.Layout(problem, run.cost), moduleLevel, run.modulePackages, run.packageDepth, run.vendors.keywords.values.flatten().toSet()) +
                me.blzr.gda.structure.LibraryWeight.metrics(libraryWeight(read, run.entry))
            val before = baseline?.let { file ->
                java.util.Properties().apply { file.reader().use(::load) }.let { p -> p.stringPropertyNames().associateWith { p.getProperty(it).trim().toDouble() } }
            }
            echo(Metrics.table(before ?: emptyMap(), values, "Baseline", "Now"))
            val out = metricsFile ?: config?.let { java.io.File(it.absoluteFile.parentFile, "${it.nameWithoutExtension}.metrics.properties") }
            require(out == null || baseline == null || out.absoluteFile != baseline!!.absoluteFile) {
                "--metrics would overwrite its own --baseline $out: give --metrics-file"
            }
            out?.writeText(values.entries.joinToString("\n", postfix = "\n") { (key, value) -> "$key = ${Metrics.format(value)}" })
            out?.let { echo("Metrics: $it") }
            return
        }
        // What the starting cost is made of, so a jump between runs needs no investigation (R043).
        val startLayout = me.blzr.gda.optimize.Layout(problem, run.cost)
        startLayout.breakdown().filterValues { kotlin.math.abs(it) >= 0.5 }.forEach { (term, value) ->
            progress("start cost $term = ${format(value)}")
        }
        // A Python project's packages may import each other (D148): its module cycles, which no move may add to.
        for (constraint in problem.constraints.filterIsInstance<me.blzr.gda.optimize.Constraint.AcyclicAt>().filter { it.tolerateExisting }) {
            startLayout.cyclicGroups(constraint.level).forEach { progress("a module cycle at the start: ${it.joinToString(" ⇄ ")}") }
        }
        // A move asked about (an assessment's "why not this one?"): its delta and terms at the start, or what forbids it.
        for (spec in tryMoves) {
            if (spec.startsWith("generator:")) {
                val (name, containing) = spec.substringAfter(':').split(':', limit = 2).let { it[0] to it.getOrNull(1) }
                tryGenerator(name, containing, startLayout)
                continue
            }
            val move = me.blzr.gda.report.Assessments.decode(spec)
            val unknown = move?.takeIf { it.level == 0 }?.nodes.orEmpty().filter { it !in problem.atoms }
            when {
                move == null -> progress("try $spec: not a move key (level|atoms|=target)")
                unknown.isNotEmpty() -> progress("try $spec: no such class or part: ${unknown.joinToString()}")
                !startLayout.allows(move) -> progress("try $spec: forbidden, ${startLayout.violation(move) ?: "a constraint"}")
                else -> progress(
                    "try $spec: delta ${format(startLayout.delta(move))} (" + startLayout.breakdownDelta(move)
                        .filter { (term, value) -> ' ' !in term && kotlin.math.abs(value) >= 0.05 }.entries.sortedBy { it.value }
                        .joinToString { "${it.key} ${if (it.value > 0) "+" else ""}${format(it.value)}" } + ")",
                )
            }
        }
        echo(
            "${projects.size} projects, ${problem.atoms.size} classes, ${problem.edges.size} edges " +
                "(${structure.references} references); read in ${clock.elapsedNow()}",
        )

        val checkpoint = java.io.File(
            System.getProperty("user.home"),
            ".gda/checkpoints/${config?.nameWithoutExtension ?: projectDir.name}.tsv",
        )
        val resumed = if (resume && checkpoint.isFile) Checkpoint.load(checkpoint) else emptyList()
        if (resume && resumed.isEmpty()) progress("no checkpoint at $checkpoint; starting over")
        val optimizer = GreedyOptimizer(
            maxMoves = run.maxMoves,
            progress = ::progress,
            resumeFrom = resumed,
            onMove = { moves -> if (run.checkpointEvery > 0 && moves.size % run.checkpointEvery == 0) Checkpoint.save(checkpoint, moves) },
            verifyEvery = run.verifyEvery,
            threads = run.threads.takeIf { it > 0 } ?: Runtime.getRuntime().availableProcessors(),
            minGain = run.minGain,
        )
        val result = optimizer.optimize(problem, run.cost)
        // A look at the start alone (`--max-moves 0`) keeps the last real run's checkpoint (R079's was emptied by one).
        if (run.checkpointEvery > 0 && result.moves.isNotEmpty()) Checkpoint.save(checkpoint, result.moves.map { it.move })
        echo("Cost ${format(result.startCost)} -> ${format(result.endCost)} in ${result.moves.size} moves; total ${clock.elapsedNow()}")
        result.moves.forEachIndexed { i, move -> echo("${i + 1}. ${describe(move, run.depth)}") }
        // RS2: the result's fingerprint, compared with the one to reproduce.
        // M8: per planned consumer, the fewest references holding a subtree of a module it drags (D197), each one's kind
        // read from the bytecode and the subtree's move planned (D200); their numbers join the fingerprint.
        val exposures = HashMap<Pair<String, String>, me.blzr.gda.structure.Exposure>()
        for (read in bytecode.values) for ((pair, level) in read.exposures) exposures.merge(pair, level) { a, b -> maxOf(a, b) }
        // An atom's class files' bytes (D201): its class's, shared evenly among the atoms a class splits into.
        val classBytes = bytecode.values.flatMap { it.classBytes.entries }.associate { it.key to it.value }
        val atomsOfClass = problem.atoms.keys.groupingBy { it.substringBefore('@').substringBefore('#') }.eachCount()
        val atomBytes = { atom: String -> atom.substringBefore('@').substringBefore('#').let { c -> (classBytes[c] ?: 0L) / (atomsOfClass[c] ?: 1) } }
        val cuts = me.blzr.gda.optimize.Cuts.find(problem, exposure = { from, to -> exposures[from to to] }, bytes = atomBytes)
        val needed = problem.applications?.consumers.orEmpty().associateWith { MoveReport.needed(problem, it) }
        val needs = needed.entries.associate { (consumer, classes) -> consumer.substringAfter(':') to classes.size }
        val needBytes = needed.mapValues { (_, classes) -> classes.size to classes.sumOf(atomBytes) }
        val fingerprint = me.blzr.gda.report.Reproduction.fingerprint(result) + me.blzr.gda.report.Reproduction.consumers(needs, cuts)
        val expected = expect?.let { it.path to me.blzr.gda.report.Reproduction.read(it) }
        // A run that doesn't reproduce its fingerprint exits with 1 once the report is written: CI and scripts read the code.
        var notReproduced = false
        if (expected != null) {
            val differences = me.blzr.gda.report.Reproduction.compare(expected.second, fingerprint)
            notReproduced = differences.isNotEmpty()
            if (differences.isEmpty()) echo("Reproduced: the fingerprint matches ${expected.first}")
            else { echo("Not reproduced: ${differences.size} line(s) differ from ${expected.first}"); differences.forEach { echo("  $it") } }
        }
        applyMoves?.let { numbers ->
            applyToCheckout(numbers.map { it.trim().toInt() }, problem, result, projects, bytecode, services, run, projectDir, config)
        }
        val reproductionSection = me.blzr.gda.report.Reproduction.section(
            run.targetRepository, run.targetCommit, targetCommit, historyDays, run.historyUntil, fingerprint, expected,
        )

        val reportFile = report ?: config?.let { java.io.File(it.absoluteFile.parentFile, "${it.nameWithoutExtension}.report.md") }
        if (reportFile != null) {
            progress("writing the report")
            val moduleLevel = problem.levels.indexOfFirst { it.name == "module" }
            val title = "Structure report: ${config?.nameWithoutExtension ?: projectDir.name}"
            val start = me.blzr.gda.optimize.Layout(problem, run.cost)
            val moduleOf = { cls: String -> start.ancestorOf(cls, moduleLevel) }
            val dead = DeadCode.find(problem, bytecode, run.entry, pinned, read.testUses.values.flatMapTo(HashSet()) { it.keys },
                providers = services.map { it.provider }.toSet())
            val cutSection = me.blzr.gda.optimize.Cuts.section(cuts, needBytes)
            val serviceSection = me.blzr.gda.structure.Services.section(services,
                me.blzr.gda.structure.Services.loaders(bytecode, services.map { it.service }.toSet()), structure.serviceProviders)
            val deadSection = DeadCode.section(dead, moduleOf, run.freeze.toSet(), problem)
            val injectionSection = MoveReport.injectionSection(problem, moduleOf)
            val cycleSection = me.blzr.gda.structure.ModuleCycles.section(me.blzr.gda.structure.ModuleCycles.find(bytecode)) +
                me.blzr.gda.optimize.PackageCycles.section(me.blzr.gda.optimize.PackageCycles.find(problem, moduleOf)) +
                me.blzr.gda.structure.Layering.section(me.blzr.gda.structure.Layering.find(bytecode, run.layers), run.layers)
            // Generated code (frozen) and entry points (a controller's actions are independent by design) aside.
            val notToSplit = problem.applications?.entryPoints.orEmpty().map { it.substringBefore('@') }.toSet() +
                bytecode.filterKeys { it in run.freeze }.values.flatMap { it.classes }
            val cohesionSection = me.blzr.gda.structure.Cohesion.section(me.blzr.gda.structure.Cohesion.find(bytecode, exclude = notToSplit))
            // PY10: the sections reading JVM sources and Gradle files walk the whole tree (vendored native code too) to
            // find none in a Python project: skipped there.
            val tableSection = me.blzr.gda.structure.TableOwnership.section(tables) +
                me.blzr.gda.structure.Effects.section(me.blzr.gda.structure.Effects.byTable(effects, tables))
            // The target's own build files only: another repository's are its own.
            val dependencySection = if (python) "" else me.blzr.gda.structure.DeclaredDependencies.let { d ->
                val paths = read.projects.map { it.path }
                d.section(d.compare(d.declared(projectDir, paths), d.used(read.bytecode), d.imports(projectDir, read.bytecode, paths)))
            }
            val withinSection = if (python) "" else me.blzr.gda.structure.Copies.withinSection(me.blzr.gda.structure.Copies.within(projectDir), projectDir)
            val projectOfSource = bytecode.flatMap { (project, read) -> read.sources.values.map { it to project } }.toMap()
            val knowledge = if (historyDays > 0) {
                me.blzr.gda.history.Authors.section(me.blzr.gda.history.Authors.read(projectDir, historyDays), projectOfSource::get)
            } else ""
            val copySections = copies.map { (name, found) ->
                me.blzr.gda.structure.Copies.section(name, found, projectOfSource::get, run.consumerModules[name].orEmpty().toSet())
            } + repositoryCopies.map { (name, found) ->
                me.blzr.gda.structure.Copies.section(name, found, projectOfSource::get, imports[name].orEmpty())
            }
            // A class's source text, for the triage key: its file under any source root of the target.
            val sourceOfClass = bytecode.values.flatMap { read -> read.sources.entries }.associate { it.key to it.value }
            // A Python file's path is relative to its source root (`src/` or the project): read it there, not by
            // walking the JVM source roots (PY10). Without it every triage key had empty sources (R103).
            val sourceFiles by lazy {
                if (!python) me.blzr.gda.structure.Copies.sources(projectDir)
                else sourceOfClass.values.associateWith { path ->
                    listOf(java.io.File(projectDir, "src/$path"), java.io.File(projectDir, path)).filter { it.isFile }.take(1)
                }
            }
            val repositorySources = repositoryDirs.mapValues { (_, dir) -> lazy { me.blzr.gda.structure.Copies.sources(dir) } }
            val sourceOf = { atom: String ->
                sourceOfClass[StructureAdapter.classOf(atom)]?.let { key ->
                    // Another repository's source file is named `<repository>:<path>` (D087).
                    val repository = key.substringBefore(':', "")
                    val files = if (repository.isEmpty()) sourceFiles[key] else repositorySources[repository]?.value?.get(key.substringAfter(':'))
                    files?.joinToString("\u0000") { it.readText() }
                }
            }
            // Public classes only their module uses (K3): entry points, beans and frozen code aside.
            val frozenAtoms = problem.atoms.filterValues { group -> run.freeze.any { group == it || group.startsWith("$it/") } }.keys
            // In a one-module build every class is "only its module's" (R128: 72 of 73): the section says nothing.
            val severalModules = problem.atoms.keys.asSequence().map(moduleOf).distinct().take(2).count() > 1
            val moduleLocalSection = if (!severalModules) "" else me.blzr.gda.structure.ModuleLocal.let { k ->
                k.section(k.find(problem, moduleOf, problem.applications?.entryPoints.orEmpty() + problem.applications?.beans.orEmpty() + frozenAtoms) { atom ->
                    sourceOfClass[StructureAdapter.classOf(atom)]?.let { key ->
                        val repository = key.substringBefore(':', "")
                        val files = if (repository.isEmpty()) sourceFiles[key] else repositorySources[repository]?.value?.get(key.substringAfter(':'))
                        files?.firstOrNull()?.let { it.readText() to key.endsWith(".java") }
                    }
                })
            }
            // Toward a vendor-neutral core (Q34): classes that know several vendors, contracts vendors stub.
            val textOf = { cls: String ->
                sourceOfClass[cls]?.let { key ->
                    val repository = key.substringBefore(':', "")
                    val files = if (repository.isEmpty()) sourceFiles[key] else repositorySources[repository]?.value?.get(key.substringAfter(':'))
                    files?.firstOrNull()?.readText()
                }
            }
            val implementations = bytecode.values.flatMap { read -> read.references.filter { it.kind == me.blzr.gda.structure.ReferenceKind.INHERIT } }
                .filter { it.fromClass != it.toClass }.groupBy({ it.toClass }, { it.fromClass }).mapValues { it.value.toSet() }
            val extensionSection = me.blzr.gda.structure.ExtensionPoints.let { e ->
                e.section(e.switches(problem, moduleOf), e.wide(implementations, { run.vendors.ofClass(it) }, textOf))
            }
            // Q65: references a class's interface would serve, and the module dependencies narrowing would remove.
            val classModule = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
            val narrowings = me.blzr.gda.structure.NarrowTypes.find(bytecode)
            val narrowSection = me.blzr.gda.structure.NarrowTypes.let { n -> n.section(narrowings, n.removals(bytecode, narrowings, classModule::get)) }
            val guardedSection = guarded.section(bytecode, narrowings)
            // F10: what string ids hold, from where their values come, the target's classes only.
            val generatedOrFrozen = read.bytecode.filterKeys { it in run.freeze }.values.flatMapTo(HashSet()) { it.classes } +
                read.bytecode.values.flatMap { it.annotations.filterValues { names -> names.any { n -> n.endsWith(".Generated") } }.keys }
            val origins = me.blzr.gda.structure.ValueFlow.originsByName(read.bytecode, generatedOrFrozen)
            val flowSection = me.blzr.gda.structure.ValueFlow.section(origins)
            // F9: the target's own sources, frozen (generated) projects aside.
            val aliasSection = if (python) "" else me.blzr.gda.structure.TypeAliases.let { t ->
                val (frozen, own) = read.projects.map { it.path }.partition { it in run.freeze }
                val others = t.read(projectDir, frozen).aliases + repositoryDirs.flatMap { (name, dir) -> t.aliasesIn(dir, name) }
                t.section(t.read(projectDir, own), origins.byName, others)
            }
            val switchSection = me.blzr.gda.structure.RepeatedSwitches.section(read.bytecode, generatedOrFrozen) +
                me.blzr.gda.structure.GatheringEnums.section(
                    read.bytecode, generatedOrFrozen, dependsOn = read.dependsOn,
                    // Read only when an enum is listed (and once more only when the run didn't read it for its terms).
                    changes = { history.ifEmpty { if (historyDays > 0) me.blzr.gda.history.ChangeMetrics.named(run.historyMetric).read(projectDir, historyDays) else emptyMap() } },
                ) +
                me.blzr.gda.structure.VariantShapes.section(read.bytecode, generatedOrFrozen)
            // F2: entry points forward to services by design (a controller, a listener): not middle men.
            val entryClasses = read.bytecode.values.flatMap { it.annotations.filterValues { names -> names.any { n -> n in run.entry.annotations } }.keys }
            val middleSection = me.blzr.gda.structure.MiddleMen.section(read.bytecode, read.dependsOn, generatedOrFrozen + entryClasses)
            val alikeSection = me.blzr.gda.structure.AlikeClasses.section(read.bytecode, generatedOrFrozen)
            val dslSection = me.blzr.gda.structure.CallIdioms.dslSection(read.bytecode, generatedOrFrozen)
            val testSetupSection = me.blzr.gda.structure.CallIdioms.testSection(read.testIdioms, read.bytecode.values.flatMapTo(HashSet()) { it.classes })
            val treeSection = me.blzr.gda.structure.VendorTrees.section(read.bytecode, { run.vendors.ofClass(it) }, generatedOrFrozen)
            // F6: API modules hold contracts on purpose, one implementation or not.
            val apiModules = run.apiModules.ifEmpty { read.bytecode.keys.filter { it.endsWith("-api") } }.toSet()
            val catalogueSection = me.blzr.gda.structure.Catalogue.section(
                read.bytecode, generatedOrFrozen, read.bytecode.filterKeys { it in apiModules }.values.flatMapTo(HashSet()) { it.classes },
            )
            val weight = libraryWeight(read, run.entry)
            val librarySection = me.blzr.gda.structure.LibraryWeight.section(weight, me.blzr.gda.structure.LibraryWeight.slims(weight, read.bytecode, read.libraries.classArtifact))
            // How densely each library is used against its weight (Q95): one method calling a heavy library is a replacement.
            val densitySection = me.blzr.gda.structure.LibraryDensity.let { d ->
                val uses = d.uses(read.bytecode, read.libraries.classArtifact, weight.files.mapValues { me.blzr.gda.structure.LibraryWeight.extracted(it.value) })
                val used = uses.map { it.library }.toSet()
                val parents = read.libraries.dependsOn.flatMap { (lib, deps) -> deps.map { me.blzr.gda.structure.LibraryWeight.key(it) to me.blzr.gda.structure.LibraryWeight.key(lib) } }
                    .groupBy({ it.first }, { it.second })
                d.section(uses, keptBy = { lib ->
                    parents[lib].orEmpty().firstOrNull { it in used && it != lib }
                        ?: me.blzr.gda.structure.LibraryWeight.referredBy(lib, used - lib, weight.files)
                })
            }
            // Alternative implementations side by side (Q75): the catalogue's conflicts, and candidates from the jars.
            val alternativesSection = me.blzr.gda.structure.Alternatives.let { alt ->
                val groups = alt.catalogue()
                val runtime = weight.apps.associate { it.path to it.runtime }
                val deps = read.libraries.dependsOn.entries.groupBy({ me.blzr.gda.structure.LibraryWeight.key(it.key) }, { it.value.map(me.blzr.gda.structure.LibraryWeight::key) })
                    .mapValues { it.value.flatten().toSet() }
                val conflicts = alt.conflicts(groups, read.bytecode, read.libraries.classArtifact, runtime, deps)
                val local = weight.files.mapValues { alt.facts(it.value) }
                // A short summary from each conflicting library's site, when asked (it goes on the network).
                val cache = java.io.File(System.getProperty("user.home"), ".gda/cache/library-summaries.tsv")
                val members = conflicts.flatMap { c -> c.members.map { it.library } }.toSet()
                val facts = if (!run.describeLibraries) local else local.mapValues { (key, f) ->
                    if (key !in members || f.url.isEmpty()) f
                    else f.copy(description = listOf(f.description, me.blzr.gda.structure.Summaries.of(f.url, cache)).filter { it.isNotBlank() }.distinct().joinToString(" · "))
                }
                val used = read.libraries.classArtifact.values.mapTo(HashSet()) { me.blzr.gda.structure.LibraryWeight.key(it) }
                alt.section(conflicts, alt.candidates(facts, groups, used), facts, run.freeze.toSet())
            }
            val configSection = if (python) "" else me.blzr.gda.structure.ConfigKeys.let { c ->
                val own = read.projects.map { it.path }.filter { it !in run.freeze }
                val yaml = c.yamlTexts(projectDir, own)
                val defined = yaml.flatMap { (file, text) -> c.defined(file, text) }
                c.section(c.compare(c.reads(me.blzr.gda.structure.Constants.texts(projectDir, own)) + c.placeholderReads(yaml), defined))
            }
            val moveMethodSection = me.blzr.gda.structure.MoveMethods.section(read.bytecode, generatedOrFrozen)
            val constantSection = if (python) "" else me.blzr.gda.structure.Constants.let { c -> c.section(c.read(c.texts(projectDir, read.projects.map { it.path }.filter { it !in run.freeze }))) }
            // What each stale declaration keeps on the classpaths, on the starting layout (Q86).
            val staleSection = if (!run.declaredDependencies) ""
            else me.blzr.gda.structure.DeclaredDependencies.staleSection(me.blzr.gda.optimize.Layout(problem, run.cost).staleSavings(), problem.applications?.reexportArcs.orEmpty())
            val thinSection = me.blzr.gda.structure.ThinArcs.let { t -> t.section(t.find(read.bytecode, read.dependsOn, generatedOrFrozen)) }
            val clashSection = me.blzr.gda.structure.ClasspathClashes.let { c -> c.section(c.find(read.projects)) }
            val inlineSection = me.blzr.gda.structure.InlineClasses.section(read.bytecode, generatedOrFrozen + entryClasses + read.bytecode.values.flatMap { it.mains })
            val triageFile = assessments ?: config?.let { java.io.File(it.absoluteFile.parentFile, "assessments.tsv") }
            val known = triageFile?.let(me.blzr.gda.report.Assessments::load).orEmpty()
            reportFile.writeText(
                MoveReport.build(
                    title, run.describe(), problem, run.cost, result, moduleLevel, run.vendors, listOf(reproductionSection) + copySections + dependencySection + tableSection + withinSection + injectionSection + serviceSection + cutSection + cohesionSection + cycleSection + knowledge + deadSection + moduleLocalSection + extensionSection + guardedSection + narrowSection + flowSection + aliasSection + switchSection + middleSection + inlineSection + alikeSection + dslSection + testSetupSection + treeSection + catalogueSection + librarySection + densitySection + alternativesSection + run.vendors.contentSection(structure.relabelled) + clashSection + staleSection + thinSection + constantSection + moveMethodSection + configSection + me.blzr.gda.structure.SplitPhase.section(phases),
                    sourceOf, known, { atom -> sourceOfClass[StructureAdapter.classOf(atom)]?.let { fixes[it] } ?: 0 },
                    me.blzr.gda.structure.RuntimeLookups.find(bytecode), run.modulePackages, run.packageDepth,
                    me.blzr.gda.structure.MoveTests(read.testReferences, read.testFixtures, splits)::line,
                    packageRenames = !python,
                    phaseOf = { atoms -> me.blzr.gda.structure.SplitPhase.line(phases, atoms) },
                ),
            )
            java.io.File(reportFile.path.removeSuffix(".report.md").removeSuffix(".md") + ".fingerprint").writeText(fingerprint.joinToString("\n", postfix = "\n"))
            echo("Report: $reportFile")
        }
        if (notReproduced) throw com.github.ajalt.clikt.core.ProgramResult(1)
    }

    /**
     * `--apply` (D189): replays the run's moves on the start layout and, for those asked, moves the files in the checkout,
     * adds the build lines, and writes what is left to a person next to the configuration (`<run>.apply.md`).
     */
    private fun applyToCheckout(
        numbers: List<Int>, problem: me.blzr.gda.optimize.Problem, result: me.blzr.gda.optimize.Result,
        projects: List<me.blzr.gda.model.ProjectInfo>, bytecode: Map<String, me.blzr.gda.structure.Bytecode>,
        services: List<me.blzr.gda.structure.Services.Provider>, run: RunConfig, projectDir: java.io.File, config: java.io.File?,
    ) {
        val unknown = numbers.filter { it !in 1..result.moves.size }
        if (unknown.isNotEmpty()) throw com.github.ajalt.clikt.core.UsageError("--apply: the run has ${result.moves.size} moves, not ${unknown.joinToString()}")
        if (!me.blzr.gda.apply.ApplyMoves.cleanGit(projectDir)) throw com.github.ajalt.clikt.core.UsageError(
            "--apply changes the checkout: run it in a clean git worktree (git worktree add --detach <dir> <commit>), not in one with changes",
        )
        val names = moduleNames.associate { spec -> spec.substringBefore('=').trim() to spec.substringAfter('=').trim().let { if (it.startsWith(":")) it else ":$it" } }
        val moduleLevel = problem.levels.indexOfFirst { it.name == "module" }
        val layout = me.blzr.gda.optimize.Layout(problem, run.cost)
        fun module(group: String) = names[group] ?: if (group.startsWith(":") || group.startsWith(StructureAdapter.CONSUMER)) group else ":$group"
        val moves = mutableListOf<me.blzr.gda.apply.ApplyMoves.Move>()
        val added = LinkedHashSet<Pair<String, String>>()
        val removed = LinkedHashSet<Pair<String, String>>()
        val skipped = (1 until (numbers.maxOrNull() ?: 0)).filter { it !in numbers }
        if (skipped.isNotEmpty()) progress("--apply: moves ${skipped.joinToString()} come earlier and are not applied; the later ones assume them")
        for ((i, move) in result.moves.withIndex()) {
            if (i + 1 > (numbers.maxOrNull() ?: 0)) break
            val atoms = move.nodes.flatMap { layout.atomsIn(it, move.level) }
            val from = atoms.associateWith { layout.ancestorOf(it, moduleLevel) }
            val before = MoveReport.moduleArcs(layout, problem, moduleLevel).keys
            layout.apply(move.move)
            val after = MoveReport.moduleArcs(layout, problem, moduleLevel).keys
            if (i + 1 !in numbers) continue
            val target = layout.ancestorOf(atoms.first(), moduleLevel)
            moves += me.blzr.gda.apply.ApplyMoves.Move(atoms.associateWith { module(from.getValue(it)) }, module(target), target in move.created)
            added += (after - before).map { module(it.first) to module(it.second) }
            removed += (before - after).map { module(it.first) to module(it.second) }
        }
        val checkout = me.blzr.gda.apply.ApplyMoves.Checkout(
            projectDir,
            projects.associate { it.path to me.blzr.gda.structure.Services.moduleDir(it, projectDir) },
            bytecode.mapValues { it.value.sources },
            projects.filter { it.deployable }.map { it.path }.toSet(),
            services,
        )
        val plan = me.blzr.gda.apply.ApplyMoves.plan(checkout, moves, added - removed, removed - added)
        val log = me.blzr.gda.apply.ApplyMoves.execute(checkout, plan)
        echo("Applied moves ${numbers.joinToString()} to $projectDir: ${log.size} changes, ${plan.checklist.size} left to do")
        log.forEach { echo("  $it") }
        plan.checklist.forEach { echo("  TODO $it") }
        val file = java.io.File(config?.absoluteFile?.parentFile ?: java.io.File("."), "${config?.nameWithoutExtension ?: "run"}.apply.md")
        file.writeText(buildString {
            appendLine("# Applied: moves ${numbers.joinToString()} of ${config?.nameWithoutExtension ?: "the run"}")
            appendLine()
            appendLine("In `$projectDir`, uncommitted (D189). Build and test it, then review the diff.")
            appendLine()
            appendLine("## Done")
            appendLine()
            log.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## Left to do")
            appendLine()
            plan.checklist.forEach { appendLine("- [ ] $it") }
        })
        echo("Apply notes: $file")
    }

    /**
     * The read of the build at [dir], from its cache unless stale or `--refresh`. Stale: another format, or other
     * sources (D139): the cache keeps the sources' fingerprint beside it (`.sources`), so a change in a worktree, or
     * new commits, read again (F045's check measured a change it couldn't see).
     */
    private fun cachedRead(dir: java.io.File): StructureCache.Read {
        // A Python read takes a second and depends on the run's modules (D151): never cached.
        if (me.blzr.gda.python.PythonReader.isPythonProject(dir)) return read(dir)
        val cache = StructureCache.fileFor(dir, null)
        val stamp = java.io.File(cache.path + ".sources")
        val fingerprint = me.blzr.gda.history.Git.fingerprint(dir)
        val sameSources = fingerprint.isEmpty() || (stamp.isFile && stamp.readText() == fingerprint)
        if (StructureCache.isCurrent(cache) && sameSources && !refresh) {
            progress("using the cached read $cache (from ${java.time.Instant.ofEpochMilli(cache.lastModified())}); --refresh reads again")
            return StructureCache.load(cache)
        }
        if (StructureCache.isCurrent(cache) && !sameSources && !refresh) progress("the sources changed since the cached read: reading again")
        return read(dir).also {
            StructureCache.save(cache, it)
            stamp.writeText(fingerprint)
            progress("cached the read in $cache")
        }
    }

    /**
     * The groups of the layered level in no layer, applications, planned consumers and frozen code aside: each sits
     * above every layer, so a reference into it goes up (R170: a package added after the order was written drew a move
     * into a listed one, all its gain the upward term).
     */
    internal fun unlayered(problem: me.blzr.gda.optimize.Problem): List<String> {
        val layers = problem.layers ?: return emptyList()
        val skip = problem.applications?.groups.orEmpty() +
            problem.constraints.filterIsInstance<me.blzr.gda.optimize.Constraint.Frozen>().flatMap { it.groups }
        return problem.groups.filter { it.level == layers.level && it.id !in layers.groupLayer && it.id !in skip }.map { it.id }.sorted()
    }

    /** The Python that parses a Python project (`python.executable`, D147). */
    private var pythonExecutable = ""

    /** A Python project's configured modules (`python.module.<name>`, D151). */
    private var pythonModules: Map<String, List<String>> = emptyMap()

    /**
     * Extracts, compiles and reads every project of the build. Runs the target's build. A Python project is parsed
     * instead (D147): nothing of it runs.
     */
    private fun read(projectDir: java.io.File): StructureCache.Read {
        if (me.blzr.gda.python.PythonReader.isPythonProject(projectDir)) {
            return me.blzr.gda.python.PythonReader.read(projectDir, me.blzr.gda.python.SystemPython(pythonExecutable.ifBlank { me.blzr.gda.python.SystemPython.find() ?: "python" }), ::progress, pythonModules)
        }
        val extractor = DependencyExtractor()
        progress("extracting the dependency graph of $projectDir")
        val build = extractor.extract(projectDir, listOf("compileClasspath"), artifacts = true)
        val projects = build.projects.filter { it.classesDirs.isNotEmpty() }
        progress("compiling ${projects.size} projects")
        try {
            extractor.compile(projectDir, projects.map { it.path }, tests = true)
        } catch (e: org.gradle.tooling.GradleConnectionException) {
            progress("some projects failed to compile; reading what was compiled: ${e.message?.lineSequence()?.firstOrNull()}")
        }
        val bytecode = projects.withIndex().associate { (i, project) ->
            progress("reading bytecode ${i + 1}/${projects.size}: ${project.path}")
            project.path to BytecodeReader.read(project.classesDirs)
        }
        val dependsOn = projects.associate { project ->
            project.path to StructureAdapter.selectProjects(build, project.path).map { it.path }.toSet() - project.path
        }
        // What each project's tests use: they never move, but a class leaving them makes their module depend on it.
        // A class's own tests move with it: only other tests hold it in place. Each test's member-level references to
        // build classes are kept too, for a split's scope (M1).
        val buildClasses = bytecode.values.flatMapTo(HashSet()) { it.classes }
        val testReferences = HashMap<String, List<me.blzr.gda.structure.SplitScope.TestReference>>()
        val testIdioms = HashMap<String, List<me.blzr.gda.structure.CallIdioms.Idioms>>()
        // Test fixtures are test code other projects' tests share (Q4): read with the tests, and remembered as fixtures.
        val testFixtures = projects.associate { it.path to BytecodeReader.read(it.testFixturesClassesDirs, test = true).classes }.filterValues { it.isNotEmpty() }
        val testUses = projects.associate { project ->
            val read = BytecodeReader.read(project.testClassesDirs + project.testFixturesClassesDirs, test = true)
            if (read.idioms.isNotEmpty()) testIdioms[project.path] = read.idioms
            val outside = read.references.filter { it.toClass !in read.classes }
            val ownOf = outside.groupBy { it.fromClass }.mapValues { (test, refs) ->
                me.blzr.gda.structure.SplitScope.ownClass(test, refs.filter { it.toClass in buildClasses }.groupingBy { it.toClass }.fold(0) { sum, r -> sum + r.count })
            }
            testReferences[project.path] = outside.filter { it.toClass in buildClasses }
                .map { me.blzr.gda.structure.SplitScope.TestReference(it.fromClass, it.toClass, it.toMember, it.count) }
            project.path to outside.filter { ownOf[it.fromClass] != it.toClass }
                .groupingBy { it.toClass }.fold(0) { sum, r -> sum + r.count }
        }.filterValues { it.isNotEmpty() }
        progress("indexing the external libraries")
        val jars = projects.flatMap { it.artifacts.entries }.associate { it.key to it.value }
        val index = me.blzr.gda.structure.LibraryIndex.read(jars)
        val ownClasses = bytecode.values.flatMapTo(HashSet()) { it.classes }
        // Annotations too: a class using a framework only through its annotations needs its jar (Q30, R044).
        val referenced = bytecode.values.flatMapTo(HashSet()) { read -> read.references.map { it.toClass } + read.annotations.values.flatten().map { it.substringBefore('$') } } - ownClasses
        val libraryDeps = projects.flatMap { it.configurations.filter { c -> c.name == "compileClasspath" } }
            .flatMap { it.edges.entries }
            .filter { it.key is me.blzr.gda.model.Component.External }
            .groupBy({ externalId(it.key) }, { it.value.filterIsInstance<me.blzr.gda.model.Component.External>().map(::externalId) })
            .mapValues { (_, lists) -> lists.flatten().toSet() }
        val libraries = StructureCache.LibraryData(
            size = index.size,
            classArtifact = index.classArtifact.filterKeys { it in referenced },
            dependsOn = libraryDeps,
        )
        progress("indexed ${index.size.size} libraries, ${libraries.classArtifact.size} referenced classes")
        val testProjects = projects.filter { project ->
            project.testClassesDirs.any { dir -> dir.isDirectory && dir.walkTopDown().any { it.extension == "class" } }
        }.map { it.path }.toSet()
        return StructureCache.Read(projects, bytecode, dependsOn, libraries, testUses, testProjects, testReferences.filterValues { it.isNotEmpty() }, testIdioms, testFixtures)
    }

    /** External libraries' weight per application (L1), from the read. */
    private fun libraryWeight(read: StructureCache.Read, entry: me.blzr.gda.structure.EntryPoints) = me.blzr.gda.structure.LibraryWeight.analyze(
        read.projects, read.bytecode, read.dependsOn, read.libraries.classArtifact, read.libraries.dependsOn, entry,
    )

    /** Whether [test] is [cls]'s own unit test: the same name with a test suffix. */
    private fun externalId(component: me.blzr.gda.model.Component): String {
        val external = component as me.blzr.gda.model.Component.External
        return "module:${external.group}:${external.name}:${external.version}"
    }

    /** A timestamped line on stderr, so it doesn't mix with the results. */
    /**
     * `--try generator:<Name>[:<text>]`: every move a generator offers at the start (only those moving an atom whose name
     * holds the text), priced: how many are allowed, what forbids the rest, and the best allowed with their terms (why
     * a generator's moves lose, R147).
     */
    private fun tryGenerator(name: String, containing: String?, layout: me.blzr.gda.optimize.Layout) {
        val generator = me.blzr.gda.optimize.GreedyOptimizer.GENERATORS.firstOrNull { it.javaClass.simpleName == name }
            ?: return progress("try generator:$name: no such generator; one of ${me.blzr.gda.optimize.GreedyOptimizer.GENERATORS.joinToString { it.javaClass.simpleName }}")
        val (allowed, forbidden) = generator.candidates(layout).filter { move -> containing == null || move.nodes.any { containing in it } }
            .partition(layout::allows)
        val reasons = forbidden.groupingBy { (layout.violation(it) ?: "a constraint").substringBefore(" (").substringBefore(":") }.eachCount()
        progress("try generator:$name: ${allowed.size} allowed, ${forbidden.size} forbidden (${reasons.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }})")
        for ((move, delta) in allowed.map { it to layout.delta(it) }.sortedBy { it.second }.take(10)) {
            val terms = layout.breakdownDelta(move).filter { (term, value) -> ' ' !in term && kotlin.math.abs(value) >= 0.05 }
                .entries.sortedBy { it.value }.joinToString { "${it.key} ${if (it.value > 0) "+" else ""}${format(it.value)}" }
            progress("  delta ${format(delta)}: ${move.nodes.size} atoms (${move.nodes.sorted().take(4).joinToString { it.substringAfterLast('.') }}${if (move.nodes.size > 4) ", …" else ""}) → ${move.target} ($terms)")
        }
    }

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
