package me.blzr.gda.apply

import me.blzr.gda.structure.Services
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Applies recommended moves to a checkout (A1, D189): what a move changes mechanically, done in the working tree for a
 * person or an agent to build, test and commit. The source files move (`git mv`), whole packages with their tests and
 * resources; a new module gets its folder, its `include` and a build file; the module dependencies the move adds go
 * into the build files; a moved provider's service registration moves with it. What needs judgment (code edits, the
 * build's own conventions, `module-info.java`, dependencies left without a use) becomes a checklist instead.
 */
object ApplyMoves {
    sealed interface Op

    /** Move a file, with `git mv` in a git checkout. */
    data class MoveFile(val from: File, val to: File) : Op

    /** Create a file that doesn't exist yet. */
    data class CreateFile(val file: File, val content: String) : Op

    /** Add [line] at the end of [file], creating it when absent. */
    data class AppendLine(val file: File, val line: String) : Op

    /** Remove the exact [line] from [file]; the file goes when only comments and blank lines are left. */
    data class RemoveLine(val file: File, val line: String) : Op

    /** Add [line] to the build file's first top-level `dependencies` block, or a new block. */
    data class AddDependency(val buildFile: File, val line: String) : Op

    data class Plan(val ops: List<Op>, val checklist: List<String>)

    /** One move as the run made it: each moved class with its module before the move, and the target module. */
    data class Move(val classes: Map<String, String>, val target: String, val created: Boolean)

    /** The build as it lies on disk. */
    class Checkout(
        val root: File,
        /** Module path → its folder (`:a:b` → `a/b` under the root unless the build says otherwise). */
        val moduleDirs: Map<String, File>,
        /** Per module, each class's source file under its source root (`a/b/C.java`). */
        val sources: Map<String, Map<String, String>>,
        /** Modules that are applications: their dependencies are `implementation`, a library's `api`. */
        val applications: Set<String> = emptySet(),
        val providers: List<Services.Provider> = emptyList(),
    ) {
        fun dirOf(module: String): File = moduleDirs[module] ?: root.resolve(module.removePrefix(":").replace(':', '/'))

        val kotlinDsl: Boolean get() = root.resolve("settings.gradle.kts").isFile

        fun buildFile(module: String): File =
            dirOf(module).let { dir -> listOf("build.gradle.kts", "build.gradle").map(dir::resolve).firstOrNull { it.isFile } ?: dir.resolve(if (kotlinDsl) "build.gradle.kts" else "build.gradle") }

        fun settingsFile(): File = listOf("settings.gradle.kts", "settings.gradle").map(root::resolve).firstOrNull { it.isFile } ?: root.resolve("settings.gradle")

        /** The file of [relative] under one of the module's source roots of [sourceSet] (`main`, `test`). */
        fun sourceFile(module: String, relative: String, sourceSet: String = "main"): File? =
            dirOf(module).resolve("src/$sourceSet").listFiles()?.filter { it.isDirectory }?.map { it.resolve(relative) }?.firstOrNull { it.isFile }
    }

    /**
     * The operations of [moves], in order, and what is left to a person. [addedArcs]/[removedArcs]: module dependencies
     * the moves add or end, from the layout before and after.
     */
    fun plan(checkout: Checkout, moves: List<Move>, addedArcs: Set<Pair<String, String>>, removedArcs: Set<Pair<String, String>>): Plan {
        val ops = mutableListOf<Op>()
        val checklist = mutableListOf<String>()
        val created = moves.filter { it.created }.map { it.target }.toSet()
        for (module in created) newModule(checkout, module, moves, addedArcs, ops, checklist)
        for (move in moves) moveSources(checkout, move, ops, checklist)
        for ((from, to) in addedArcs.sortedBy { "${it.first} ${it.second}" }) {
            if (from in created || from.startsWith("consumer:") || to.startsWith("consumer:")) continue
            val config = if (from in checkout.applications) "implementation" else "api"
            ops += AddDependency(checkout.buildFile(from), dependencyLine(checkout, config, to))
        }
        if (addedArcs.any { (from, _) -> from !in created && from !in checkout.applications }) checklist +=
            "Dependencies added as `api`, so the old module's users still see what moved (a published library can't drop it before a major " +
            "release, SL5); narrow one to `implementation` where nothing is re-exported."
        for ((from, to) in removedArcs.sortedBy { "${it.first} ${it.second}" }) {
            if (from.startsWith("consumer:") || to.startsWith("consumer:")) continue
            checklist += "No class of $from refers to $to any more: its `project(\"$to\")` line in ${relative(checkout, checkout.buildFile(from))} can go, unless it is kept on purpose."
        }
        return Plan(ops, checklist)
    }

