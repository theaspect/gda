package me.blzr.gda.report


import java.util.Locale
import kotlin.math.abs
import me.blzr.gda.optimize.CostFunction
import me.blzr.gda.optimize.Layout
import me.blzr.gda.optimize.Metrics
import me.blzr.gda.optimize.ModulePackages
import me.blzr.gda.optimize.Problem
import me.blzr.gda.optimize.Relocate
import me.blzr.gda.optimize.Result
import me.blzr.gda.optimize.ScoredMove
import me.blzr.gda.optimize.Target
import me.blzr.gda.structure.StructureAdapter
import me.blzr.gda.structure.VendorReport
import me.blzr.gda.structure.Vendors

/**
 * A Markdown report explaining each recommended move: the classes it moves, the cost terms it changes, how strongly
 * the moved classes are tied to each module and to which classes, and which module dependencies appear or vanish.
 * Built by replaying the moves on a fresh layout, so the search itself pays nothing for it.
 */
object MoveReport {
    private const val PARTNERS = 10

    fun build(
        title: String,
        configuration: List<String>,
        problem: Problem,
        cost: CostFunction,
        result: Result,
        moduleLevel: Int,
        vendors: Vendors = Vendors(emptyMap()),
        /** Further sections about the starting layout, placed before the moves. */
        extra: List<String> = emptyList(),
        /** A class's source text, for the triage key (D072); null when unknown. */
        sourceOf: (String) -> String? = { null },
        /** Moves judged in earlier runs, by key (D072). */
        assessments: Map<String, Assessments.Entry> = emptyMap(),
        /** Commits fixing a class in the history window (D074): a risk shown with each move. */
        fixesOf: (String) -> Int = { 0 },
        /** Classes that look classes or beans up at runtime (D079): links the static graph can't see. */
        reflective: Set<String> = emptySet(),
        /** Modules' own packages from the run (`package.<module>`, Q23); the others are inferred. */
        modulePackages: Map<String, String> = emptyMap(),
        /** Segments in a module's own package by the project's convention (Q23); 0: inferred. */
        packageDepth: Int = 0,
        /** The tests a move's classes take along or leave using them (Q4): a line per move, null when none. */
        testsOf: (Collection<String>, String) -> String? = { _, _ -> null },
        /** Module packages and their renames (Q23), a JVM convention: off for a Python project, whose package is its path. */
        packageRenames: Boolean = true,
        /** A split part's function to split by its statements (PY21): a line per move, null when none. */
        phaseOf: (Collection<String>) -> String? = { null },
    ): String = buildString {
        appendLine("# $title")
        appendLine()
        appendLine("Run configuration. ${SettingDocs.links(Reproduction.gda().commit)}")
        appendLine()
        appendLine("```properties")
        SettingDocs.annotate(configuration, SettingDocs.load()).forEach(::appendLine)
        appendLine("```")
        appendLine()
        appendLine("${problem.atoms.size} classes, ${problem.edges.size} edges. Cost ${number(result.startCost)} → ${number(result.endCost)} in ${result.moves.size} moves.")
        appendLine("Weights are reference counts from bytecode. A negative delta makes the structure cheaper.")
        majorReleaseLine(problem, cost, result)?.let { appendLine(it) }
        appendLine()
        appendLine("| # | Moves | From | To | Delta |")
        appendLine("| --- | --- | --- | --- | --- |")

        val layout = Layout(problem, cost)
        // Only this target's verdicts in the counts and the dropped moves: the triage file is shared (R095).
        val ownAssessments = Assessments.ofTarget(assessments, problem.atoms.keys + problem.groups.map { it.id })
        val vendorSection = if (vendors.isEmpty) "" else VendorReport.build(problem, vendors) { layout.ancestorOf(it, moduleLevel) }
        val sections = mutableListOf<String>()
        val toAssess = mutableListOf<Int>()
        val currentKeys = mutableSetOf<String>()
        val reachedBefore = consumerReach(layout, problem, moduleLevel)
        val repositoryReach = repositoryReachSection(layout, problem, moduleLevel)
        val startModules = problem.atoms.keys.associateWith { layout.ancestorOf(it, moduleLevel) }
        val startArcs = moduleArcs(layout, problem, moduleLevel)
        val vendorWords = vendors.keywords.values.flatten().toSet()
        val metricsBefore = Metrics.compute(layout, moduleLevel, modulePackages, packageDepth, vendorWords)
        val breakdownBefore = layout.breakdown()
        val frozenModules = problem.constraints.filterIsInstance<me.blzr.gda.optimize.Constraint.Frozen>().flatMap { it.groups }.toSet()
        val otherRepositories = problem.repositories?.groupRepository?.keys.orEmpty()
        val classesBefore = startModules.entries.groupBy({ it.value }, { it.key }).filterKeys { it !in frozenModules && it !in otherRepositories }
        val ownPackages = ModulePackages.own(classesBefore, modulePackages, packageDepth)
        val adoptedSection = if (!packageRenames) "" else ModulePackages.section(ownPackages, ModulePackages.adopted(classesBefore, ownPackages, vendorWords))
        // A file's home: its package at package depth, its module otherwise; nets compare homes (R129: at package
        // depth every file's module is the one module, and every chain read "nothing moves").
        val startHomes = problem.atoms.keys.associateWith { layout.ancestorOf(it, 1) }
        val chains = chainLines(problem, cost, result.moves, startHomes, 1)
        for ((i, move) in result.moves.withIndex()) {
            val atoms = move.nodes.flatMap { layout.atomsIn(it, move.level) }.toSet()
            val before = layout.terms()
            val termsBefore = layout.breakdown()
            val arcsBefore = moduleArcs(layout, problem, moduleLevel)
            val ties = ties(layout, problem, atoms, moduleLevel)
            val partners = partners(layout, problem, atoms, moduleLevel)
            val alternatives = alternatives(layout, move)
            layout.apply(move.move)
            val after = layout.terms()
            val arcsAfter = moduleArcs(layout, problem, moduleLevel)
            val changed = changes(termsBefore, layout.breakdown())
            val breakdownLine = if (changed.isEmpty()) emptyList() else listOf("", "Breakdown: $changed.")
            // A package moved whole into a module whose own package it isn't: a rename to follow, its own pull request.
            val landing = atoms.groupBy { layout.ancestorOf(it, moduleLevel) }.filterKeys { it !in frozenModules && it !in otherRepositories }
            // A part of a split class (M1): what it takes, and where the rest stays.
            val splitLines = problem.splits?.let { sp ->
                atoms.filter { it in sp.members }.mapNotNull { part ->
                    val cls = StructureAdapter.classOf(part)
                    val others = sp.parts[cls].orEmpty().filter { it != part && it !in atoms }
                    if (others.isEmpty()) null
                    else "Split (M1): `${part.substringAfterLast('.')}` takes ${sp.members[part].orEmpty().joinToString()} of `${cls.substringAfterLast('.')}`; " +
                        "the rest stays in ${others.map { layout.ancestorOf(it, moduleLevel) }.distinct().joinToString()}: a new class, a pull request of its own" +
                        (sp.scopeText[cls]?.let { "; its scope: $it." } ?: ".")
                }
            }.orEmpty().flatMap { listOf("", it) }
            val packageLines = (if (!packageRenames) emptyList() else ModulePackages.adopted(landing, ownPackages, vendorWords)).map { a ->
                "Package (Q23): `${a.pkg}` lands in ${a.module} (its package `${ownPackages[a.module]}`); rename it to `${a.rename}` in a pull request of its own."
            }.flatMap { listOf("", it) }

            appendLine("| ${i + 1} | ${what(move, atoms)} | ${source(move)} | ${target(move)} | ${number(move.delta)} |")
            val key = Assessments.key(atoms, move.from.values, if (move.created.isEmpty()) move.to else "new")
            // A split part's members are part of what was judged: a part that took more (R123: the module-level code
            // building its catalog) is re-checked, not judged by its earlier verdict.
            val sources = Assessments.sourcesHash(atoms.sorted().map { atom ->
                sourceOf(atom) + problem.splits?.members?.get(atom)?.let { "\u0000members " + it.sorted().joinToString(",") }.orEmpty()
            })
            val known = assessments[key]
            currentKeys += key
            if (known == null || known.sources != sources) toAssess += i + 1
            val fixes = atoms.sumOf(fixesOf)
            val lookups = atoms.filter { StructureAdapter.classOf(it) in reflective }.sorted()
            val risk = (if (fixes == 0) emptyList() else listOf("", "Fixes: $fixes commits fixing the moved classes in the history window (D074): check them closely.")) +
                (if (lookups.isEmpty()) emptyList() else listOf("", "Runtime lookups: ${lookups.joinToString()} look classes or beans up by name or type at runtime (D079): links the references don't show.")) +
                churn(atoms, problem.changes) +
                (testsOf(atoms, target(move))?.let { listOf("", it) } ?: emptyList())
            val triage = Assessments.lines(key, sources, known, Assessments.encode(move.move).orEmpty())
            sections += section(i + 1, move, atoms, before, after, ties, partners, arcsBefore, arcsAfter, breakdownLine + chains[i].orEmpty() + triage + risk + splitLines + (phaseOf(atoms)?.let { listOf("", it) } ?: emptyList()) + packageLines + alternatives)
        }
        appendLine()
        appendLine(
            "Triage (D072): ${result.moves.size - toAssess.size} of ${result.moves.size} moves judged in earlier runs on the same sources; " +
                "to assess: ${toAssess.joinToString().ifEmpty { "none" }}. ${Assessments.keptSummary(ownAssessments, currentKeys)}",
        )
        appendLine()
        append(netSection(netMoves(startHomes, problem.atoms.keys.associateWith { layout.ancestorOf(it, 1) })))
        val net = netMoves(startModules, problem.atoms.keys.associateWith { layout.ancestorOf(it, moduleLevel) })
        append(graphSection(net, startArcs, problem.repositories?.groupRepository.orEmpty(), moduleArcs(layout, problem, moduleLevel)))
        append(
            Assessments.droppedSection(
                ownAssessments, currentKeys,
                // A class judged whole before its parts existed (a split's `#n`, a contract's `^`) moves with them: left
                // behind, the part closes a cycle the judged move never had (R079).
                replay = { replayed ->
                    runCatching {
                        val whole = Assessments.whole(replayed, problem.atoms.keys) { layout.ancestorOf(it, moduleLevel) }
                        when {
                            layout.allows(replayed) -> layout.delta(replayed)
                            whole != replayed && layout.allows(whole) -> layout.delta(whole)
                            else -> Double.NaN
                        }
                    }.getOrNull()
                },
                why = { replayed -> runCatching { layout.violation(Assessments.whole(replayed, problem.atoms.keys) { layout.ancestorOf(it, moduleLevel) }) }.getOrNull() },
                against = { replayed ->
                    runCatching {
                        val whole = Assessments.whole(replayed, problem.atoms.keys) { layout.ancestorOf(it, moduleLevel) }
                        val move = if (layout.allows(replayed)) replayed else whole
                        layout.breakdownDelta(move).filter { (term, value) -> ' ' !in term && value > 0 }.entries
                            .sortedByDescending { it.value }.take(2).joinToString { "${it.key} +${"%.0f".format(java.util.Locale.ROOT, it.value)}" }.ifEmpty { null }
                    }.getOrNull()
                },
            ),
        )
        append(breakdownSection(breakdownBefore, layout.breakdown()))
        append(adoptedSection)
        appendLine("## Metrics")
        appendLine()
        appendLine("Plain counts, no weights (D070), before and after all the moves above.")
        appendLine()
        append(Metrics.table(metricsBefore, Metrics.compute(layout, moduleLevel, modulePackages, packageDepth, vendorWords)))
        appendLine()
        append(consumerSection(problem, reachedBefore, consumerReach(layout, problem, moduleLevel)))
        append(repositoryReach)
        append(vendorSection)
        extra.forEach(::append)
        sections.forEach(::append)
    }

