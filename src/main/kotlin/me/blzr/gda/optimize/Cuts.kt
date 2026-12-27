package me.blzr.gda.optimize

import me.blzr.gda.structure.Exposure

/**
 * M8 (D197, D200): the cuts that free a planned consumer. A consumer drags a whole module whatever few of its classes it
 * needs; a package subtree of that module could leave as a module of its own, but only once nothing the consumer reaches
 * still refers into it. Per consumer and subtree, the class references to cut (or invert) for the consumer's reach to
 * miss the subtree, and the classes the cut frees. Only references into the subtree may be cut (the consumer keeps
 * whatever else it reaches), so the minimum cut is every reference into the subtree from a class the consumer reaches
 * without passing through it. Greedy single moves can't find this: the cut alone changes nothing at module
 * level, and the subtree's move alone is held back by those references (R159: ten references from the shared code
 * into the old spreadsheet format kept it on every newer-format user).
 *
 * Each class pair is one reference to cut, whatever its count: what a person changes is the dependency, not each call.
 *
 * Each cut also gets its plan (D200): how far each reference shows in the API (a minor release can cut a reference in a
 * method body or an `@Internal` signature, a public signature waits for a major one), what the consumer needs once the
 * minor-release cuts alone are made, and the subtree's move as a module of its own: the module's other classes that
 * refer into it and the consumer no longer reaches once cut move along (else the old module keeps depending on it),
 * and the classes the consumer's modules carry before and after.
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
        /** How far each reference shows in the API; a reference absent is in method bodies only. */
        val exposures: Map<Pair<String, String>, Exposure> = emptyMap(),
        /** The classes the consumer still reaches once only the references a minor release can cut are cut. */
        val reachedAfterMinor: Int = reachedBefore,
        /** The module's classes the consumer no longer reaches once cut that refer into the subtree, directly or through each other: they leave with it. */
        val along: List<String> = emptyList(),
        /** The classes the consumer's modules hold, before, and after the cut and the subtree's move. */
        val carriedBefore: Int = 0,
        val carriedAfter: Int = 0,
        /** The modules the consumer reaches that still depend on the new module once it has left, so it stays carried. */
        val stillCarriedThrough: List<String> = emptyList(),
        /** The class files' bytes (D201) of what the consumer needs before, once the minor-release cuts are made, and of what the cut frees. */
        val reachedBeforeBytes: Long = 0,
        val reachedAfterMinorBytes: Long = 0,
        val freedBytes: Long = 0,
        /** The class files' bytes of the classes carried before and after the move. */
        val carriedBeforeBytes: Long = 0,
        val carriedAfterBytes: Long = 0,
    ) {
        /** The references a minor release can cut: not in a public signature, nor thrown to callers. */
        val compatible: List<Pair<String, String>> get() = references.filter { minor(exposures[it]) }

        /** A short stable key for the fingerprint: who, where, and what is cut. */
        val key: String get() = sha("$consumer|$module|$subtree|" + references.joinToString(";") { "${it.first}>${it.second}" }).take(12)
    }

    /**
     * The best cuts per consumer: those freeing at least [minClasses] with at most [maxReferences] references, by the
     * classes freed per reference cut, distinct cut sets only. [exposure] says how far a class reference shows in the
     * API (classes, not atoms), null for a body-only one; [bytes] an atom's class files' size (D201), 0 when unknown.
     */
    fun find(
        problem: Problem, minClasses: Int = 20, maxReferences: Int = 30, perConsumer: Int = 5,
        exposure: (String, String) -> Exposure? = { _, _ -> null },
        bytes: (String) -> Long = { 0 },
    ): List<Cut> {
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
                .map { plan(it, seeds, next, byModule, packages.getValue(it.module), moduleOf, exposure, bytes) }
        }
        return result
    }

    /** The cut's plan (D200): its references' exposure, the minor release's reach, what moves along, the carried classes. */
    private fun plan(
        cut: Cut, seeds: Set<String>, next: Map<String, Set<String>>, byModule: Map<String, List<String>>,
        byPackage: Map<String, List<String>>, moduleOf: Map<String, String>, exposure: (String, String) -> Exposure?,
        bytes: (String) -> Long,
    ): Cut {
        val exposures = cut.references.mapNotNull { ref -> exposure(classOf(ref.first), classOf(ref.second))?.let { ref to it } }.toMap()
        val minorCut = cut.references.filter { minor(exposures[it]) }.toSet()
        val afterMinor = reach(seeds, without(next, minorCut))
        fun weigh(classes: Collection<String>) = classes.sumOf(bytes)

        // The module's classes the consumer no longer reaches once cut (never, or only through the subtree) that refer
        // into the subtree, directly or through each other.
        val kept = reach(seeds, without(next, cut.references.toSet()))
        val reachedBytes = weigh(reach(seeds, next))
        val subtree = byPackage.filterKeys { it == cut.subtree || it.startsWith("${cut.subtree}.") }.values.flatMapTo(HashSet()) { it }
        val referrers = HashMap<String, MutableList<String>>()
        for (from in byModule.getValue(cut.module)) if (from !in subtree && from !in kept) for (to in next[from].orEmpty()) referrers.getOrPut(to) { mutableListOf() } += from
        val leaving = HashSet(subtree)
        val queue = ArrayDeque(subtree)
        while (queue.isNotEmpty()) for (from in referrers[queue.removeFirst()].orEmpty()) if (leaving.add(from)) queue += from
        val along = (leaving - subtree).sorted()

        // Carried: the classes of every module the consumer's modules reach, before, and once cut and moved.
        val sizes = byModule.mapValues { it.value.size }
        val moduleBytes = byModule.mapValues { weigh(it.value) }
        val movedBytes = moduleBytes + (cut.module to moduleBytes.getValue(cut.module) - weigh(leaving)) + ("${cut.module}/${cut.subtree}" to weigh(leaving))
        val newModule = "${cut.module}/${cut.subtree}"
        val movedOf = { atom: String -> if (atom in leaving) newModule else moduleOf.getValue(atom) }
        val movedSizes = sizes + (cut.module to sizes.getValue(cut.module) - leaving.size) + (newModule to leaving.size)
        val cutNext = without(next, cut.references.toSet())
        val before = carried(seeds, next, moduleOf::getValue)
        val after = carried(seeds, cutNext, movedOf)
        val intoNew = cutNext.filter { (from, to) -> movedOf(from) != newModule && to.any { movedOf(it) == newModule } }.keys.mapTo(HashSet(), movedOf)
        val through = if (newModule !in after) emptyList() else after.filter { it in intoNew }.sorted()
        return cut.copy(
            exposures = exposures, reachedAfterMinor = afterMinor.size, along = along,
            carriedBefore = before.sumOf { sizes[it] ?: 0 }, carriedAfter = after.sumOf { movedSizes[it] ?: 0 }, stillCarriedThrough = through,
            reachedBeforeBytes = reachedBytes, reachedAfterMinorBytes = weigh(afterMinor), freedBytes = reachedBytes - weigh(kept),
            carriedBeforeBytes = before.sumOf { moduleBytes[it] ?: 0 }, carriedAfterBytes = after.sumOf { movedBytes[it] ?: 0 },
        )
    }

    /** [needs]: each consumer's needed classes and their class files' bytes (D201), a table ahead of the cuts. */
    fun section(cuts: List<Cut>, needs: Map<String, Pair<Int, Long>> = emptyMap()): String = buildString {
        if (cuts.isEmpty()) return ""
        appendLine("## Cuts that free a consumer")
        appendLine()
        if (needs.isNotEmpty()) {
            appendLine("What each consumer needs: the classes its classes reach, and their class files' size (nested classes included;")
            appendLine("the size depends on the compiler, so it is not in the fingerprint).")
            appendLine()
            appendLine("| Consumer | Needs, classes | Class files |")
            appendLine("| --- | ---: | ---: |")
            for ((consumer, need) in needs.toSortedMap()) appendLine("| ${consumer.substringAfter(':')} | ${need.first} | ${kb(need.second)} |")
            appendLine()
        }
        appendLine("Per planned consumer, a package subtree of a module it drags and the fewest class references to cut or invert")
        appendLine("for its reach to miss the subtree (a minimum cut, M8, D197). With them cut, the subtree can leave as a module of")
        appendLine("its own and the consumer stops carrying it; neither step alone shows a gain, so the moves above can't propose it.")
        appendLine("Each reference's kind is read from the bytecode (D200): in method bodies only, a minor release can cut it (a")
        appendLine("delegating static, a default method, a lookup by name); in an `@Internal` signature, a minor release with a note;")
        appendLine("thrown to callers, in a public signature or a supertype, only a major release. *Needs*: the classes the consumer")
        appendLine("reaches; *carries*: the classes of the modules it reaches, once the subtree, with the classes moving along, is a")
        appendLine("module of its own.")
        appendLine()
        appendLine("| Consumer | Module | Subtree | Reached in it | References | Minor | Frees | Of | Needs after a minor release | Carries | After the move |")
        appendLine("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")
        for (c in cuts) appendLine("| ${c.consumer.substringAfter(':')} | `${c.module}` | `${c.subtree}` | ${c.reachedInSubtree} | ${c.references.size} | " +
            "${c.compatible.size} | ${c.freed} | ${c.reachedBefore} | ${c.reachedAfterMinor} | ${c.carriedBefore} | ${c.carriedAfter} |")
        for (c in cuts) {
            appendLine()
            val freedBytes = if (c.reachedBeforeBytes == 0L) "" else ", ${kb(c.freedBytes)} of class files"
            val minorBytes = if (c.reachedBeforeBytes == 0L) "" else " (${kb(c.reachedBeforeBytes)} → ${kb(c.reachedAfterMinorBytes)})"
            appendLine("**${c.consumer.substringAfter(':')}, `${c.subtree}`**: cut ${c.references.size} to free ${c.freed}$freedBytes" +
                " (${c.compatible.size} in a minor release, needs ${c.reachedBefore} → ${c.reachedAfterMinor}$minorBytes):")
            c.references.take(12).forEach { ref -> appendLine("- `${ref.first}` → `${ref.second}`${kind(c.exposures[ref])}") }
            if (c.references.size > 12) appendLine("- and ${c.references.size - 12} more")
            val alongText = if (c.along.isEmpty()) "no other class of `${c.module}` moves with it" else
                "${c.along.size} other classes of `${c.module}` the consumer no longer reaches move with it (they refer into it): " +
                    c.along.take(6).joinToString(", ") { "`$it`" } + if (c.along.size > 6) ", …" else ""
            appendLine()
            val carriedBytes = if (c.carriedBeforeBytes == 0L) "" else " (${kb(c.carriedBeforeBytes)} → ${kb(c.carriedAfterBytes)})"
            appendLine("As a module of its own: $alongText; the consumer carries ${c.carriedBefore} → ${c.carriedAfter} classes$carriedBytes" +
                if (c.stillCarriedThrough.isEmpty()) "." else ", the new module still reached through ${c.stillCarriedThrough.joinToString(", ") { "`$it`" }}.")
        }
    }

    /** The fingerprint lines of the cuts (RS2): `cut <key> <references> <minor> <frees> <carried after>`. */
    fun fingerprint(cuts: List<Cut>): List<String> = cuts.map { c ->
        "cut ${c.key} ${c.references.size} ${c.compatible.size} ${c.freed} ${c.carriedAfter} # ${c.consumer.substringAfter(':')}: ${c.subtree}"
    }

    /** Bytes in kilobytes of 1 000, digits grouped by a space: `612 kB`, `9 104 kB`. */
    fun kb(bytes: Long): String = "%,d kB".format(java.util.Locale.ROOT, (bytes + 500) / 1000).replace(',', ' ')

    private fun kind(exposure: Exposure?) = when (exposure) {
        null -> " (body)"
        Exposure.INTERNAL -> " (`@Internal` signature)"
        Exposure.THROWN -> " (thrown to callers: a major release)"
        Exposure.PUBLIC -> " (public signature: a major release)"
    }

    private fun minor(exposure: Exposure?) = exposure == null || exposure == Exposure.INTERNAL

    private fun classOf(atom: String) = atom.substringBefore('@').substringBefore('#')

    private fun packageOf(atom: String) = classOf(atom).substringBeforeLast('.', "")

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

    private fun without(next: Map<String, Set<String>>, cut: Set<Pair<String, String>>): Map<String, Set<String>> {
        if (cut.isEmpty()) return next
        val byFrom = cut.groupBy({ it.first }, { it.second })
        return next.mapValues { (from, to) -> byFrom[from]?.let { removed -> to - removed.toSet() } ?: to }
    }

    /** The modules the seeds' modules reach through the class references, with [moduleOf] placing each class. */
    private fun carried(seeds: Set<String>, next: Map<String, Set<String>>, moduleOf: (String) -> String): Set<String> {
        val arcs = HashMap<String, MutableSet<String>>()
        for ((from, targets) in next) {
            val m = moduleOf(from)
            for (to in targets) moduleOf(to).let { if (it != m) arcs.getOrPut(m) { HashSet() } += it }
        }
        return reach(seeds.mapTo(HashSet(), moduleOf), arcs)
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

    private fun sha(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
