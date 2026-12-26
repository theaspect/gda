package me.blzr.gda.optimize

import java.util.Locale

/**
 * Plain counts that compare two layouts, such as a build before and after a pull request (D070): no weights, so a
 * reviewer can check each by hand. Computed from the layout alone, whatever the cost function.
 */
object Metrics {
    /** Each metric's name and what it counts, in report order. */
    val DESCRIPTIONS = linkedMapOf(
        "modules" to "modules holding classes",
        "moduleArcs" to "module dependencies the class references imply",
        "maxDepth" to "the longest chain of module dependencies",
        "packages" to "packages holding classes (package depth)",
        "packageArcs" to "package dependencies the class references imply",
        "packageCycleArcs" to "package dependencies on a cycle",
        "upwardReferences" to "references going up the layer order (`layers`; a group in no layer counts as the top)",
        "adoptedPackages" to "packages a module holds outside its own package (Q23)",
        "adoptedClasses" to "classes in those packages",
        "repositoryArcs" to "module dependencies from one repository into another (D087)",
        "repositoryForeign" to "classes in a module of another repository than their own (D087)",
        "suitesPerChange" to "test suites an average change reruns (by the change history)",
        "appDragged" to "classes the applications get from modules they depend on",
        "appForeignEntries" to "entry points the applications get from those modules",
        "appArcs" to "dependencies on an application",
        "vendorMisplaced" to "classes outside their vendor's modules",
        "vendorCrossings" to "references crossing a vendor bound",
        "contractsMisplaced" to "non-contracts in api modules, contracts outside them",
        "forbiddenImports" to "files in a module or package forbidding one of their imports (M10)",
        "effectCrossingReads" to "classes reading a table from outside its entity's module (ED1)",
        "effectCrossingWrites" to "classes writing a table from outside its entity's module (ED1)",
        "teamForeignShare" to "% of commits to a module by a team other than its main one",
        "coChangeSplitShare" to "% of class pairs' joint commits that span two modules (hidden coupling)",
        "subtreeTiesSplit" to "classes referring to a class of their own package or one above it in another module (Q67)",
        "taskModules" to "modules an average task's commits touch (features cut by module bounds)",
        "appLibraryMB" to "external libraries on the applications' runtime classpaths, MB extracted, summed (L1)",
        "appUnneededLibraryMB" to "of them, libraries some class of the build uses but the application's code doesn't (L1)",
    )

    fun compute(layout: Layout, moduleLevel: Int, modulePackages: Map<String, String> = emptyMap(), packageDepth: Int = 0, vendorWords: Set<String> = emptySet()): Map<String, Double> {
        val problem = layout.problem
        val moduleOf = HashMap<String, String>().apply { for (atom in problem.atoms.keys) put(atom, layout.ancestorOf(atom, moduleLevel)) }
        val sizes = moduleOf.values.groupingBy { it }.eachCount()
        val apps = problem.applications
        val consumers = apps?.consumers.orEmpty()
        val arcs = problem.edges.map { moduleOf.getValue(it.from.atom) to moduleOf.getValue(it.to.atom) }.filter { it.first != it.second }.toSet()
        // Tests' uses are dependencies too; a planned consumer's aren't the build's.
        val useArcs = problem.externalUses.filter { it.group !in consumers }
            .map { it.group to moduleOf.getValue(it.atom) }.filter { it.first != it.second }.toSet()
        val next = arcs.groupBy({ it.first }, { it.second })
        val result = linkedMapOf<String, Double>()
        result["modules"] = sizes.size.toDouble()
        result["moduleArcs"] = arcs.size.toDouble()
        result["maxDepth"] = maxDepth(next).toDouble()
        // The packages under the modules, when read (SB6, R135: a one-module build's every module count was 0 before and
        // after a refactoring that removed a package cycle and four upward references).
        if (moduleLevel > 1) {
            val packageOf = problem.atoms.keys.associateWith { layout.ancestorOf(it, 1) }
            val packageArcs = problem.edges.map { packageOf.getValue(it.from.atom) to packageOf.getValue(it.to.atom) }.filter { it.first != it.second }.toSet()
            val componentOf = HashMap<String, Int>()
            PackageCycles.components(packageArcs.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() })
                .forEachIndexed { i, members -> members.forEach { componentOf[it] = i } }
            result["packages"] = packageOf.values.toSet().size.toDouble()
            result["packageArcs"] = packageArcs.size.toDouble()
            result["packageCycleArcs"] = packageArcs.count { (from, to) -> componentOf.getValue(from) == componentOf.getValue(to) }.toDouble()
        }
        problem.layers?.let { layers ->
            fun layerOf(atom: String) = layers.groupLayer[layout.ancestorOf(atom, layers.level)] ?: Int.MAX_VALUE
            result["upwardReferences"] = problem.edges.filter { !it.compileOnly && layerOf(it.to.atom) > layerOf(it.from.atom) }.sumOf { it.weight.toLong() }.toDouble()
        }
        // Generated (frozen) modules keep their generator's packages.
        val frozen = problem.constraints.filterIsInstance<Constraint.Frozen>().flatMap { it.groups }.toSet()
        // The target's own modules: another repository's packages are its own business.
        val others = problem.repositories?.groupRepository?.keys.orEmpty()
        val classesOf = moduleOf.entries.groupBy({ it.value }, { it.key }).filterKeys { it !in frozen && it !in others }
        val adopted = ModulePackages.adopted(classesOf, ModulePackages.own(classesOf, modulePackages, packageDepth), vendorWords)
        result["adoptedPackages"] = adopted.size.toDouble()
        result["adoptedClasses"] = adopted.sumOf { it.classes }.toDouble()
        problem.repositories?.let { repositories ->
            val repositoryOf = { module: String -> repositories.groupRepository[module].orEmpty() }
            result["repositoryArcs"] = arcs.count { repositoryOf(it.first) != repositoryOf(it.second) }.toDouble()
            result["repositoryForeign"] = moduleOf.count { (atom, module) -> repositories.home[atom].orEmpty() != repositoryOf(module) }.toDouble()
        }