    private fun relative(checkout: Checkout, file: File) = file.relativeTo(checkout.root).invariantSeparatorsPath

    private fun dependencyLine(checkout: Checkout, config: String, module: String) =
        if (checkout.kotlinDsl) "$config(project(\"$module\"))" else "$config project('$module')"

    private fun newModule(checkout: Checkout, module: String, moves: List<Move>, addedArcs: Set<Pair<String, String>>, ops: MutableList<Op>, checklist: MutableList<String>) {
        val dir = checkout.dirOf(module)
        val name = module.removePrefix(":")
        ops += AppendLine(checkout.settingsFile(), if (checkout.kotlinDsl) "include(\"$name\")" else "include '$name'")
        // The plugins of the module most of its classes came from, else a Java library.
        val origin = moves.filter { it.target == module }.flatMap { it.classes.values }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val plugins = origin?.let { checkout.buildFile(it) }?.takeIf { it.isFile }?.readText()?.let(::pluginsBlock)
            ?: if (checkout.kotlinDsl) "plugins {\n    `java-library`\n}" else "plugins {\n    id 'java-library'\n}"
        val deps = addedArcs.filter { it.first == module && !it.second.startsWith("consumer:") }.map { it.second }.sorted()
            .joinToString("\n") { "    " + dependencyLine(checkout, "api", it) }
        val build = dir.resolve(if (checkout.kotlinDsl) "build.gradle.kts" else "build.gradle")
        ops += CreateFile(build, buildString {
            appendLine("// Created by gda (`optimize --apply`, D189) from ${origin ?: "the build"}: follow its build file's conventions (publishing,")
            appendLine("// module-info, javadoc, tests) before review.")
            appendLine(plugins)
            appendLine()
            appendLine("dependencies {")
            if (deps.isNotEmpty()) appendLine(deps)
            appendLine("}")
        })
        checklist += "New module $module (${relative(checkout, dir)}): its build file is a skeleton; give it ${origin ?: "the source module"}'s conventions " +
            "(publishing, `module-info.java`, javadoc, test setup) and add it wherever the build lists its modules (publishing, docs, CI)."
        if (origin != null && origin !in checkout.applications && origin !in addedArcs.filter { it.second == module }.map { it.first }) checklist +=
            "If $origin is published, its users lose what moved: keep them whole with `${dependencyLine(checkout, "api", module)}` in its build file " +
            "(and `requires transitive` in its module-info) until a major release (SL5)."
    }

    /** A build file's `plugins { … }` block, braces balanced; null when it has none. */
    internal fun pluginsBlock(text: String): String? {
        val start = Regex("""(?m)^plugins\s*\{""").find(text)?.range?.first ?: return null
        var depth = 0
        for (i in start until text.length) {
            if (text[i] == '{') depth++
            if (text[i] == '}' && --depth == 0) return text.substring(start, i + 1)
        }
        return null
    }