    private fun section(
        index: Int,
        move: ScoredMove,
        atoms: Set<String>,
        before: Layout.Terms,
        after: Layout.Terms,
        ties: Map<String, Pair<Int, Int>>,
        partners: List<Partner>,
        arcsBefore: Map<Pair<String, String>, Int>,
        arcsAfter: Map<Pair<String, String>, Int>,
        triage: List<String> = emptyList(),
    ) = buildString {
        appendLine("## ${index}. ${what(move, atoms)}: ${source(move)} → ${target(move)}, delta ${number(move.delta)}")
        appendLine()
        triage.forEach(::appendLine)
        if (triage.isNotEmpty()) appendLine()
        appendLine(
            "Terms: modularity ${signed(after.modularity - before.modularity)}, " +
                "interface ${signed(after.exposure - before.exposure)}, " +
                "nodes ${signed(after.node - before.node)}" +
                after.parts.keys.joinToString("") { part ->
                    ((after.parts[part] ?: 0.0) - (before.parts[part] ?: 0.0)).let { if (kotlin.math.abs(it) < 0.05) "" else ", $part ${signed(it)}" }
                } +
                (after.labels - before.labels).let { if (it == 0.0) "" else ", vendor and contract bounds ${signed(it)}" } +
                (after.libraries - before.libraries).let { if (it == 0.0) "" else ", libraries ${signed(it)}" } +
                (after.edge - before.edge).let { if (it == 0.0) "" else ", edges ${signed(it)}" } + ".",
        )
        if (move.removed.isNotEmpty()) appendLine("Emptied and removed: ${move.removed.joinToString()}.")
        appendLine()
        appendLine("Ties of the moved classes to each module, before the move (references out of / into them):")
        appendLine()
        appendLine("| Module | Out | In |")
        appendLine("| --- | --- | --- |")
        for ((module, weights) in ties.entries.sortedByDescending { it.value.first + it.value.second }) {
            appendLine("| $module | ${weights.first} | ${weights.second} |")
        }
        appendLine()
        appendLine("Strongest partners outside the moved classes:")
        appendLine()
        appendLine("| Class | Module | Out | In |")
        appendLine("| --- | --- | --- | --- |")
        for (partner in partners.take(PARTNERS)) {
            appendLine("| ${partner.atom} | ${partner.module} | ${partner.out} | ${partner.`in`} |")
        }
        appendLine()
        val added = arcsAfter.keys - arcsBefore.keys
        val dropped = arcsBefore.keys - arcsAfter.keys
        appendLine("Module dependencies: " + listOfNotNull(
            added.takeIf { it.isNotEmpty() }?.joinToString(prefix = "new ") { "${it.first} → ${it.second} (${arcsAfter[it]})" },
            dropped.takeIf { it.isNotEmpty() }?.joinToString(prefix = "gone ") { "${it.first} → ${it.second} (${arcsBefore[it]})" },
        ).ifEmpty { listOf("unchanged") }.joinToString("; ") + ".")
        appendLine()
        appendLine("<details><summary>${atoms.size} classes moved</summary>")
        appendLine()
        atoms.sorted().forEach { appendLine("- $it") }
        appendLine()
        appendLine("</details>")
        appendLine()
    }

