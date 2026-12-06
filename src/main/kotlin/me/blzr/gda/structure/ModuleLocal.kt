package me.blzr.gda.structure

import me.blzr.gda.optimize.Problem

/**
 * Public classes only their own module uses (K3): candidates for Kotlin `internal` (or Java package-private), a
 * smaller surface each module shows the others. Read from the class references (other modules' code and tests), the
 * entry points and beans left out (called from outside or wired by the container), and from the sources: a class
 * already declared `internal` or `private` is no candidate (the bytecode can't tell: an `internal` class is public in
 * it).
 */
object ModuleLocal {
    data class Candidate(val module: String, val cls: String)

    private val DECLARATION = Regex("""^\s*((?:\w+\s+)*)(?:class|interface|object|enum\s+class|data\s+class|sealed\s+class|abstract\s+class|open\s+class|annotation\s+class)\s+(\w+)""", RegexOption.MULTILINE)

    /** Whether the source declares [simpleName] public: no `internal`, `private` (Kotlin) nor package-private (Java). */
    fun declaredPublic(source: String, simpleName: String, java: Boolean): Boolean {
        val match = DECLARATION.findAll(source).firstOrNull { it.groupValues[2] == simpleName } ?: return false
        val modifiers = match.groupValues[1].split(Regex("\\s+")).toSet()
        return if (java) "public" in modifiers else "internal" !in modifiers && "private" !in modifiers
    }

    /**
     * Candidates per module: atoms no other module's code or tests refer to, not entry points nor beans, declared
     * public in [sourceOf] (the class's source text and whether it is Java; null: unknown, no candidate).
     */
    fun find(problem: Problem, moduleOf: (String) -> String, excluded: Set<String>, sourceOf: (String) -> Pair<String, Boolean>?): List<Candidate> {
        val referenced = problem.edges.mapTo(HashSet()) { it.to.atom }
        val usedFromOutside = HashSet<String>()
        for (edge in problem.edges) if (moduleOf(edge.from.atom) != moduleOf(edge.to.atom)) usedFromOutside += edge.to.atom
        for (use in problem.externalUses) if (use.group != moduleOf(use.atom)) usedFromOutside += use.atom
        return problem.atoms.keys.asSequence()
            .filter { it !in usedFromOutside && it !in excluded }
            .filter { it in referenced }
            .mapNotNull { atom ->
                val (source, java) = sourceOf(atom) ?: return@mapNotNull null
                atom.takeIf { declaredPublic(source, atom.substringBefore('@').substringAfterLast('.').substringBefore('$'), java) }
            }
            .map { Candidate(moduleOf(it), it) }.toList()
    }

    fun section(candidates: List<Candidate>, limit: Int = 30): String = buildString {
        if (candidates.isEmpty()) return ""
        appendLine("## Public, but only their module uses them")
        appendLine()
        appendLine(
            "Classes declared public that no other module's code or tests refer to, entry points and beans aside (K3): " +
                "candidates for `internal` (Kotlin) or package-private (Java), so each module shows the others less. " +
                "${candidates.size} classes in ${candidates.map { it.module }.distinct().size} modules. Check reflection and " +
                "frameworks first: a class found by name stays public.",
        )
        appendLine()
        appendLine("| Module | Candidates | Examples |")
        appendLine("| --- | ---: | --- |")
        for ((module, list) in candidates.groupBy { it.module }.entries.sortedByDescending { it.value.size }.take(limit)) {
            appendLine("| $module | ${list.size} | ${list.take(4).joinToString { "`${it.cls.substringBefore('@').substringAfterLast('.')}`" }} |")
        }
        appendLine()
    }
}
