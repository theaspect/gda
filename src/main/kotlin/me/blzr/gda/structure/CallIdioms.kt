package me.blzr.gda.structure

import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode

/**
 * Call idioms: runs of three calls in a row inside a method, counted per class (F8, F5).
 *
 * - **Main code, external libraries (F8)**: where a library's low-level API is driven by hand in many classes (create a
 *   row, a cell, set a value), a small DSL would cut the code and confine the library to one module
 *   ([Combine Functions into Class](https://refactoring.com/catalog/combineFunctionsIntoClass.html)). Kept: calls into
 *   packages outside the class's own root (its first two package segments), the JDK and Kotlin aside.
 * - **Test code, the target's classes (F5)**: the same services driven in the same order by many tests, a shared
 *   fixture or a test DSL to be. Kept: calls into the class's own root.
 */
object CallIdioms {
    /** [cls]'s calls per library (first three package segments) and its runs of three calls, each `owner#method`. */
    data class Idioms(val cls: String, val calls: Map<String, Int>, val runs: Map<String, Int>)

    private val PLATFORM = listOf("java/", "javax/", "jdk/", "kotlin/", "kotlinx/", "sun/")

    /** Test frameworks: their calls are the test's grammar, not its subject. */
    private val TEST_FRAMEWORKS = listOf("org/junit/", "io/kotest/", "io/mockk/", "org/mockito/", "org/assertj/", "org/hamcrest/", "org/spockframework/", "groovy/", "org/codehaus/groovy/")

    /**
     * Infrastructure every class calls: logging, the DI and AOP framework, serialization (R064: logging and the AOP
     * glue of the framework's repositories topped the list). A DSL over them isn't the point.
     */
    private val INFRASTRUCTURE = listOf(
        "org/slf4j/", "ch/qos/logback/", "io/github/oshai/", "mu/", "io/micronaut/", "jakarta/", "com/fasterxml/jackson/",
        "org/jetbrains/", "reactor/", "io/reactivex/", "org/reactivestreams/",
    )

    const val SEPARATOR = " > "

    fun library(owner: String) = owner.split('/', '.').dropLast(1).take(3).joinToString(".")

    private fun root(name: String) = name.split('/').take(2).joinToString("/") + "/"

    /** [test]: keep the calls into the class's own root (F5), else those outside it (F8). */
    fun read(node: ClassNode, test: Boolean): Idioms? {
        // Classes the framework generates beside the target's (`Repo$Intercepted`) are its, not the target's.
        if (BytecodeReader.isGenerated(node.name) || "\$Intercepted" in node.name || "\$Definition" in node.name) return null
        val own = root(node.name)
        val calls = HashMap<String, Int>()
        val runs = HashMap<String, Int>()
        for (method in node.methods) {
            val seq = method.instructions.filterIsInstance<MethodInsnNode>().filter { insn ->
                val o = insn.owner
                !o.startsWith("[") && PLATFORM.none { o.startsWith(it) } && TEST_FRAMEWORKS.none { o.startsWith(it) } &&
                    INFRASTRUCTURE.none { o.startsWith(it) } &&
                    o.startsWith(own) == test
            }.map { "${it.owner.replace('/', '.')}#${it.name}" }
            for (call in seq) calls.merge(library(call.substringBefore('#')), 1, Int::plus)
            for (i in 0..seq.size - 3) {
                val run = seq.subList(i, i + 3)
                // One call repeated is a loop's body, not an idiom of the API.
                if (run.toSet().size < 2) continue
                runs.merge(run.joinToString(SEPARATOR), 1, Int::plus)
            }
        }
        if (calls.isEmpty()) return null
        return Idioms(BytecodeReader.topLevel(node.name), calls, runs)
    }

    /** One run of calls and the classes repeating it. */
    data class Idiom(val run: String, val classes: Set<String>, val count: Int)

    /** Runs repeated by [minClasses] classes or more; [keep]: which calls count (a library, the target's classes). */
    fun idioms(all: List<Idioms>, minClasses: Int, keep: (String) -> Boolean): List<Idiom> {
        val byRun = HashMap<String, Pair<MutableSet<String>, Int>>()
        for (i in all) for ((run, n) in i.runs) {
            if (!run.split(SEPARATOR).all { keep(it.substringBefore('#')) }) continue
            val (classes, count) = byRun[run] ?: (HashSet<String>() to 0)
            classes += i.cls
            byRun[run] = classes to count + n
        }
        return byRun.filterValues { it.first.size >= minClasses }.map { (run, v) -> Idiom(run, v.first, v.second) }
            .sortedWith(compareByDescending<Idiom> { it.classes.size }.thenByDescending { it.count }.thenBy { it.run })
    }

