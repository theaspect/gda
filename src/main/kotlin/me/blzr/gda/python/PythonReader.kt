package me.blzr.gda.python

import me.blzr.gda.model.ProjectInfo
import me.blzr.gda.structure.Bytecode
import me.blzr.gda.structure.Reference
import me.blzr.gda.structure.ReferenceKind
import me.blzr.gda.structure.SplitScope
import me.blzr.gda.structure.StructureCache
import java.io.File

/**
 * Reads a Python project into the same [StructureCache.Read] a Gradle build gives (D147), so the optimizer, the cost
 * terms and the reports work on it unchanged. Nothing of the project runs: [PythonParser] parses only.
 *
 * - **Atoms** are Python modules (files): a file is the unit of a move (Q22). A package's `__init__.py` is the atom
 *   `pkg.__init__`, so its package is `pkg`.
 * - **Modules** (gda's projects) are the root package's direct subpackages, `:root.sub`; files directly in the root
 *   package form `:root`. A package holding only an `__init__.py` and subpackages is descended into (`plugins` with
 *   `plugins.csv` and `plugins.mail` gives two modules), its `__init__` going to the module above.
 * - **References** come from imports, resolved to the project's atoms (an import inside a function is
 *   [ReferenceKind.DEFERRED], one under `if TYPE_CHECKING:` [ReferenceKind.TYPE_ONLY], PY7); `from pkg import Name` through `pkg/__init__.py`
 *   follows its re-export to the module defining the name. A reference's count is how often the bound name is used,
 *   at least once; a name used as a class base makes an inheritance reference.
 * - **Configured modules** (`python.module.<name> = a.b, a.c.d`, D151) override that rule: the files under each listed
 *   package, or the listed files, form the module `:<name>`, the longest listed prefix winning. A plugin that is
 *   one file in a shared package (`steps/ocr.py`) becomes a module of its own.
 * - **Module dependencies** are the imports between modules: Python declares none.
 * - **Tests** (`tests/`, `test/`) are fixed users: each test file belongs to its own atom (`test_blocks.py` →
 *   `….blocks`, else the atom most of its references go to), and its other references hold their atoms in place.
 */
object PythonReader {
    private val BUILD_FILES = listOf("settings.gradle", "settings.gradle.kts", "build.gradle", "build.gradle.kts")
    private val PYTHON_FILES = listOf("pyproject.toml", "setup.py", "setup.cfg")

    /** A Python project: a `pyproject.toml`, `setup.py` or `setup.cfg`, and no Gradle build. */
    fun isPythonProject(dir: File): Boolean =
        BUILD_FILES.none { File(dir, it).isFile } && PYTHON_FILES.any { File(dir, it).isFile }

    /** Where the sources and the tests are: a `src/` layout if `src` holds a package, else the project's root. */
    data class Layout(val sourceRoot: File, val testRoots: List<File>)

    fun layout(dir: File): Layout {
        val src = File(dir, "src")
        val sourceRoot = if (src.listFiles()?.any { File(it, "__init__.py").isFile } == true) src else dir
        return Layout(sourceRoot, listOf("tests", "test").map { File(dir, it) }.filter { it.isDirectory })
    }

    fun read(dir: File, parser: PythonParser, progress: (String) -> Unit = {}, modules: Map<String, List<String>> = emptyMap()): StructureCache.Read {
        val layout = layout(dir)
        progress("parsing the Python sources under ${layout.sourceRoot} and ${layout.testRoots.size} test folders")
        val roots = parser.parse(listOf(layout.sourceRoot) + layout.testRoots)
        val testNames = layout.testRoots.map { it.name }.toSet()
        // A source file belongs to a top-level package (its first segment holds an __init__.py), not to the tests.
        val topPackages = roots.first().files.filter { it.isPackage && it.module.count { c -> c == '.' } == 1 }
            .map { it.module.substringBefore('.') }.filter { it !in testNames }.toSet()
        val sources = roots.first().files.filter { it.module.substringBefore('.') in topPackages }
        val tests = roots.drop(1).flatMap { it.files }
        sources.filter { it.error != null }.forEach { progress("not parsed: ${it.path}: ${it.error}") }
        progress("parsed ${sources.size} source files and ${tests.size} test files")
        return Model(sources, tests, modules).read()
    }

    /** The project's atoms and the rules resolving imports to them. */
    private class Model(val sources: List<PyFile>, val tests: List<PyFile>, modules: Map<String, List<String>> = emptyMap()) {
        /** Configured modules (D151): each listed package or file → its module, longest first. */
        val configured: List<Pair<String, String>> = modules.flatMap { (name, prefixes) -> prefixes.map { it to ":$name" } }
            .sortedByDescending { it.first.length }