    private data class Partner(val atom: String, val module: String, val out: Int, val `in`: Int)

    /** Per module: the weight of edges from the moved atoms into it, and from it into them. */
    private fun ties(layout: Layout, problem: Problem, atoms: Set<String>, moduleLevel: Int): Map<String, Pair<Int, Int>> {
        val out = mutableMapOf<String, Int>()
        val `in` = mutableMapOf<String, Int>()
        for (edge in problem.edges) {
            if (edge.compileOnly) continue
            val fromInside = edge.from.atom in atoms
            val toInside = edge.to.atom in atoms
            if (fromInside == toInside) continue
            if (fromInside) out.merge(layout.ancestorOf(edge.to.atom, moduleLevel), edge.weight, Int::plus)
            else `in`.merge(layout.ancestorOf(edge.from.atom, moduleLevel), edge.weight, Int::plus)
        }
        return (out.keys + `in`.keys).associateWith { (out[it] ?: 0) to (`in`[it] ?: 0) }
    }

    private fun partners(layout: Layout, problem: Problem, atoms: Set<String>, moduleLevel: Int): List<Partner> {
        val out = mutableMapOf<String, Int>()
        val `in` = mutableMapOf<String, Int>()
        for (edge in problem.edges) {
            if (edge.compileOnly) continue
            val fromInside = edge.from.atom in atoms
            val toInside = edge.to.atom in atoms
            if (fromInside == toInside) continue
            if (fromInside) out.merge(edge.to.atom, edge.weight, Int::plus) else `in`.merge(edge.from.atom, edge.weight, Int::plus)
        }
        return (out.keys + `in`.keys)
            .map { Partner(it, layout.ancestorOf(it, moduleLevel), out[it] ?: 0, `in`[it] ?: 0) }
            .sortedByDescending { it.out + it.`in` }
    }