    private fun moveSources(checkout: Checkout, move: Move, ops: MutableList<Op>, checklist: MutableList<String>) {
        val target = move.target
        for ((from, classes) in move.classes.entries.groupBy({ it.value }, { it.key })) {
            val sources = checkout.sources[from].orEmpty()
            val parts = classes.filter { '#' in it || it.endsWith("^") }
            if (parts.isNotEmpty()) checklist += "Split parts of classes (${parts.joinToString { "`$it`" }}): a code change, not a file move."
            val whole = classes.filter { it !in parts }.map { it.substringBefore('@') }.toSet()
            // A file moves when every class it holds moves (a Kotlin file can hold several).
            val files = whole.mapNotNull { sources[it] }.toSet()
            val byFile = sources.entries.groupBy({ it.value }, { it.key })
            val moved = whole.toMutableSet()
            for (file in files.sorted()) {
                val held = byFile[file].orEmpty()
                val primary = file.substringAfterLast('/').substringBeforeLast('.')
                // A second top-level class in a file can't stay behind when the file's own class moves (R167).
                if (!whole.containsAll(held) && held.none { it in whole && it.substringAfterLast('.') == primary }) {
                    checklist += "`$file` in $from holds classes that stay (${(held - whole).joinToString { "`${it.substringAfterLast('.')}`" }}): split it by hand."
                    continue
                }
                if (!whole.containsAll(held)) {
                    checklist += "`$file` moves with ${(held - whole).joinToString { "`${it.substringAfterLast('.')}`" }}, declared in the same file."
                    moved += held
                }
                val src = checkout.sourceFile(from, file)
                if (src == null) { checklist += "`$file`: no source file found in $from."; continue }
                ops += MoveFile(src, checkout.dirOf(target).resolve("src/main/${src.parentFile.relativeTo(checkout.dirOf(from).resolve("src/main")).invariantSeparatorsPath.substringBefore('/')}/$file"))
            }
            // A package that leaves whole takes its tests and resources: a package lives in one module (JPMS).
            fun pkgOf(cls: String) = cls.substringBeforeLast('.', "")
            val packages = moved.map(::pkgOf).toSet()
            val whole2 = packages.filter { pkg ->
                (sources.keys.none { pkgOf(it) == pkg && it !in moved }).also { leaves ->
                    if (!leaves) checklist += "Package `$pkg` stays partly in $from: a package split across modules breaks the module path (JPMS); move the rest or keep it."
                }
            }.toSet()
            // The roots that leave whole: every package of the module under them moves (`…hwmf` when `…hwmf.draw`,
            // `…hwmf.record` and the rest all go); their test packages with no main class go too (R167).
            val mainPackages = sources.keys.map(::pkgOf).toSet()
            val roots = whole2.flatMap { pkg -> generateSequence(pkg) { it.substringBeforeLast('.', "").ifEmpty { null } }.toList() }.toSet()
                .filter { root -> mainPackages.filter { it == root || it.startsWith("$root.") }.let { under -> under.isNotEmpty() && under.all { it in whole2 } } }
            val topRoots = roots.filter { root -> roots.none { root != it && root.startsWith("$it.") } }
            for (sourceSet in listOf("test", "main")) for (root in checkout.dirOf(from).resolve("src/$sourceSet").listFiles().orEmpty().filter { it.isDirectory }) {
                if (sourceSet == "main" && root.name != "resources") continue
                val files = whole2.flatMap { pkg -> root.resolve(pkg.replace('.', '/')).listFiles()?.filter { it.isFile }.orEmpty() } +
                    if (sourceSet != "test") emptyList() else topRoots.flatMap { top ->
                        root.resolve(top.replace('.', '/')).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }?.filter { file ->
                            val pkg = file.parentFile.relativeTo(root).invariantSeparatorsPath.replace('/', '.')
                            pkg !in mainPackages
                        }?.toList().orEmpty()
                    }
                for (file in files.distinct().sorted()) ops += MoveFile(file, checkout.dirOf(target).resolve("src/$sourceSet/${root.name}/${file.relativeTo(root).invariantSeparatorsPath}"))
            }
            // A moved provider takes its service registration along (D186): the whole file when every provider it lists
            // moves (its header too), else its line.
            val moving = checkout.providers.filter { it.project == from && it.provider in moved }
            for ((service, providers) in moving.groupBy { it.service }) {
                val registration = checkout.dirOf(from).resolve("src/main").walkTopDown()
                    .firstOrNull { it.isFile && it.name == service && it.parentFile.name == "services" }
                if (registration == null) {
                    checklist += "${providers.joinToString { "`${it.provider}`" }} provide `$service` in a `module-info.java`: move the `provides` clause to $target's."
                    continue
                }
                val listed = registration.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
                val destination = checkout.dirOf(target).resolve("src/main/resources/META-INF/services/$service")
                if (listed.all { line -> providers.any { it.provider == line } } && !destination.exists()) ops += MoveFile(registration, destination)
                else for (provider in providers.filter { it.provider in listed }) {
                    ops += RemoveLine(registration, provider.provider)
                    ops += AppendLine(destination, provider.provider)
                }
            }
            // module-info.java: the lines naming what moved, for a person to move.
            checkout.dirOf(from).resolve("src/main").walkTopDown().filter { it.isFile && it.name == "module-info.java" }.forEach { info ->
                val lines = info.readLines().map { it.trim() }.filter { line ->
                    packages.any { Regex("""\b(exports|opens)\s+${Regex.escape(it)}\s*[;\s]""").containsMatchIn("$line ") } || moved.any { line.contains(it) }
                }
                if (lines.isNotEmpty()) checklist += "${relative(checkout, info)}: move to $target's module-info: ${lines.joinToString("; ") { "`$it`" }}."
            }
        }
    }

    /** Runs [plan] in the checkout; each line says what was done. */
    fun execute(checkout: Checkout, plan: Plan): List<String> {
        val git = isGit(checkout.root)
        val log = mutableListOf<String>()
        fun rel(file: File) = relative(checkout, file)
        for (op in plan.ops) when (op) {
            is MoveFile -> {
                op.to.parentFile.mkdirs()
                if (git) run(checkout.root, "git", "mv", op.from.path, op.to.path) else check(op.from.renameTo(op.to)) { "can't move ${op.from}" }
                log += "moved ${rel(op.from)} -> ${rel(op.to)}"
            }
            is CreateFile -> {
                check(!op.file.exists()) { "${op.file} exists already" }
                op.file.parentFile.mkdirs()
                op.file.writeText(op.content)
                log += "created ${rel(op.file)}"
            }
            is AppendLine -> {
                op.file.parentFile.mkdirs()
                val text = if (op.file.isFile) op.file.readText() else ""
                if (text.lines().none { it.trim() == op.line.trim() }) op.file.writeText(text + (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + op.line + "\n")
                log += "added `${op.line}` to ${rel(op.file)}"
            }
            is RemoveLine -> {
                val kept = op.file.readLines().filter { it.trim() != op.line.trim() }
                if (kept.all { it.isBlank() || it.trimStart().startsWith("#") }) {
                    // Forced: an earlier line of this apply may have changed it.
                    if (git) run(checkout.root, "git", "rm", "-q", "-f", op.file.path) else op.file.delete()
                    log += "removed ${rel(op.file)} (nothing left in it)"
                } else {
                    op.file.writeText(kept.joinToString("\n", postfix = "\n"))
                    log += "removed `${op.line}` from ${rel(op.file)}"
                }
            }
            is AddDependency -> {
                op.buildFile.writeText(addDependency(if (op.buildFile.isFile) op.buildFile.readText() else "", op.line))
                log += "added `${op.line}` to ${rel(op.buildFile)}"
            }
        }
        return log
    }

    /** [text] with [line] in its first top-level `dependencies` block (once), or a new block at the end. */
    internal fun addDependency(text: String, line: String): String {
        if (text.lines().any { it.trim() == line }) return text
        val block = Regex("""(?m)^dependencies\s*\{[ \t]*\r?\n""").find(text)
            ?: return text + (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + "\ndependencies {\n    $line\n}\n"
        return text.substring(0, block.range.last + 1) + "    $line\n" + text.substring(block.range.last + 1)
    }

    /** Whether [root] is a git work tree with nothing uncommitted: where an apply can be reviewed and undone. */
    fun cleanGit(root: File): Boolean = isGit(root) && run(root, "git", "status", "--porcelain").isBlank()

    private fun isGit(root: File) = try { run(root, "git", "rev-parse", "--is-inside-work-tree").trim() == "true" } catch (_: Exception) { false }

    private fun run(dir: File, vararg command: String): String {
        val process = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(2, TimeUnit.MINUTES) && process.exitValue() == 0) { "${command.joinToString(" ")}: $output" }
        return output
    }
}
