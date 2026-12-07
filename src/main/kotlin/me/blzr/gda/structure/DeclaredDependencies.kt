package me.blzr.gda.structure

import java.io.File

/**
 * Declared against used project dependencies (D083, the original `recommend` requirement). Declarations come from the
 * build files (`implementation(project(":x"))`, `api(project(":x"))`, the Groovy forms): the configuration says whether
 * a dependency is exported. Uses come from the main bytecode: a class of one project referring to a class of another.
 */
object DeclaredDependencies {
    private val KOTLIN = Regex("""\b(\w+)\s*\(\s*project\(\s*(?:path\s*=\s*)?["'](:[^"']+)["']\s*\)""")
    private val GROOVY = Regex("""\b(\w+)\s+project\(\s*(?:path\s*:\s*)?["'](:[^"']+)["']\s*\)""")

    /** Main-code configurations: a test or annotation-processor dependency isn't checked against main bytecode. */
    private val MAIN = setOf("api", "implementation", "compileOnly", "compileOnlyApi", "runtimeOnly")

    /** Per project, the projects its build file declares, with their configurations. */
    fun declared(projectDir: File, projects: Collection<String>): Map<String, Map<String, Set<String>>> =
        projects.associateWith { path ->
            val dir = if (path == ":") projectDir else File(projectDir, path.removePrefix(":").replace(':', '/'))
            val text = listOf("build.gradle.kts", "build.gradle").map { File(dir, it) }.filter { it.isFile }.joinToString("\n") { it.readText() }
            (KOTLIN.findAll(text) + GROOVY.findAll(text)).map { it.groupValues[1] to it.groupValues[2] }
                .filter { (configuration, _) -> configuration in MAIN }
                .groupBy({ it.second }, { it.first }).mapValues { it.value.toSet() }
        }

    /** Per project, the other projects its main classes refer to, with how many references. */
    fun used(bytecode: Map<String, Bytecode>): Map<String, Map<String, Int>> {
        val owners = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.groupBy({ it.first }, { it.second })
        return bytecode.mapValues { (project, read) ->
            val counts = HashMap<String, Int>()
            for (r in read.references) {
                if (r.generated) continue
                val targets = owners[r.toClass] ?: continue
                // A class name the project defines itself is its own; one defined in several others is ambiguous.
                if (project in targets || targets.size != 1) continue
                counts.merge(targets.single(), r.count, Int::plus)
            }
            counts
        }
    }

    /** The configurations whose dependencies land on the runtime classpath. */
    private val RUNTIME = setOf("api", "implementation", "runtimeOnly")

    /**
     * (A, B): A declares B for its runtime and no class of A refers to B (Q86): B stays on every classpath A is on
     * until the declaration goes, whatever the code does. `runtimeOnly` ones included: no code refers to them by design.
     */
    fun stale(declared: Map<String, Map<String, Set<String>>>, used: Map<String, Map<String, Int>>): Set<Pair<String, String>> =
        declared.flatMap { (project, deps) ->
            deps.filter { (dep, configurations) -> dep != project && configurations.any { it in RUNTIME } && (used[project]?.get(dep) ?: 0) == 0 }
                .keys.map { project to it }
        }.toSet()

    /**
     * (A, B) → M for each declaration [stale] would list where A uses a module of M, what B exports through `api`
     * (transitively, B's own `api` exports' too): the line isn't dead, it carries those modules (R079: a library
     * declared an API module for the client that module re-exports). It holds while A uses any of M.
     */
    fun reexported(declared: Map<String, Map<String, Set<String>>>, used: Map<String, Map<String, Int>>): Map<Pair<String, String>, Set<String>> {
        fun exports(module: String): Set<String> {
            val seen = HashSet<String>()
            val queue = ArrayDeque(listOf(module))
            while (queue.isNotEmpty()) for ((dep, configurations) in declared[queue.removeFirst()].orEmpty()) {
                if ("api" in configurations && dep != module && seen.add(dep)) queue += dep
            }
            return seen
        }
        return stale(declared, used).mapNotNull { arc ->
            val via = exports(arc.second) - arc.first
            arc.takeIf { used[arc.first].orEmpty().any { (dep, count) -> count > 0 && dep in via } }?.let { it to via }
        }.toMap()
    }