        problem.changes?.let { changes ->
            val sums = HashMap<String, Long>()
            for ((atom, frequency) in changes.frequency) if (atom in moduleOf) sums.merge(moduleOf.getValue(atom), frequency.toLong(), Long::plus)
            val dependents = (arcs + useArcs).groupBy({ it.second }, { it.first })
            val total = sums.values.sum()
            val weighted = sums.entries.sumOf { (module, sum) -> sum * reach(module, dependents).count { it in changes.testGroups } }
            if (total > 0) result["suitesPerChange"] = weighted.toDouble() / total
        }

        if (apps != null) {
            var dragged = 0L
            var foreign = 0
            for (app in apps.groups - consumers) {
                val own = apps.own(app)
                val reached = own.flatMap { reach(it, next) }.toSet() - own
                dragged += reached.sumOf { sizes[it] ?: 0 }
                foreign += apps.entryPoints.count { moduleOf[it] in reached }
            }
            result["appDragged"] = dragged.toDouble()
            result["appForeignEntries"] = foreign.toDouble()
            result["appArcs"] = arcs.count { it.second in apps.groups && it !in apps.wraps }.toDouble()
            val original = problem.groups.map { it.id }.toSet()
            for (consumer in consumers) {
                val name = consumer.substringAfter(':')
                val seeds = problem.externalUses.filter { it.group == consumer }.map { moduleOf.getValue(it.atom) }.toSet()
                val reached = seeds.flatMap { reach(it, next) }.toSet()
                val allowed = apps.consumerModules[consumer]
                val cannot = apps.consumerForbidden[consumer].orEmpty()
                result["consumer.$name.classes"] = reached.sumOf { sizes[it] ?: 0 }.toDouble()
                result["consumer.$name.outside"] =
                    if (allowed == null) 0.0 else reached.filter { it !in allowed && it in original }.sumOf { sizes[it] ?: 0 }.toDouble()
                result["consumer.$name.cantLoad"] = cannot.count { moduleOf[it] in reached }.toDouble()
                result["consumer.$name.applications"] = reached.count { it in apps.groups }.toDouble()
            }
        }

        problem.labels?.let { labels ->
            val members = moduleOf.entries.groupBy({ it.value }, { it.key })
            fun groupLabels(module: String): Set<String> = labels.groupLabels[module]
                ?: members[module].orEmpty().map { labels.atomLabels[it].orEmpty() }.reduceOrNull { a, b -> a intersect b }.orEmpty()
            val cache = HashMap<String, Set<String>>()
            fun labelsOf(module: String) = cache.getOrPut(module) { groupLabels(module) }
            result["vendorMisplaced"] = moduleOf.count { (atom, module) ->
                !labels.belongs(labelsOf(module), labels.atomLabels[atom].orEmpty())
            }.toDouble()
            result["vendorCrossings"] = problem.edges.filter {
                if (it.compileOnly) return@filter false
                val from = moduleOf.getValue(it.from.atom)
                val to = moduleOf.getValue(it.to.atom)
                from != to && !labels.mayDepend(labelsOf(from), labelsOf(to))
            }.sumOf { it.weight.toLong() }.toDouble()
        }