        val atoms = sources.map { it.module }.toSet()
        val packages = sources.filter { it.isPackage }.map { packageOf(it.module) }.toSet()
        val fileOf = sources.associateBy { it.module }

        /** Packages descended into: an `__init__.py` and subpackages, no module of their own. */
        val passThrough = packages.filter { pkg ->
            sources.none { !it.isPackage && packageOf(it.module) == pkg } && packages.any { it.startsWith("$pkg.") }
        }.toSet()

        fun packageOf(module: String) = if (module.endsWith(".__init__")) module.removeSuffix(".__init__") else module.substringBeforeLast('.', "")

        /** The gda module an atom belongs to. */
        fun projectOf(atom: String): String {
            configured.firstOrNull { (prefix, _) -> atom == prefix || atom.startsWith("$prefix.") }?.let { return it.second }
            val pkg = packageOf(atom)
            val segments = pkg.split('.')
            var key = segments[0]
            var i = 1
            while (i < segments.size) {
                val next = "$key.${segments[i]}"
                // A pass-through package's own __init__ stays with the module above it.
                if (next == pkg && atom.endsWith(".__init__") && next in passThrough) break
                key = next
                i++
                if (key !in passThrough) break
            }
            return ":$key"
        }

        /** The atom a dotted module name means: the module itself, or a package's `__init__`. */
        fun atomOf(dotted: String): String? = when {
            dotted in atoms && !dotted.endsWith(".__init__") -> dotted
            "$dotted.__init__" in atoms -> "$dotted.__init__"
            else -> null
        }

        /** The absolute module a `from` import starts from, or null when it climbs out of the project. */
        fun base(file: PyFile, imp: PyImport): String? {
            if (imp.level == 0) return imp.module
            val pkg = packageOf(file.module).split('.').filter { it.isNotEmpty() }
            if (imp.level - 1 > pkg.size) return null
            return (pkg.dropLast(imp.level - 1) + listOfNotNull(imp.module)).joinToString(".").ifEmpty { null }
        }

        /** PY21: each name [file]'s imports bind, local ones too, to the project's file it reaches. */
        fun boundFiles(file: PyFile): Map<String, String> = buildMap {
            for (imp in file.imports) when (imp.kind) {
                "import" -> imp.module?.let { module ->
                    val atom = generateSequence(module) { it.substringBeforeLast('.', "").ifEmpty { null } }.firstNotNullOfOrNull(::atomOf)
                    if (atom != null) put(imp.alias ?: module.substringBefore('.'), atom)
                }
                "from" -> base(file, imp)?.let { base ->
                    for ((name, alias) in imp.names) (atomOf("$base.$name") ?: atomOf(base))?.let { put(alias ?: name, it) }
                }
            }
        }

        /** What each package's `__init__` binds by `from … import`: name → (atom, member), for re-exports. */
        val reexports: Map<String, Map<String, Pair<String, String>>> = sources.filter { it.isPackage }.associate { init ->
            init.module to init.imports.filter { it.kind == "from" }.flatMap { imp ->
                val base = base(init, imp) ?: return@flatMap emptyList()
                imp.names.filter { it.first != "*" }.mapNotNull { (name, alias) ->
                    val target = atomOf("$base.$name")?.let { it to "" } ?: atomOf(base)?.let { it to name } ?: return@mapNotNull null
                    (alias ?: name) to target
                }
            }.toMap()
        }

        /** [member] of [atom], following `__init__` re-exports to the module defining it (a few hops at most). */
        fun follow(atom: String, member: String): Pair<String, String> {
            var at = atom to member
            repeat(4) {
                val next = reexports[at.first]?.get(at.second) ?: return at
                if (next == at) return at
                at = next
            }
            return at
        }