    /** What one planned consumer reaches: per module, its classes, entry points, and classes it can't load. */
    private data class Reach(val seeds: Int, val modules: Map<String, Triple<Int, Int, Int>>, val published: Set<String>?)

    /** Per planned consumer (D065): the modules its classes reach, transitively, as the library it would take. */
    private fun consumerReach(layout: Layout, problem: Problem, moduleLevel: Int): Map<String, Reach> {
        val uses = problem.externalUses.filter { it.group.startsWith(StructureAdapter.CONSUMER) }.groupBy { it.group }
        if (uses.isEmpty()) return emptyMap()
        val next = moduleArcs(layout, problem, moduleLevel).keys.groupBy({ it.first }, { it.second })
        val entryPoints = problem.applications?.entryPoints.orEmpty()
        return uses.mapValues { (consumer, seeds) ->
            val forbidden = problem.applications?.consumerForbidden?.get(consumer).orEmpty()
            val start = seeds.map { layout.ancestorOf(it.atom, moduleLevel) }.toSet()
            val seen = start.toMutableSet()
            val queue = ArrayDeque(start)
            while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (seen.add(to)) queue += to
            Reach(seeds.size, seen.associateWith { module ->
                val atoms = layout.atomsIn(module, moduleLevel)
                Triple(atoms.size, atoms.count { it in entryPoints }, atoms.count { it in forbidden })
            }, problem.applications?.consumerModules?.get(consumer))
        }
    }

    /**
     * At the start, each other repository's application's reach outside what it may take (D087): every module it gets
     * to that isn't its own repository's nor published to it, with the dependency that brings it in and a class edge
     * behind that (R044: a reach nobody could explain from the build files).
     */
    private fun repositoryReachSection(layout: Layout, problem: Problem, moduleLevel: Int): String = buildString {
        val apps = problem.applications ?: return ""
        val repositoryApps = apps.consumerModules.filterKeys { it !in apps.consumers }
        if (repositoryApps.isEmpty()) return ""
        val edgeArcs = problem.edges.groupBy { layout.ancestorOf(it.from.atom, moduleLevel) to layout.ancestorOf(it.to.atom, moduleLevel) }
            .filterKeys { it.first != it.second }
        val useArcs = problem.externalUses.filter { it.group in layout.groupsAt(moduleLevel) }
            .groupBy { it.group to layout.ancestorOf(it.atom, moduleLevel) }.filterKeys { it.first != it.second }
        val next = (edgeArcs.keys + useArcs.keys).groupBy({ it.first }, { it.second })
        val rows = mutableListOf<String>()
        for ((app, allowed) in repositoryApps.toSortedMap()) {
            val parent = HashMap<String, String>()
            val seen = hashSetOf(app)
            val queue = ArrayDeque(listOf(app))
            while (queue.isNotEmpty()) {
                val from = queue.removeFirst()
                for (to in next[from].orEmpty()) if (seen.add(to)) { parent[to] = from; queue += to }
            }
            for (module in seen.filter { it !in allowed && it != app }.sorted()) {
                val via = parent.getValue(module)
                val why = edgeArcs[via to module]?.first()?.let { "`${it.from.atom}` → `${it.to.atom}`" }
                    ?: useArcs[via to module]?.first()?.let { "use of `${it.atom}`" } ?: ""
                rows += "| $app | $module | ${layout.atomsIn(module, moduleLevel).size} | $via | $why |"
            }
        }
        if (rows.isEmpty()) return ""
        appendLine("## Other repositories' reach")
        appendLine()
        appendLine("At the start, the modules another repository's applications reach outside their own repository and the modules published to them (priced `consumerOutsideWeight` per class), with the dependency that brings each in.")
        appendLine()
        appendLine("| Application | Module | Classes | Reached from | Through |")
        appendLine("| --- | --- | ---: | --- | --- |")
        rows.forEach(::appendLine)
        appendLine()
    }

