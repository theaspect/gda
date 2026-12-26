package me.blzr.gda.optimize

/**
 * M8 (D197): the cuts that free a planned consumer. A consumer drags a whole module whatever few of its classes it
 * needs; a package subtree of that module could leave as a module of its own, but only once nothing the consumer reaches
 * still refers into it. Per consumer and subtree, the class references to cut (or invert) for the consumer's reach to
 * miss the subtree, and the classes the cut frees. Only references into the subtree may be cut (the consumer keeps
 * whatever else it reaches), so the minimum cut is every reference into the subtree from a class the consumer reaches
 * without passing through it. Greedy single moves can't find this: the cut alone changes nothing at module
 * level, and the subtree's move alone is held back by those references (R159: ten references from the shared code
 * into the old spreadsheet format kept it on every newer-format user).
 *
 * Each class pair is one reference to cut, whatever its count: what a person changes is the dependency, not each call.
 */
object Cuts {
    data class Cut(
        val consumer: String,
        val module: String,
        /** The package prefix whose classes would leave together. */
        val subtree: String,
        /** The subtree's classes the consumer reaches today. */
        val reachedInSubtree: Int,
        /** The class references to cut or invert, (from, to). */
        val references: List<Pair<String, String>>,
        /** The classes the consumer no longer reaches once they are cut: the subtree's and what only it led to. */
        val freed: Int,
        val reachedBefore: Int,
    )

    /**
     * The best cuts per consumer: those freeing at least [minClasses] with at most [maxReferences] references, by the
     * classes freed per reference cut, distinct cut sets only.
     */
    fun find(problem: Problem, minClasses: Int = 20, maxReferences: Int = 30, perConsumer: Int = 5): List<Cut> {
        val apps = problem.applications ?: return emptyList()
        if (apps.consumers.isEmpty()) return emptyList()
        val parents = problem.groups.associate { it.id to it.parent }
        val moduleLevel = problem.topLevel - 1
        fun module(atom: String): String = generateSequence(problem.atoms.getValue(atom)) { parents[it] }.toList()[moduleLevel - 1]
        val moduleOf = problem.atoms.keys.associateWith(::module)
        val frozen = problem.constraints.filterIsInstance<Constraint.Frozen>().flatMap { it.groups }.toSet()
        val next = HashMap<String, MutableSet<String>>()
        for (edge in problem.edges) if (edge.from.atom != edge.to.atom) next.getOrPut(edge.from.atom) { HashSet() } += edge.to.atom
        val byModule = problem.atoms.keys.groupBy { moduleOf.getValue(it) }
        val packages = byModule.mapValues { (_, classes) -> classes.groupBy(::packageOf) }

        val result = mutableListOf<Cut>()
        for (consumer in apps.consumers.sorted()) {
            val seeds = problem.externalUses.filter { it.group == consumer && !it.test }.map { it.atom }.toSet()
            if (seeds.isEmpty()) continue
            val reached = reach(seeds, next)
            val candidates = mutableListOf<Cut>()
            for ((module, classes) in byModule) {
                if (module in frozen) continue
                val reachedHere = classes.filter { it in reached }
                if (reachedHere.size < minClasses) continue
                val byPackage = packages.getValue(module)
                for (prefix in prefixes(reachedHere)) {
                    val subtree = byPackage.filterKeys { it == prefix || it.startsWith("$prefix.") }.values.flatMapTo(HashSet()) { it }
                    val inside = subtree.count { it in reached }
                    if (inside < minClasses || inside == reachedHere.size || subtree.any { it in seeds }) continue
                    val (cut, kept) = entering(seeds, subtree, next)
                    if (cut.size > maxReferences) continue
                    val freed = reached.size - kept
                    if (freed >= minClasses) candidates += Cut(consumer, module, prefix, inside, cut.sortedWith(compareBy({ it.first }, { it.second })), freed, reached.size)
                }
            }
            val seen = HashSet<List<Pair<String, String>>>()
            result += candidates.sortedWith(compareByDescending<Cut> { it.freed.toDouble() / it.references.size }.thenByDescending { it.freed }.thenBy { it.subtree })
                .filter { seen.add(it.references) }.take(perConsumer)
        }
        return result
    }

    fun section(cuts: List<Cut>): String = buildString {
        if (cuts.isEmpty()) return ""
        appendLine("## Cuts that free a consumer")
        appendLine()
        appendLine("Per planned consumer, a package subtree of a module it drags and the fewest class references to cut or invert")
        appendLine("for its reach to miss the subtree (a minimum cut, M8, D197). With them cut, the subtree can leave as a module of")
        appendLine("its own and the consumer stops carrying it; neither step alone shows a gain, so the moves above can't propose it.")
        appendLine("A reference in a method body has compatible cuts (a delegating static, a lookup by name); a type in a public")
        appendLine("signature waits for a major release.")
        appendLine()
        appendLine("| Consumer | Module | Subtree | Reached in it | References | Frees | Of |")
        appendLine("| --- | --- | --- | --- | --- | --- | --- |")
        for (c in cuts) appendLine("| ${c.consumer.substringAfter(':')} | `${c.module}` | `${c.subtree}` | ${c.reachedInSubtree} | ${c.references.size} | ${c.freed} | ${c.reachedBefore} |")
        for (c in cuts) {
            appendLine()
            appendLine("**${c.consumer.substringAfter(':')}, `${c.subtree}`**: cut ${c.references.size} to free ${c.freed}:")
            c.references.take(12).forEach { (from, to) -> appendLine("- `$from` → `$to`") }
            if (c.references.size > 12) appendLine("- and ${c.references.size - 12} more")
        }
    }

    private fun packageOf(atom: String) = atom.substringBefore('@').substringBefore('#').substringBeforeLast('.', "")

    /** The package prefixes of [classes] at least two segments deep, the shallow shared ones (`org`, `com.example`) aside. */
    private fun prefixes(classes: List<String>): Set<String> {
        val all = HashSet<String>()
        for (cls in classes) {
            val parts = packageOf(cls).split('.')
            for (n in 2..parts.size) all += parts.take(n).joinToString(".")
        }
        return all
    }

    private fun reach(seeds: Set<String>, next: Map<String, Set<String>>): Set<String> {
        val seen = seeds.toHashSet()
        val queue = ArrayDeque(seeds)
        while (queue.isNotEmpty()) {
            val from = queue.removeFirst()
            for (to in next[from].orEmpty()) if (seen.add(to)) queue += to
        }
        return seen
    }

    /**
     * The references into [subtree] from the classes [seeds] reach without passing through it, the minimum cut, and how
     * many classes those are: what the consumer still reaches once they are cut.
     */
    private fun entering(seeds: Set<String>, subtree: Set<String>, next: Map<String, Set<String>>): Pair<List<Pair<String, String>>, Int> {
        val outside = seeds.toHashSet()
        val queue = ArrayDeque(seeds)
        val cut = mutableListOf<Pair<String, String>>()
        while (queue.isNotEmpty()) {
            val from = queue.removeFirst()
            for (to in next[from].orEmpty()) if (to in subtree) cut += from to to else if (outside.add(to)) queue += to
        }
        return cut to outside.size
    }
}