    /**
     * The stale declarations priced (Q86): what deleting each alone takes off the applications' classpaths, and all
     * together, from [savings] (`Layout.staleSavings`, its null key the total).
     */
    fun staleSection(
        savings: Map<Pair<String, String>?, me.blzr.gda.optimize.Layout.Saving>,
        /** Declarations used through their `api` exports ([reexported]): listed apart, to replace by direct ones. */
        reexported: Map<Pair<String, String>, Set<String>> = emptyMap(),
        limit: Int = 30,
    ): String = buildString {
        if (savings.isEmpty() && reexported.isEmpty()) return ""
        val all = savings[null] ?: me.blzr.gda.optimize.Layout.Saving(0, 0, emptySet())
        val rows = savings.filterKeys { it != null }.entries.sortedWith(
            compareByDescending<Map.Entry<Pair<String, String>?, me.blzr.gda.optimize.Layout.Saving>> { it.value.libraryBytes }
                .thenByDescending { it.value.dragged }.thenBy { "${it.key}" },
        )
        appendLine("## Stale project declarations")
        appendLine()
        appendLine(
            "Project dependencies a build file declares for the runtime that no class of the module uses (Q86, D128), on " +
                "the starting layout: each keeps its module, and what that brings, on the applications' classpaths whatever " +
                "moves. *Alone*: what deleting that line only would take off (another declaration may bring the same). " +
                "Deleting them all: ${mb(all.libraryBytes)} MB of libraries and ${all.dragged} classes over " +
                "${all.applications.size} applications${if (all.applications.isEmpty()) "" else " (${all.applications.sorted().joinToString()})"}.",
        )
        appendLine()
        appendLine("| Declaration | Libraries alone (MB) | Classes alone | Applications |")
        appendLine("| --- | ---: | ---: | --- |")
        for ((arc, s) in rows.take(limit)) appendLine("| ${arc!!.first} → ${arc.second} | ${mb(s.libraryBytes)} | ${s.dragged} | ${s.applications.sorted().joinToString()} |")
        if (rows.size > limit) appendLine("| ${rows.size - limit} more | | | |")
        appendLine()
        if (reexported.isEmpty()) return@buildString
        appendLine(
            "Used only through what they export by `api` (R079): not stale, each holds while its module uses one of " +
                "those exports, and a move ending the last use deletes it. Replacing it by the modules used takes the " +
                "rest of its exports off the classpaths.",
        )
        appendLine()
        appendLine("| Declaration | Its `api` exports |")
        appendLine("| --- | --- |")
        for ((arc, via) in reexported.entries.sortedBy { "${it.key}" }) appendLine("| ${arc.first} → ${arc.second} | ${via.sorted().joinToString()} |")
        appendLine()
    }

    private fun mb(bytes: Long) = "%.1f".format(java.util.Locale.ROOT, bytes / 1e6)

    data class Finding(val project: String, val dependency: String, val kind: String, val detail: String)

    /** [project]'s source file [file] imports [imported], a class of [dependency]; [constant]: a holder of inlined constants. */
    data class Import(val project: String, val file: String, val imported: String, val dependency: String, val used: Boolean, val constant: Boolean)

    private val IMPORT = Regex("""(?m)^\s*import\s+([\w.]+)(\.\*)?(?:\s+as\s+\w+)?\s*;?\s*$""")