    /**
     * The classes a consumer's classes need, transitively, whatever modules hold them: the smallest library that could
     * carry them, by the module each starts in.
     */
    private fun closureTable(problem: Problem, consumer: String): String = buildString {
        val seen = needed(problem, consumer)
        val forbidden = problem.applications?.consumerForbidden?.get(consumer).orEmpty()
        val byModule = seen.groupBy { problem.atoms.getValue(it).substringBefore('/') }
        appendLine("The classes taken need ${seen.size} classes transitively, ${seen.count { it in forbidden }} of which it can't load:")
        appendLine()
        appendLine("| Module (at the start) | Classes needed | Can't load |")
        appendLine("| --- | --- | --- |")
        for ((module, atoms) in byModule.entries.sortedByDescending { it.value.size }) {
            appendLine("| $module | ${atoms.size} | ${atoms.count { it in forbidden }} |")
        }
        appendLine()
    }

    /** The classes [consumer]'s classes need, transitively, whatever modules hold them (the fingerprint's `need` lines too). */
    fun needed(problem: Problem, consumer: String): Set<String> {
        val seeds = problem.externalUses.filter { it.group == consumer }.map { it.atom }
        val next = problem.edges.groupBy({ it.from.atom }, { it.to.atom })
        val seen = seeds.toHashSet()
        val queue = ArrayDeque(seeds)
        while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (seen.add(to)) queue += to
        return seen
    }

    private fun consumerSection(problem: Problem, before: Map<String, Reach>, after: Map<String, Reach>): String = buildString {
        if (before.isEmpty()) return ""
        appendLine("## Planned consumers")
        appendLine()
        appendLine("Classes another service will take as a library, and everything they reach: what the library would carry.")
        appendLine()
        for ((consumer, start) in before) {
            val end = after.getValue(consumer)
            fun total(reach: Reach) = "${reach.modules.values.sumOf { it.first }} classes, ${reach.modules.values.sumOf { it.second }} entry points, " +
                "${reach.modules.values.sumOf { it.third }} it can't load"
            appendLine("### ${consumer.removePrefix(StructureAdapter.CONSUMER)}: ${start.seeds} classes taken")
            appendLine()
            appendLine("Before: ${total(start)}; after: ${total(end)}.")
            appendLine()
            append(closureTable(problem, consumer))
            appendLine("| Module | Taken | Classes before | after | Entry points before | after | Can't load before | after |")
            appendLine("| --- | --- | --- | --- | --- | --- | --- | --- |")
            val none = Triple(0, 0, 0)
            for (module in (start.modules.keys + end.modules.keys).sortedByDescending { start.modules[it]?.first ?: 0 }) {
                val (b, be, bf) = start.modules[module] ?: none
                val (a, ae, af) = end.modules[module] ?: none
                val taken = when {
                    module.startsWith(StructureAdapter.CONSUMER) -> "itself"
                    start.published == null || module in start.published -> "yes"
                    module !in start.modules && module.startsWith("new-") -> "new"
                    else -> "**no**"
                }
                appendLine("| $module | $taken | $b | $a | $be | $ae | $bf | $af |")
            }
            appendLine()
        }
    }

    /**
     * The classes with the most constructor dependencies on other classes of the build (D077): beans injecting many
     * collaborators, candidates for a split (plan K2, K1).
     */
    fun injectionSection(problem: Problem, moduleOf: (String) -> String, top: Int = 20): String = buildString {
        val injected = problem.edges.filter { it.from.name == "<init>" && it.from.atom != it.to.atom }
            .groupBy({ it.from.atom }, { it.to.atom }).mapValues { it.value.toSet().size }
            .entries.sortedByDescending { it.value }.take(top).filter { it.value >= 5 }
        if (injected.isEmpty()) return ""
        appendLine("## Classes with the most constructor dependencies")
        appendLine()
        appendLine("Classes whose constructors take the most other classes of the build (D077): split candidates.")
        appendLine()
        appendLine("| Class | Module | Constructor dependencies |")
        appendLine("| --- | --- | --- |")
        for ((atom, count) in injected) appendLine("| $atom | ${moduleOf(atom)} | $count |")
        appendLine()
    }