        /** Every reference [file] makes to the project's atoms. */
        fun references(file: PyFile): List<Reference> {
            val out = mutableListOf<Reference>()
            val bases = file.classes.flatMap { it.bases }
            var current: PyImport? = null
            val defs = file.defUses.keys + file.defChains.keys
            /**
             * A reference to [to], [count] uses of [bound]. PY16: from each top-level function using it ([inDef] counts
             * its uses there), so a file can split into parts; from module-level code (`""`) when none does.
             */
            fun add(to: Pair<String, String>, count: Int, bound: String, inDef: ((Map<String, Int>, Map<String, Int>) -> Int)? = null) {
                if (to.first == file.module) return
                val imp = current
                val kind = when {
                    imp != null && imp.typeOnly -> ReferenceKind.TYPE_ONLY
                    imp != null && imp.local -> ReferenceKind.DEFERRED
                    bases.any { it == bound || it.startsWith("$bound.") } -> ReferenceKind.INHERIT
                    else -> ReferenceKind.CALL
                }
                val split = if (inDef == null) emptyMap()
                else defs.associateWith { inDef(file.defUses[it].orEmpty(), file.defChains[it].orEmpty()) }.filterValues { it > 0 }
                if (split.isEmpty()) out += Reference(file.module, "", to.first, to.second, kind, count = count.coerceAtLeast(1))
                else for ((def, n) in split) out += Reference(file.module, def, to.first, to.second, kind, count = n)
            }
            fun usesOf(bound: String) = { u: Map<String, Int>, _: Map<String, Int> -> u[bound] ?: 0 }
            /** References through `prefix.member…` chains to [module]'s members, or the module as a whole. */
            fun throughChains(module: String, atom: String, prefix: String, bound: String) {
                val members = file.chains.filterKeys { it.startsWith("$prefix.") }
                    .entries.groupBy({ it.key.removePrefix("$prefix.").substringBefore('.') }, { it.value })
                    .mapValues { it.value.sum() }
                if (members.isEmpty()) return add(atom to "", file.uses[bound] ?: 1, bound, usesOf(bound))
                for ((member, count) in members) {
                    val sub = atomOf("$module.$member")
                    add(sub?.let { it to "" } ?: follow(atom, member), count, bound) { _, chains ->
                        chains.filterKeys { it.startsWith("$prefix.") && it.removePrefix("$prefix.").substringBefore('.') == member }.values.sum()
                    }
                }
            }
            // The same import repeated (a local import in each of seven functions) binds the same name once: each copy
            // would count every use in the file again (R124: 8 references counted 56).
            for (imp in file.imports.distinctBy { it.copy(line = 0) }) {
                current = imp
                when (imp.kind) {
                    "import" -> {
                        val module = imp.module ?: continue
                        // `import a.b.c`: the deepest prefix that is the project's.
                        val target = generateSequence(module) { it.substringBeforeLast('.', "").ifEmpty { null } }
                            .firstNotNullOfOrNull { m -> atomOf(m)?.let { m to it } } ?: continue
                        val prefix = imp.alias ?: target.first
                        throughChains(target.first, target.second, prefix, imp.alias ?: module.substringBefore('.'))
                    }
                    // PY13: a module named by a string in a file importing modules by name, absolute or relative to
                    // the file's package (`f"{__name__}.{name}"`); deferred, as the call runs in a function.
                    "dynamic" -> {
                        val name = imp.module ?: continue
                        val atom = atomOf(name) ?: atomOf("${packageOf(file.module)}.$name") ?: continue
                        add(atom to "", 1, name)
                    }
                    "from" -> {
                        val base = base(file, imp) ?: continue
                        for ((name, alias) in imp.names) {
                            if (name == "*") {
                                atomOf(base)?.let { add(it to "", 1, "*") }
                                continue
                            }
                            val bound = alias ?: name
                            val sub = atomOf("$base.$name")
                            if (sub != null) throughChains("$base.$name", sub, bound, bound)
                            else atomOf(base)?.let { add(follow(it, name), file.uses[bound] ?: 1, bound, usesOf(bound)) }
                        }
                    }
                }
            }
            return out.groupBy { listOf(it.fromMember, it.toClass, it.toMember, it.kind.name) }
                .map { (_, refs) -> refs.first().copy(count = refs.sumOf { it.count }) }
        }

        /** A test file's own atom: by name (`test_blocks` → `….blocks`), else the one most of its references go to. */
        fun ownAtom(test: PyFile, counts: Map<String, Int>): String? {
            val name = test.module.substringAfterLast('.')
            val stem = name.removePrefix("test_").removeSuffix("_test")
            if (stem != name) {
                counts.keys.filter { atom -> packageOf(atom).takeIf { atom.endsWith(".__init__") }?.substringAfterLast('.') == stem || atom.substringAfterLast('.') == stem }
                    .maxByOrNull { counts.getValue(it) }?.let { return it }
            }
            val (top, count) = counts.maxByOrNull { it.value } ?: return null
            return top.takeIf { count >= 3 && count * 2 >= counts.values.sum() }
        }

