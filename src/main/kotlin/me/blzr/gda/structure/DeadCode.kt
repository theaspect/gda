package me.blzr.gda.structure

import me.blzr.gda.optimize.Problem

/**
 * What counts as called from outside our code (Q37): classes with one of [annotations] on them or their methods,
 * classes implementing or extending one of [supertypes] directly, classes with a `main` method, and [classes] listed
 * explicitly for what only the runtime shows.
 */
data class EntryPoints(
    val annotations: Set<String> = DEFAULT_ANNOTATIONS,
    val supertypes: Set<String> = DEFAULT_SUPERTYPES,
    val classes: Set<String> = emptySet(),
) {
    companion object {
        val DEFAULT_ANNOTATIONS = setOf(
            // A command-line framework's commands are called by it, like controllers (R045: subcommands moved into a
            // library; their framework, one top-level class with nested ones, weighs nothing in the library term).
            "picocli.CommandLine\$Command",
            "io.micronaut.http.annotation.Controller",
            "io.micronaut.scheduling.annotation.Scheduled",
            "io.micronaut.runtime.event.annotation.EventListener",
            "io.micronaut.context.annotation.Factory",
            "io.micronaut.context.annotation.Context",
            "io.micronaut.function.FunctionBean",
            "io.micronaut.management.endpoint.annotation.Endpoint",
            "io.micronaut.http.annotation.Filter",
            "io.micronaut.http.annotation.ServerFilter",
            "io.micronaut.aop.InterceptorBean",
        )
        val DEFAULT_SUPERTYPES = setOf(
            "com.amazonaws.services.lambda.runtime.RequestHandler",
            "com.amazonaws.services.lambda.runtime.RequestStreamHandler",
            "io.micronaut.http.server.exceptions.ExceptionHandler",
            "io.micronaut.context.event.ApplicationEventListener",
            "io.micronaut.http.filter.HttpServerFilter",
            "io.micronaut.management.health.indicator.HealthIndicator",
            "io.micronaut.aop.MethodInterceptor",
            "io.micronaut.core.convert.TypeConverter",
        )
    }
}

/**
 * Classes no entry point reaches (Q38): candidates for deletion, to be reviewed before any are trusted. A class is
 * reached through the problem's edges from a root, and an implementation is reached when its supertype is, since a
 * call may dispatch to it. Reflection, class names in configuration files and inlined constants stay invisible.
 */
object DeadCode {
    /**
     * [constantsOnly] are unreachable classes holding only constants: inlined, so their use can't be judged.
     * [testOnly]: unreachable classes some test uses (a test helper, a fixture's subject: not dead, not production's);
     * [aliasesOnly]: unreachable file facades referring to nothing, a file of typealiases (used through its aliases,
     * which bytecode doesn't show: R089 listed six, one alias named in 196 files). Q93.
     */
    data class Findings(
        val roots: Map<String, String>,
        val unreachable: Set<String>,
        val constantsOnly: Set<String> = emptySet(),
        val testOnly: Set<String> = emptySet(),
        val aliasesOnly: Set<String> = emptySet(),
    )

    /** The classes among [atoms] called from outside, each with why. */
    fun roots(atoms: Set<String>, bytecode: Map<String, Bytecode>, entry: EntryPoints, pinned: Set<String>, providers: Set<String> = emptySet()): Map<String, String> {
        val roots = mutableMapOf<String, String>()
        // A class name in two projects is an atom per project (`name@:project`): look for both spellings.
        fun atomOf(cls: String, project: String) = when {
            cls in atoms -> cls
            "$cls@$project" in atoms -> "$cls@$project"
            else -> null
        }
        for ((project, read) in bytecode) {
            for ((cls, names) in read.annotations) {
                val atom = atomOf(cls, project) ?: continue
                names.firstOrNull { it in entry.annotations }?.let { roots.putIfAbsent(atom, "@" + it.substringAfterLast('.')) }
            }
            for (cls in read.mains) atomOf(cls, project)?.let { roots.putIfAbsent(it, "main") }
            for (r in read.references) {
                if (r.kind != ReferenceKind.INHERIT || r.toClass !in entry.supertypes) continue
                atomOf(r.fromClass, project)?.let { roots.putIfAbsent(it, "implements " + r.toClass.substringAfterLast('.')) }
            }
        }
        for (cls in entry.classes) if (cls in atoms) roots.putIfAbsent(cls, "listed")
        // Found by ServiceLoader through its registration (SL1, D186).
        for (cls in providers) if (cls in atoms) roots.putIfAbsent(cls, "a service provider")
        // A Python package's __init__ runs on every import of the package (D154).
        for (cls in pinned) if (cls in atoms) roots.putIfAbsent(cls, if (cls.endsWith(".__init__")) "a package's __init__, run on its import" else "used by another project")
        return roots
    }