    /**
     * The moved classes' change frequency in the history window (G4): stable code is cheaper and safer to move; code
     * changing often is where conflicts with open work happen. Nothing without a history.
     */
    fun churn(atoms: Collection<String>, changes: me.blzr.gda.optimize.Changes?): List<String> {
        if (changes == null) return emptyList()
        val counts = atoms.map { changes.frequency[it] ?: 0 }
        val total = counts.sum()
        val stable = counts.count { it == 0 }
        val text = when {
            total == 0 -> "Churn (G4): no commit touched the moved classes in the history window: stable, safe to move."
            else -> "Churn (G4): $total commits touched the moved classes in the history window ($stable of ${atoms.size} untouched): coordinate with open work on them."
        }
        return listOf("", text)
    }

    /**
     * Where classes end against where they started (A4), by (from module, to module): a chain of moves through a
     * temporary module collapses into its net result (R029), which is what a pull request does.
     */
    /**
     * M9: per move (by index), the lines naming the other moves of the same files (a split file's parts counting as one
     * file) and the net result: a greedy step judged alone may be half of a change (R115: three moves for two
     * destinations; R119: a part out, the rest after it, the part back to it). Replays [moves] on a layout of its own.
     */
    fun chainLines(
        problem: Problem, cost: CostFunction, moves: List<ScoredMove>, startHomes: Map<String, String>, homeLevel: Int,
    ): Map<Int, List<String>> {
        val replay = Layout(problem, cost)
        val moved = moves.map { move -> move.nodes.flatMap { replay.atomsIn(it, move.level) }.toSet().also { replay.apply(move.move) } }
        val end = problem.atoms.keys.associateWith { replay.ancestorOf(it, homeLevel) }
        fun file(atom: String) = StructureAdapter.classOf(atom)
        val files = moved.map { atoms -> atoms.mapTo(HashSet(), ::file) }
        val result = HashMap<Int, List<String>>()
        for (i in moves.indices) {
            val chain = moves.indices.filter { j -> j != i && files[j].any { it in files[i] } }
            if (chain.isEmpty()) continue
            val all = (chain + i).sorted()
            val atoms = all.flatMap { moved[it] }.toSet()
            val net = atoms.filter { end[it] != startHomes[it] }.groupBy { startHomes.getValue(it) to end.getValue(it) }
                .entries.sortedBy { it.key.first }.joinToString("; ") { (pair, list) ->
                    "${list.map { "`${it.substringBefore('@').substringAfterLast('.')}`" }.sorted().joinToString()} ${pair.first} → ${pair.second}"
                }.ifEmpty { "nothing moves: the files end where they started" }
            val later = chain.filter { it > i }.map { it + 1 }
            val earlier = chain.filter { it < i }.map { it + 1 }
            val how = listOfNotNull(
                earlier.takeIf { it.isNotEmpty() }?.let { "continues move${if (it.size > 1) "s" else ""} ${it.joinToString()}" },
                later.takeIf { it.isNotEmpty() }?.let { "move${if (it.size > 1) "s" else ""} ${it.joinToString()} move${if (it.size > 1) "" else "s"} the same files on" },
            ).joinToString("; ")
            result[i] = listOf("", "Chain (M9): $how. Net, moves ${all.joinToString { (it + 1).toString() }} together: $net. Judge the net change.")
        }
        return result
    }

    fun netMoves(start: Map<String, String>, end: Map<String, String>): List<Triple<String, String, List<String>>> =
        start.filter { (atom, from) -> end[atom] != null && end[atom] != from }.entries
            .groupBy({ it.value to end.getValue(it.key) }, { it.key })
            .map { (pair, atoms) -> Triple(pair.first, pair.second, atoms.sorted()) }
            .sortedWith(compareBy({ -it.third.size }, { it.first }, { it.second }))