        /**
         * PY16: a source file's references to itself, for its split into parts: each top-level function and class
         * declares itself (one referring to no name of the project, a helper over the standard library, is still a
         * member of the file's halves), and each one's uses of the file's own top-level names (calls, shared globals).
         * A part referring to itself is no edge; between two parts it is.
         */
        fun ownReferences(file: PyFile): List<Reference> {
            val out = mutableListOf<Reference>()
            val own = (file.functions.map { it.name } + file.classes.map { it.name } + file.names).toSet()
            for (def in file.functions.map { it.name } + file.classes.map { it.name }) out += Reference(file.module, def, file.module, def, ReferenceKind.CALL, count = 1)
            // Module-level code ("") counts too: a table of the file's functions filled at import (R115: a command table
            // made its functions look unused once the file split).
            for ((def, uses) in file.defUses) {
                if (def.startsWith("@")) continue
                for ((name, n) in uses) if (name in own && name != def) out += Reference(file.module, def, file.module, name, ReferenceKind.CALL, count = n)
            }
            return out
        }

        /**
         * PY21: top-level names many files bind (a logger, `log`: 40 of 135 files in R127), a convention rather than a
         * file's own data: no reason to keep a statement with the file.
         */
        val conventional: Set<String> = sources.flatMap { it.names.distinct() }.groupingBy { it }.eachCount()
            .filterValues { it >= 5 && it * 10 >= sources.size }.keys

        fun read(): StructureCache.Read {
            val read = sources.filter { it.error == null }.associate { it.module to references(it) + ownReferences(it) }
            // PY22: a command line kept as data (`("orders", "export")` in a job list) reaches what the command table's entry
            // at those keys reaches in other files (a function looked up by name): a command reference, run as a process.
            val entries = read.values.flatten().filter { it.fromMember.startsWith("@") }.groupBy { it.fromMember.drop(1) }
            val sourceOf = sources.associateBy { it.module }
            val references = read.mapValues { (module, refs) ->
                refs.filterNot { it.fromMember.startsWith("@") } + sourceOf.getValue(module).stringPaths.flatMap { (def, paths) ->
                    paths.flatMap { path -> entries[path].orEmpty().filter { it.toClass != module } }
                        .map { Reference(module, def, it.toClass, it.toMember, ReferenceKind.COMMAND, count = 1) }.distinct()
                }
            }
            val byProject = atoms.groupBy(::projectOf)
            val projects = byProject.keys.sorted().map { ProjectInfo(path = it, configurations = emptyList(), failures = emptyMap()) }
            val bytecode = byProject.mapValues { (_, members) ->
                Bytecode(
                    classes = members.toSet(),
                    references = members.flatMap { references[it].orEmpty() },
                    annotations = members.associateWith { atom ->
                        val file = fileOf.getValue(atom)
                        (file.classes.flatMap { it.decorators } + file.functions.flatMap { it.decorators }).toSet()
                    }.filterValues { it.isNotEmpty() },
                    mains = members.filter { fileOf.getValue(it).main || it.endsWith(".__main__") }.toSet(),
                    sources = members.associateWith { fileOf.getValue(it).path },
                )
            }
            val dependsOn = bytecode.mapValues { (project, read) ->
                read.references.map { projectOf(it.toClass) }.toSet() - project
            }
            val testUses = HashMap<String, MutableMap<String, Int>>()
            val testReferences = HashMap<String, MutableList<SplitScope.TestReference>>()
            for (test in tests.filter { it.error == null }) {
                val refs = references(test).filterNot { it.fromMember.startsWith("@") }
                if (refs.isEmpty()) continue
                val counts = refs.groupingBy { it.toClass }.fold(0) { sum, r -> sum + r.count }
                val own = ownAtom(test, counts)
                val project = own?.let(::projectOf) ?: counts.entries.groupBy({ projectOf(it.key) }, { it.value })
                    .maxBy { it.value.sum() }.key
                val uses = testUses.getOrPut(project) { mutableMapOf() }
                for ((atom, count) in counts) if (atom != own) uses.merge(atom, count, Int::plus)
                testReferences.getOrPut(project) { mutableListOf() } +=
                    refs.map { SplitScope.TestReference("tests.${test.module}", it.toClass, it.toMember, it.count) }
            }
            return StructureCache.Read(
                projects = projects,
                bytecode = bytecode,
                dependsOn = dependsOn,
                testUses = testUses.filterValues { it.isNotEmpty() },
                testProjects = testReferences.keys.toSet(),
                testReferences = testReferences,
                statements = sources.filter { it.error == null && it.defStatements.isNotEmpty() }.associate { file ->
                    val bound = boundFiles(file)
                    val own = (file.functions.map { it.name } + file.classes.map { it.name } + file.names).toSet() - conventional
                    file.module to file.defStatements.mapValues { (_, rows) ->
                        rows.map { (line, end, names) ->
                            me.blzr.gda.structure.SplitPhase.Statement(line, end, names.mapNotNull { bound[it] }.toSet() - file.module, names.filter { it in own }.toSet())
                        }
                    }
                },
            )
        }
    }
}