    fun find(
        problem: Problem, bytecode: Map<String, Bytecode>, entry: EntryPoints, pinned: Set<String>, testUsed: Set<String> = emptySet(),
        providers: Set<String> = emptySet(),
    ): Findings {
        val atoms = problem.atoms.keys
        val roots = roots(atoms, bytecode, entry, pinned, providers)

        val next = mutableMapOf<String, MutableSet<String>>()
        for (edge in problem.edges) next.getOrPut(edge.from.atom) { mutableSetOf() } += edge.to.atom
        // Dispatch: reaching a supertype reaches its implementations.
        for (read in bytecode.values) for (r in read.references) {
            if (r.kind == ReferenceKind.INHERIT && r.fromClass in atoms && r.toClass in atoms && r.fromClass != r.toClass) {
                next.getOrPut(r.toClass) { mutableSetOf() } += r.fromClass
            }
        }

        // A contract part (D106) dispatches to its implementation the same way (R058: 106 implementations whose core
        // callers call their contract instead showed as dead).
        for (atom in atoms) if (atom.endsWith("^") && atom.removeSuffix("^") in atoms) next.getOrPut(atom) { mutableSetOf() } += atom.removeSuffix("^")

        val reached = roots.keys.toMutableSet()
        val queue = ArrayDeque(reached)
        while (queue.isNotEmpty()) {
            for (cls in next[queue.removeFirst()].orEmpty()) if (reached.add(cls)) queue += cls
        }
        val holders = bytecode.values.flatMap { it.constantHolders }.toSet()
        val unreachable = atoms - reached
        val referring = bytecode.values.flatMapTo(HashSet()) { read -> read.references.map { it.fromClass } }
        val aliases = unreachable.filter { it.substringBefore('@').endsWith("Kt") && it.substringBefore('@') !in referring && it !in holders }.toSet()
        val tested = unreachable.filter { it.substringBefore('@').substringBefore('#').removeSuffix("^") in testUsed }.toSet() - holders - aliases
        return Findings(roots, unreachable - holders - aliases - tested, unreachable intersect holders, tested, aliases)
    }

    /** The report section: roots by kind, then the unreachable classes per module, frozen modules left out. */
    fun section(findings: Findings, moduleOf: (String) -> String, frozen: Set<String>, problem: Problem): String = buildString {
        val candidates = findings.unreachable.filter { moduleOf(it) !in frozen }
        val usedBy = problem.edges.groupBy({ it.to.atom }, { it.from.atom })
        appendLine("## Dead code candidates")
        appendLine()
        appendLine("Entry points: ${findings.roots.size} classes (" +
            findings.roots.values.groupingBy { if (it.startsWith("implements")) "implements …" else it }.eachCount()
                .entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" } + ").")
        val holders = findings.constantsOnly.filter { moduleOf(it) !in frozen }
        appendLine("Unreachable from them, outside frozen modules: ${candidates.size} classes, besides ${holders.size} that hold only")
        appendLine("constants, whose uses the compiler inlined (listed last). Candidates, not verdicts:")
        appendLine("reflection, class names in configuration files and inlined constants stay invisible; classes only tests use, and files of")
        appendLine("typealiases, are listed apart (Q93).")
        appendLine()
        appendLine("| Module | Unreachable | Classes |")
        appendLine("| --- | --- | --- |")
        for ((module, classes) in candidates.groupBy(moduleOf).entries.sortedByDescending { it.value.size }) {
            appendLine("| $module | ${classes.size} | ${classes.sorted().take(4).joinToString()}${if (classes.size > 4) ", …" else ""} |")
        }
        appendLine()
        appendLine("<details><summary>All ${candidates.size} candidates, with who uses them (only other candidates can)</summary>")
        appendLine()
        for (cls in candidates.sortedWith(compareBy(moduleOf, { it }))) {
            val users = usedBy[cls].orEmpty().distinct()
            appendLine("- `$cls` (${moduleOf(cls)})" + if (users.isEmpty()) ": no users" else ": used by ${users.size} other candidate(s)")
        }
        appendLine()
        appendLine("</details>")
        appendLine()
        val tested = findings.testOnly.filter { moduleOf(it) !in frozen }
        appendLine("<details><summary>${tested.size} unreachable classes only tests use (test helpers or untested leftovers: check, not delete)</summary>")
        appendLine()
        tested.sortedWith(compareBy(moduleOf, { it })).forEach { appendLine("- `$it` (${moduleOf(it)})") }
        appendLine()
        appendLine("</details>")
        appendLine()
        val aliases = findings.aliasesOnly.filter { moduleOf(it) !in frozen }
        appendLine("<details><summary>${aliases.size} file facades referring to nothing: files of typealiases, used through the aliases (can't be judged from bytecode)</summary>")
        appendLine()
        aliases.sortedWith(compareBy(moduleOf, { it })).forEach { appendLine("- `$it` (${moduleOf(it)})") }
        appendLine()
        appendLine("</details>")
        appendLine()
        appendLine("<details><summary>${holders.size} unreachable classes holding only constants (can't be judged from bytecode)</summary>")
        appendLine()
        holders.sortedWith(compareBy(moduleOf, { it })).forEach { appendLine("- `$it` (${moduleOf(it)})") }
        appendLine()
        appendLine("</details>")
        appendLine()
    }
}