    /**
     * The net moves drawn on the module graph (Q26, G1): the modules they touch, grouped by repository; their
     * dependencies kept (solid, with the reference count), removed by the moves (red) and added (green), from [arcs] at
     * the start and [endArcs] at the end; each net move as a dashed arrow with its class count.
     */
    fun graphSection(
        net: List<Triple<String, String, List<String>>>, arcs: Map<Pair<String, String>, Int>, repositoryOf: Map<String, String>,
        endArcs: Map<Pair<String, String>, Int> = arcs,
    ): String = buildString {
        if (net.isEmpty()) return ""
        val modules = net.flatMap { listOf(it.first, it.second) }.distinct().sorted()
        val id = modules.withIndex().associate { (i, m) -> m to "m$i" }
        appendLine("## Moves on the module graph")
        appendLine()
        appendLine("The modules the net moves touch: solid arrows are their dependencies kept (references), red ones those the moves remove, green ones those they add; dashed arrows are the moves (classes).")
        appendLine()
        appendLine("```mermaid")
        appendLine("flowchart TB")
        for ((repository, members) in modules.groupBy { repositoryOf[it].orEmpty() }.toSortedMap()) {
            val nodes = members.map { "${id.getValue(it)}[\"$it\"]" }
            if (repository.isEmpty()) nodes.forEach { appendLine("  $it") }
            else {
                appendLine("  subgraph ${repository.filter { it.isLetterOrDigit() }}_repo[\"repository $repository\"]")
                nodes.forEach { appendLine("    $it") }
                appendLine("  end")
            }
        }
        // Mermaid styles links by their order: kept, then removed, then added, then the moves.
        var link = 0
        val removed = mutableListOf<Int>()
        val added = mutableListOf<Int>()
        fun drawn(pair: Pair<String, String>) = pair.first in id && pair.second in id
        for ((pair, weight) in arcs.entries.filter { drawn(it.key) }.sortedBy { "${it.key.first} ${it.key.second}" }) {
            val gone = pair !in endArcs
            appendLine("  ${id.getValue(pair.first)} -->|${if (gone) "removed " else ""}$weight| ${id.getValue(pair.second)}")
            if (gone) removed += link
            link++
        }
        for ((pair, weight) in endArcs.entries.filter { drawn(it.key) && it.key !in arcs }.sortedBy { "${it.key.first} ${it.key.second}" }) {
            appendLine("  ${id.getValue(pair.first)} -->|added $weight| ${id.getValue(pair.second)}")
            added += link
            link++
        }
        for ((from, to, atoms) in net) appendLine("  ${id.getValue(from)} -.->|\"${atoms.size} classes\"| ${id.getValue(to)}")
        if (removed.isNotEmpty()) appendLine("  linkStyle ${removed.joinToString(",")} stroke:#d33,stroke-dasharray:4")
        if (added.isNotEmpty()) appendLine("  linkStyle ${added.joinToString(",")} stroke:#2a2,stroke-width:2px")
        appendLine("```")
        appendLine()
    }

    private fun netSection(net: List<Triple<String, String, List<String>>>): String = buildString {
        if (net.isEmpty()) return ""
        appendLine("## Net result")
        appendLine()
        appendLine("Where classes end against where they started, every chain of moves collapsed (A4): what pull requests would do.")
        appendLine()
        appendLine("| From | To | Classes | Packages |")
        appendLine("| --- | --- | --- | --- |")
        for ((from, to, atoms) in net) {
            val packages = atoms.map { it.substringBefore('@').substringBeforeLast('.', "") }.distinct()
            val shown = packages.take(4).joinToString(", ") { "`$it`" } + if (packages.size > 4) ", …" else ""
            appendLine("| $from | $to | ${atoms.size} | $shown |")
        }
        appendLine()
    }

    /**
     * The other existing groups the same nodes could have gone to, with their deltas (Q14): why this target and not
     * another. The best three, and every target a constraint forbids (a cycle, a frozen module) named as such.
     */
    private fun alternatives(layout: Layout, move: ScoredMove): List<String> {
        val chosen = move.move.target
        val targetLevel = move.level + 1
        val current = move.from.values.toSet()
        val options = layout.groupsAt(targetLevel).filter { it !in current && Target.Existing(it) != chosen && layout.isOpen(it) }
        val scored = mutableListOf<Pair<String, Double>>()
        val cycles = mutableListOf<String>()
        val frozen = mutableListOf<String>()
        for (group in options) {
            val alternative = Relocate(move.move.nodes, move.level, Target.Existing(group))
            val why = runCatching { layout.violation(alternative) }.getOrDefault("a constraint")
            when {
                why == null -> scored += group to layout.delta(alternative)
                why.startsWith("a cycle") -> cycles += group
                else -> frozen += group
            }
        }
        if (scored.isEmpty() && cycles.isEmpty() && frozen.isEmpty()) return emptyList()
        // The moved classes' vendor modules are always shown (Q20): "why not its vendor's module" is the usual question.
        val labels = layout.problem.labels
        val vendors = move.nodes.flatMap { node -> layout.atomsIn(node, move.level) }.flatMap { labels?.atomLabels?.get(it).orEmpty() }.toSet()
        val vendorGroups = if (labels == null || vendors.isEmpty() || targetLevel != labels.level) emptySet()
            else labels.groupLabels.filterValues { it.any { label -> label in vendors } }.keys
        val sorted = scored.sortedBy { it.second }
        val shown = (sorted.take(3) + sorted.drop(3).filter { it.first in vendorGroups })
        val best = shown.joinToString(", ") { (group, delta) -> "$group ${signed(delta)}" + if (group in vendorGroups) " (its vendor's)" else "" }
        fun named(groups: List<String>) = if (groups.size <= 6) groups.sorted().joinToString() else "${groups.size} modules"
        val vendorBlocked = (cycles + frozen).filter { it in vendorGroups }.map { "$it (its vendor's)" }
        // Why not the vendor's own module, term by term (R048: it cost +17 449 with no visible reason).
        val vendorWhy = shown.filter { it.first in vendorGroups }.joinToString("; ") { (group, _) ->
            val parts = layout.breakdownDelta(Relocate(move.move.nodes, move.level, Target.Existing(group))).filterKeys { ' ' !in it }
                .entries.sortedByDescending { abs(it.value) }.take(5).joinToString(", ") { "${it.key} ${signed(it.value)}" }
            "$group: $parts"
        }
        val text = "Alternatives (Q14): " + best.ifEmpty { "none allowed" } +
            (if (cycles.isEmpty()) "" else "; a cycle forbids ${named(cycles)}") +
            (if (frozen.isEmpty()) "" else "; frozen or pinned: ${named(frozen)}") +
            (if (vendorBlocked.isEmpty() || (cycles + frozen).size <= 6) "" else ", among them ${vendorBlocked.joinToString()}")
        return listOf("", "$text.") + (if (vendorWhy.isEmpty()) emptyList() else listOf("", "Vendor's module, by term: $vendorWhy."))
    }