    /**
     * Imports of other projects' classes in each project's main sources. Bytecode can't see an unused import (the
     * compiler drops it), yet the compiler still needs the imported module: such an import keeps a dependency that no
     * class uses. [used]: the project's bytecode refers to the class; a constant holder's uses are inlined, so it counts
     * as needed. `import a.b.C.D` resolves to the longest prefix that is a class; a wildcard to its package's classes.
     */
    fun imports(projectDir: File, bytecode: Map<String, Bytecode>, projects: Collection<String>): List<Import> {
        val owners = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.groupBy({ it.first }, { it.second })
        val byPackage = owners.keys.groupBy { it.substringBeforeLast('.', "") }
        val holders = bytecode.values.flatMapTo(HashSet()) { it.constantHolders }
        fun owner(cls: String) = owners[cls]?.singleOrNull()
        return projects.filter { it in bytecode }.flatMap { project ->
            val read = bytecode.getValue(project)
            val referenced = read.references.mapTo(HashSet()) { it.toClass }
            val dir = if (project == ":") projectDir else File(projectDir, project.removePrefix(":").replace(':', '/'))
            listOf("src/main/kotlin", "src/main/java").map { File(dir, it) }.filter { it.isDirectory }
                .flatMap { root -> root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.map { root to it } }
                .flatMap { (root, file) ->
                    val path = file.relativeTo(projectDir).invariantSeparatorsPath
                    IMPORT.findAll(file.readText()).flatMap { m ->
                        val name = m.groupValues[1]
                        val classes = if (m.groupValues[2].isNotEmpty()) byPackage[name].orEmpty()
                        else generateSequence(name) { n -> n.substringBeforeLast('.', "").ifEmpty { null } }.firstOrNull { it in owners }?.let(::listOf).orEmpty()
                        classes.mapNotNull { cls ->
                            val dependency = owner(cls)?.takeIf { it != project } ?: return@mapNotNull null
                            Import(project, path, cls, dependency, cls in referenced, cls in holders)
                        }.asSequence()
                    }.toList()
                }
        }
    }

    /**
     * Declared but unused (a runtime-only or reflective use would show as unused: check before removing), used but
     * not declared (it arrives through another module's `api`: declare it, so removing that one doesn't break this).
     */
    fun compare(declared: Map<String, Map<String, Set<String>>>, used: Map<String, Map<String, Int>>, imports: List<Import> = emptyList()): List<Finding> = buildList {
        val importsOf = imports.groupBy { it.project to it.dependency }
        for ((project, deps) in declared) {
            val uses = used[project].orEmpty()
            for ((dep, configurations) in deps) {
                if (dep in uses || "runtimeOnly" in configurations) continue
                add(Finding(project, dep, "declared, unused", configurations.sorted().joinToString() + "; " + importNote(importsOf[project to dep].orEmpty())))
            }
            for ((dep, count) in uses) if (dep !in deps) add(Finding(project, dep, "used, not declared", "$count references"))
        }
    }.sortedWith(compareBy({ it.kind }, { it.project }, { it.dependency }))

    /** What stands between a declared, unused dependency and its removal: no import, unused imports, or inlined constants. */
    private fun importNote(imports: List<Import>): String {
        if (imports.isEmpty()) return "no import: delete the declaration"
        val constants = imports.filter { it.constant }
        if (constants.isNotEmpty()) return "imports inlined constants (${constants.map { it.imported.substringAfterLast('.') }.distinct().sorted().joinToString()}): needed to compile"
        val files = imports.map { it.file.substringAfterLast('/') }.distinct().sorted()
        return "${imports.size} unused import(s) in ${files.take(3).joinToString()}${if (files.size > 3) ", …" else ""}: remove them, then the declaration"
    }

    fun section(findings: List<Finding>): String = buildString {
        if (findings.isEmpty()) return ""
        appendLine("## Declared and used project dependencies")
        appendLine()
        appendLine(
            "From the build files and the main bytecode (D083). *Declared, unused*: no main class refers to the module (a " +
                "runtime-only, reflective or resource use wouldn't show: check before removing). *Used, not declared*: it " +
                "arrives through another module's `api`; declare it, so removing that one doesn't break this.",
        )
        appendLine()
        appendLine("| Project | Dependency | Finding | Detail |")
        appendLine("| --- | --- | --- | --- |")
        for (f in findings) appendLine("| ${f.project} | ${f.dependency} | ${f.kind} | ${f.detail} |")
        appendLine()
    }
}