        problem.contracts?.let { contracts ->
            // At the contracts' own level: packages of contracts (D175) as well as API modules.
            result["contractsMisplaced"] = problem.atoms.keys.count { contracts.misplaced(it, layout.ancestorOf(it, contracts.level)) }.toDouble()
        }
        problem.resourceEffects?.let { e ->
            fun home(atom: String) = layout.ancestorOf(atom, e.level)
            val crossing = e.effects.flatMap { (atom, tables) ->
                tables.mapNotNull { (table, write) -> e.entity[table]?.takeIf { it in problem.atoms && home(it) != home(atom) }?.let { write } }
            }
            result["effectCrossingReads"] = crossing.count { !it }.toDouble()
            result["effectCrossingWrites"] = crossing.count { it }.toDouble()
        }
        problem.forbiddenImports?.let { forbidden ->
            result["forbiddenImports"] = problem.atoms.keys.count { forbidden.misplaced(it, layout.ancestorOf(it, forbidden.level)) }.toDouble()
        }

        problem.teams?.let { teams ->
            val sums = HashMap<String, HashMap<String, Double>>()
            for ((atom, owners) in teams.atomTeams) {
                val module = moduleOf[atom] ?: continue
                for ((team, commits) in owners) sums.getOrPut(module) { HashMap() }.merge(team, commits, Double::plus)
            }
            val total = sums.values.sumOf { it.values.sum() }
            val foreign = sums.values.sumOf { it.values.sum() - (it.values.maxOrNull() ?: 0.0) }
            if (total > 0) result["teamForeignShare"] = 100.0 * foreign / total
        }
        problem.features?.let { f ->
            val counts = f.tasks.values.map { atoms -> atoms.mapNotNull { moduleOf[it] }.toSet().size }.filter { it > 0 }
            if (counts.isNotEmpty()) result["taskModules"] = counts.average()
        }
        problem.coChanges?.let { c ->
            val total = c.pairs.values.sum()
            val split = c.pairs.entries.filter { (pair, _) -> moduleOf[pair.first] != moduleOf[pair.second] }.sumOf { it.value }
            if (total > 0) result["coChangeSplitShare"] = 100.0 * split / total
        }
        problem.subtreeTies?.let { t -> result["subtreeTiesSplit"] = t.pairs.count { (a, b) -> moduleOf[a] != moduleOf[b] }.toDouble() }
        return result
    }

    /** [from] and everything it reaches through [next]. */
    private fun reach(from: String, next: Map<String, List<String>>): Set<String> {
        val seen = hashSetOf(from)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (seen.add(to)) queue += to
        return seen
    }

    /** The most arcs on one path; a cycle, which an acyclic layout never has, counts each module once. */
    private fun maxDepth(next: Map<String, List<String>>): Int {
        val depth = HashMap<String, Int>()
        val onPath = HashSet<String>()
        fun visit(node: String): Int {
            depth[node]?.let { return it }
            if (!onPath.add(node)) return 0
            val d = next[node].orEmpty().maxOfOrNull { visit(it) + 1 } ?: 0
            onPath.remove(node)
            depth[node] = d
            return d
        }
        return next.keys.maxOfOrNull(::visit) ?: 0
    }

    fun format(value: Double): String =
        if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) "%d".format(Locale.ROOT, value.toLong())
        else "%.2f".format(Locale.ROOT, value)

    /** A Markdown table of [before] and [after], with the change. */
    fun table(before: Map<String, Double>, after: Map<String, Double>, beforeLabel: String = "Before", afterLabel: String = "After"): String =
        buildString {
            appendLine("| Metric | $beforeLabel | $afterLabel | Change | What it counts |")
            appendLine("| --- | --- | --- | --- | --- |")
            for (key in (before.keys + after.keys).distinct()) {
                val b = before[key]
                val a = after[key]
                val change = if (a != null && b != null) (a - b).let { (if (it > 0) "+" else "") + format(it) } else ""
                val what = DESCRIPTIONS[key] ?: consumerDescription(key)
                appendLine("| $key | ${b?.let(::format) ?: ""} | ${a?.let(::format) ?: ""} | $change | $what |")
            }
        }

    private fun consumerDescription(key: String) = when (key.substringAfterLast('.')) {
        "classes" -> "classes the planned consumer reaches"
        "outside" -> "of them, in existing modules it doesn't take"
        "cantLoad" -> "of them, classes it can't load"
        "applications" -> "applications it reaches"
        else -> ""
    }
}