    /** The terms a move changed, largest first: `crossing -58000, dragged other:api -120`. */
    private fun changes(before: Map<String, Double>, after: Map<String, Double>): String =
        (before.keys + after.keys).map { it to (after[it] ?: 0.0) - (before[it] ?: 0.0) }
            .filter { abs(it.second) >= 0.5 }.sortedByDescending { abs(it.second) }.take(8)
            .joinToString(", ") { (term, delta) -> "$term ${signed(delta)}" }

    /** Every non-zero term at the start and the end, so a run says what its cost is made of (R043). */
    private fun breakdownSection(before: Map<String, Double>, after: Map<String, Double>): String = buildString {
        val terms = (before.keys + after.keys).filter { abs(before[it] ?: 0.0) >= 0.5 || abs(after[it] ?: 0.0) >= 0.5 }
        if (terms.isEmpty()) return ""
        appendLine("## Cost terms")
        appendLine()
        appendLine("Each term of the cost by its weight's name, at the start and after the moves; a term with an application's name is that application's share.")
        appendLine()
        appendLine("| Term | Start | End | Change |")
        appendLine("| --- | ---: | ---: | ---: |")
        for (term in terms) {
            val b = before[term] ?: 0.0
            val a = after[term] ?: 0.0
            appendLine("| $term | ${number(b)} | ${number(a)} | ${signed(a - b)} |")
        }
        appendLine()
    }

    /** Module → module dependencies implied by the class edges, with their weight. */
    internal fun moduleArcs(layout: Layout, problem: Problem, moduleLevel: Int): Map<Pair<String, String>, Int> {
        val arcs = mutableMapOf<Pair<String, String>, Int>()
        for (edge in problem.edges) {
            val from = layout.ancestorOf(edge.from.atom, moduleLevel)
            val to = layout.ancestorOf(edge.to.atom, moduleLevel)
            if (from != to) arcs.merge(from to to, edge.weight, Int::plus)
        }
        // A consumer's uses (D065) are its module's dependencies too.
        for (use in problem.externalUses) if (use.group.startsWith(StructureAdapter.CONSUMER)) {
            arcs.merge(use.group to layout.ancestorOf(use.atom, moduleLevel), use.weight, Int::plus)
        }
        return arcs
    }

    private fun what(move: ScoredMove, atoms: Set<String>): String {
        if (move.level > 0) return "package ${move.nodes.single().substringAfter('/')} (${atoms.size} classes)"
        if (atoms.size == 1) return "`${atoms.single()}`"
        return "${atoms.size} classes in `${commonPackage(atoms)}`"
    }

    private fun source(move: ScoredMove) = move.from.values.toSet().joinToString()

    // Not `to`: inside buildString that name resolves to Kotlin's infix `to` on the builder, printing the whole report.
    private fun target(move: ScoredMove) = if (move.created.isEmpty()) move.to else "new ${move.to}"

    /** The longest package prefix the classes share, with `.*` when they span subpackages. */
    private fun commonPackage(atoms: Set<String>): String {
        val packages = atoms.map { it.substringBeforeLast('.', "") }
        var common = packages.first().split('.')
        for (pkg in packages) {
            val parts = pkg.split('.')
            common = common.zip(parts).takeWhile { (a, b) -> a == b }.map { it.first }
        }
        val prefix = common.joinToString(".")
        return if (packages.all { it == prefix }) prefix else "$prefix.*"
    }

    private fun number(value: Double) = "%.1f".format(Locale.ROOT, value)

    /**
     * SL5 (D196): with compatible moves, the gain above is what a minor release ships, the moved classes still on their
     * old modules' users through the compatibility edges; this line gives the same moves' gain once a major release
     * drops those edges. Null when moves aren't compatible.
     */
    internal fun majorReleaseLine(problem: Problem, cost: CostFunction, result: Result): String? {
        val apps = problem.applications?.takeIf { it.compatible } ?: return null
        val major = Layout(problem.copy(applications = apps.copy(compatible = false)), cost)
        val start = major.total
        result.moves.forEach { major.apply(it.move) }
        return "A major release, dropping the compatibility edges the moves keep (SL5, D196): cost ${number(start)} → " +
            "${number(major.total)}, a gain of ${number(start - major.total)} against ${number(result.startCost - result.endCost)} in a minor release."
    }

    private fun signed(value: Double) = (if (value >= 0) "+" else "") + number(value)
}