    private fun shortCall(call: String) = call.substringBefore('#').substringAfterLast('.').replace('$', '.') + "." + call.substringAfter('#')

    fun shortRun(run: String) = run.split(SEPARATOR).joinToString(" → ") { shortCall(it) }

    /** Heavy users of a library: [MIN_CALLS] calls or more. */
    const val MIN_CALLS = 20

    /** Libraries driven by hand: per library, heavy users, modules calling it, idioms, wrappers bypassed, mirrored pairs (F8). */
    fun dslSection(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 10): String = buildString {
        val target = bytecode.values.flatMapTo(HashSet()) { it.classes }
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        val all = bytecode.values.flatMap { it.idioms }.filter { it.cls !in exclude }
        val libraries = all.flatMap { i -> i.calls.entries.filter { it.value >= MIN_CALLS }.map { it.key to i } }
            .groupBy({ it.first }, { it.second }).filterKeys { lib -> target.none { it.startsWith("$lib.") } }
            .filterValues { it.size >= 3 }
        val stacks = stacks(target - exclude)
        if (libraries.isEmpty() && stacks.isEmpty()) return ""
        val usersOf = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) if (r.fromClass != r.toClass) usersOf.getOrPut(r.toClass) { HashSet() } += r.fromClass
        appendLine("## DSL candidates")
        appendLine()
        appendLine(
            "External libraries driven by hand in many classes (F8): a small DSL over one would cut the repeated calls and " +
                "confine the library to one module ([Combine Functions into Class](https://refactoring.com/catalog/combineFunctionsIntoClass.html); " +
                "Fowler's *Domain-Specific Languages*). *Heavy users*: classes with $MIN_CALLS calls or more into it. *Wrappers*: " +
                "heavy users of the target that many classes use, a DSL in the making that others bypass. *Idioms*: runs of " +
                "three calls repeated by the most classes. *Through wrappers*: classes whose calls into the library and its wrappers " +
                "together reach $MIN_CALLS. *Mirrored pairs*: an export and an import class of one stem, both working with it, " +
                "directly or through the wrappers: one description of the sheet could drive both.",
        )
        appendLine()
        for ((lib, heavy) in libraries.entries.sortedByDescending { it.value.size }.take(limit)) {
            val callers = all.filter { (it.calls[lib] ?: 0) > 0 }
            val modules = callers.mapNotNull { moduleOf[it.cls] }.toSortedSet()
            appendLine("### `$lib`: ${heavy.size} heavy users, ${callers.size} callers in ${modules.size} module(s), ${callers.sumOf { it.calls.getValue(lib) }} calls")
            appendLine()
            val wrappers = heavy.map { it.cls to (usersOf[it.cls].orEmpty() - it.cls).size }.filter { it.second >= 5 }.sortedByDescending { it.second }
            if (wrappers.isNotEmpty()) appendLine("- Wrappers: " + wrappers.take(5).joinToString { "`${it.first.substringAfterLast('.')}` (${it.second} users)" } + "; direct heavy users beside them: ${heavy.size - wrappers.size}.")
            // R065: the export and import classes go through the wrappers, so none was a heavy user of the library itself.
            val wrapperSet = wrappers.map { it.first }.toSet()
            val engaged = engaged(bytecode, all, lib, wrapperSet)
            val throughWrappers = engaged - heavy.map { it.cls }.toSet()
            if (throughWrappers.isNotEmpty()) appendLine("- Through wrappers: ${throughWrappers.size} more classes.")
            val pairs = pairs(engaged)
            if (pairs.isNotEmpty()) appendLine("- Mirrored pairs: ${pairs.size}, e.g. " + pairs.take(6).joinToString { "`${it.first}`/`${it.second}`" } + ".")
            appendLine("- Modules calling it: ${modules.joinToString()}.")
            val idioms = idioms(heavy, 3) { library(it) == lib }
            if (idioms.isNotEmpty()) {
                appendLine("- Idioms (classes repeating each):")
                for (i in idioms.take(5)) appendLine("  - ${shortRun(i.run)}: ${i.classes.size} classes, ${i.count} times")
            }
            appendLine()
        }
        if (stacks.isNotEmpty()) {
            appendLine("### Mirrored export and import stacks")
            appendLine()
            appendLine("${stacks.size} stems with export and import classes paired by name, ${stacks.sumOf { it.roles.size * 2 }} classes: each stem a report whose sheet is described twice. One declaration per report (its columns, its job, its routes) could generate both sides.")
            appendLine()
            appendLine("| Stem | Paired roles |")
            appendLine("| --- | --- |")
            for (st in stacks.take(20)) appendLine("| `${st.stem}` | ${st.roles.joinToString()} |")
            if (stacks.size > 20) appendLine("| ${stacks.size - 20} more | |")
            appendLine()
        }
    }

    /** Classes whose calls into [lib] and into its [wrappers] (references, counted) reach [MIN_CALLS]. */
    fun engaged(bytecode: Map<String, Bytecode>, all: List<Idioms>, lib: String, wrappers: Set<String>): Set<String> {
        val direct = all.associate { it.cls to (it.calls[lib] ?: 0) }
        val viaWrappers = HashMap<String, Int>()
        for (read in bytecode.values) for (r in read.references) {
            if (r.toClass in wrappers && r.fromClass != r.toClass && r.kind == ReferenceKind.CALL) viaWrappers.merge(r.fromClass, r.count, Int::plus)
        }
        return (direct.keys + viaWrappers.keys).filter { (direct[it] ?: 0) + (viaWrappers[it] ?: 0) >= MIN_CALLS && it !in wrappers }.toSet()
    }

    /** Export and import classes of one stem: `XExportService`/`XImportService`, `XExporter`/`XImporter`. */
    fun pairs(classes: Set<String>): List<Pair<String, String>> {
        val names = classes.map { it.substringAfterLast('.') }.toSet()
        return names.filter { "Export" in it }.sorted().mapNotNull { e -> e.replace("Export", "Import").takeIf { it in names }?.let { e to it } }
    }

    /** A stem's mirrored classes: [roles] each present as an export and an import class (`Service`, `Controller`, `Api`, `Info`). */
    data class Stack(val stem: String, val roles: Set<String>)

    /**
     * Export and import classes paired by name across the target, grouped by stem (R068: 60 pairs, 15 reports each
     * with an export and an import API, controller, job parameters and service). One description of a report could
     * generate the stack: the DSL candidate the library's calls alone don't show.
     */
    fun stacks(classes: Set<String>): List<Stack> {
        val names = classes.map { it.substringAfterLast('.') }.toSet()
        val roles = HashMap<String, MutableSet<String>>()
        for (e in names.filter { "Export" in it }) {
            if (e.replace("Export", "Import") !in names) continue
            val before = e.substringBefore("Export").removePrefix("Job")
            val after = e.substringAfter("Export")
            val role = ROLE.find(after)?.value ?: ""
            val stem = before.ifEmpty { after.removeSuffix(role) }
            roles.getOrPut(stem) { sortedSetOf() } += role.ifEmpty { "class" }
        }
        return roles.map { Stack(it.key, it.value) }.sortedWith(compareByDescending<Stack> { it.roles.size }.thenBy { it.stem })
    }

    private val ROLE = Regex("""(Service|Controller|Api|Info|Parser|Writer|Reader|Def|Columns)$""")

    /** Repeated test setup: runs of calls into the target's classes that many test classes repeat (F5). */
    /** The same for every rotation of [run]'s calls: the least rotation, as text. */
    fun rotationKey(run: String): String {
        val calls = run.split(SEPARATOR)
        return calls.indices.map { i -> (calls.drop(i) + calls.take(i)).joinToString(SEPARATOR) }.min()
    }

    fun testSection(testIdioms: Map<String, List<Idioms>>, target: Set<String>, limit: Int = 15): String = buildString {
        val all = testIdioms.values.flatten()
        // A repeated longer sequence shows as each of its rotations (R128: Member, Member, Edge three times): the
        // strongest stands for them all.
        val idioms = idioms(all, 4) { owner -> BytecodeReader.topLevel(owner.replace('.', '/')) in target }
            .distinctBy { rotationKey(it.run) }
        if (idioms.isEmpty()) return ""
        val projectOf = testIdioms.flatMap { (project, list) -> list.map { it.cls to project } }.toMap()
        appendLine("## Repeated test setup")
        appendLine()
        appendLine(
            "Runs of three calls into the target's classes that many test classes repeat (F5): the same services driven in the " +
                "same order by hand, a shared fixture or a test DSL to be (a spec base offering upload, run and assert steps). " +
                "Where a spec base already offers the steps, the tests listed may migrate to it.",
        )
        appendLine()
        appendLine("| Idiom | Test classes | Times | Test projects | Examples |")
        appendLine("| --- | ---: | ---: | --- | --- |")
        for (i in idioms.take(limit)) {
            val projects = i.classes.mapNotNull { projectOf[it] }.toSortedSet()
            appendLine("| ${shortRun(i.run)} | ${i.classes.size} | ${i.count} | ${projects.joinToString()} | ${i.classes.sorted().take(3).joinToString { "`${it.substringAfterLast('.')}`" }} |")
        }
        if (idioms.size > limit) appendLine("| ${idioms.size - limit} more | | | | |")
        appendLine()
    }
}
