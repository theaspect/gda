package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import java.io.File
import java.util.zip.ZipFile

/**
 * External libraries' weight per application (L1): what each deployable carries on its runtime classpath, in
 * extracted bytes (what a function's size limit counts), against what its code needs. R070: a 48 MB SDK left four
 * applications when its one using class left a shared module, and no structure metric showed it.
 *
 * An application *needs* a library when a class it reaches refers to one of the library's classes, or when a needed
 * library depends on it. It reaches its own classes, the entry points of every module it packages (controllers,
 * scheduled jobs, listeners: the framework calls them), and what those refer to, transitively. A library on its runtime
 * classpath that it doesn't need is a proposal:
 *
 * - **used by no class**: remove its declaration (or keep it `runtimeOnly` if it is a driver or a logging backend);
 * - **used by classes the application doesn't reach**: those classes sit in a shared module; moving them into a module
 *   of their own, which only their users take, drops the library from the others (F037's pattern).
 *
 * A large library an application needs only a part of is a slimming candidate (F039): the part its code reaches inside
 * the jar, by [JarSplit]'s closures.
 */
object LibraryWeight {
    /** `module:g:a:v` → `g:a`: compile and runtime resolution may pick versions apart. */
    fun key(id: String) = id.removePrefix("module:").split(':').take(2).joinToString(":")

    private val bytesCache = HashMap<String, Long>()

    /** A jar's extracted size: the sum of its entries' sizes. */
    fun extracted(file: File): Long = bytesCache.getOrPut(file.path) {
        if (!file.isFile) return@getOrPut 0L
        try { ZipFile(file).use { zip -> zip.entries().asSequence().filter { !it.isDirectory }.sumOf { it.size.coerceAtLeast(0) } } } catch (_: Exception) { 0L }
    }

    /**
     * One application's libraries: on its runtime classpath ([runtime], key → bytes), the keys it [needs], and the
     * [code] libraries, those some class of the build refers to: an unneeded one of them is a finding, an unneeded
     * other one may be a runtime-only library (a driver, a backend, a service provider) and is only to check.
     */
    data class App(val path: String, val runtime: Map<String, Long>, val needs: Set<String>, val reached: Set<String>, val code: Set<String> = emptySet()) {
        val total get() = runtime.values.sum()
        val unneeded get() = runtime.filterKeys { it !in needs }
        /** Unneeded libraries some class of the build uses (elsewhere), and the dependencies only they bring. */
        val unusedCode get() = unneeded.filterKeys { it in code }
    }

    /** A library some applications carry without needing it, the classes using it, and the bytes each would save. */
    data class Proposal(
        val library: String, val bytes: Long, val apps: Map<String, Long>, val users: Map<String, Set<String>>,
        /** A needed library whose own bytecode refers to this one (an optional dependency it loads on some path). */
        val referredBy: String? = null,
    )

    data class Result(val apps: List<App>, val proposals: List<Proposal>, val files: Map<String, File>)

    /**
     * [classArtifact]: referenced external class → its library id; [libraryDeps]: each library's dependencies (the
     * compile graph); [entry]: what counts as called from outside.
     */
    fun analyze(
        projects: List<ProjectInfo>,
        bytecode: Map<String, Bytecode>,
        dependsOn: Map<String, Set<String>>,
        classArtifact: Map<String, String>,
        libraryDeps: Map<String, Set<String>>,
        entry: EntryPoints,
    ): Result {
        val deps = libraryDeps.entries.associate { (id, ds) -> key(id) to ds.mapTo(HashSet()) { key(it) } }
        fun closure(keys: Set<String>): Set<String> {
            val seen = HashSet(keys)
            val queue = ArrayDeque(keys)
            while (queue.isNotEmpty()) for (d in deps[queue.removeFirst()].orEmpty()) if (seen.add(d)) queue += d
            return seen
        }
        val libraryOf = classArtifact.mapValues { key(it.value) }
        val out = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) if (r.fromClass != r.toClass) out.getOrPut(r.fromClass) { HashSet() } += r.toClass
        val moduleOf = bytecode.flatMap { (p, read) -> read.classes.map { it to p } }.toMap()
        // Who refers to each library, anywhere in the build.
        val usersOf = HashMap<String, MutableSet<String>>()
        for ((from, tos) in out) for (to in tos) libraryOf[to]?.let { usersOf.getOrPut(it) { HashSet() } += from }
        val referenced = usersOf.keys
        val files = HashMap<String, File>()
        val apps = projects.filter { it.deployable && it.runtimeArtifacts.isNotEmpty() }.map { project ->
            project.runtimeArtifacts.forEach { (id, f) -> files.putIfAbsent(key(id), f) }
            val modules = packaged(project.path, dependsOn)
            val classes = modules.flatMapTo(HashSet()) { bytecode[it]?.classes.orEmpty() }
            val roots = HashSet(bytecode[project.path]?.classes.orEmpty())
            for (m in modules) {
                val read = bytecode[m] ?: continue
                read.annotations.filterValues { names -> names.any { it in entry.annotations } }.keys.forEach { roots += it }
                roots += read.mains
                read.references.filter { it.kind == ReferenceKind.INHERIT && it.toClass in entry.supertypes }.forEach { roots += it.fromClass }
            }
            roots += entry.classes.filter { it in classes }
            val reached = HashSet<String>()
            val needs = HashSet<String>()
            val queue = ArrayDeque(roots.filter { it in classes })
            while (queue.isNotEmpty()) {
                val c = queue.removeFirst()
                if (!reached.add(c)) continue
                for (to in out[c].orEmpty()) {
                    if (to in classes) { if (to !in reached) queue += to } else libraryOf[to]?.let { needs += it }
                }
            }
            val runtime = project.runtimeArtifacts.entries.associate { (id, f) -> key(id) to extracted(f) }
            App(project.path, runtime, closure(needs), reached, referenced)
        }
        // A library one application doesn't need, with what else would go with it (its dependencies no needed library
        // depends on), and the classes using it.
        val proposals = HashMap<String, MutableMap<String, Long>>()
        for (app in apps) {
            val unneeded = app.unneeded.keys
            // Only the libraries themselves, not their dependencies: those are counted in their saving.
            val tops = unneeded.filter { lib -> unneeded.none { other -> other != lib && lib in closure(setOf(other)) && other !in closure(setOf(lib)) } || lib in referenced }
            // A dependency several unneeded libraries bring is saved only when all of them go: counted in none (R071:
            // the SDK's core counted under every client of it).
            val broughtBy = HashMap<String, Int>()
            for (lib in tops) for (d in closure(setOf(lib))) if (d in unneeded) broughtBy.merge(d, 1, Int::plus)
            for (lib in tops) {
                val goes = closure(setOf(lib)).filter { it in unneeded && (it == lib || broughtBy[it] == 1) }
                proposals.getOrPut(lib) { HashMap() }[app.path] = goes.sumOf { app.runtime[it] ?: 0L }
            }
        }
        val list = proposals.map { (lib, perApp) ->
            val users = usersOf[lib].orEmpty().groupBy { moduleOf[it] ?: "?" }.mapValues { it.value.toSortedSet() }
            Proposal(lib, apps.firstNotNullOfOrNull { it.runtime[lib] } ?: 0L, perApp, users)
        }.filter { it.apps.values.sum() > 0 }
            .sortedWith(compareByDescending<Proposal> { it.apps.values.sum() }.thenBy { it.library })
        // R072: the storage client builds its native-library variant on one path, so that library is needed wherever the
        // path runs, though no class of the build names it. The bytecode of needed libraries is searched for the top ones.
        // Among what the applications carrying it unneeded do need: another application's needs are no reason.
        val checked = list.take(REFERRED_CHECKS).map { p ->
            val needed = apps.filter { it.path in p.apps }.flatMapTo(HashSet()) { it.needs }
            p.copy(referredBy = referredBy(p.library, needed - p.library, files))
        }
        return Result(apps, checked + list.drop(REFERRED_CHECKS), files)
    }

    const val REFERRED_CHECKS = 15

    /** A library among [candidates] whose class files name [library]'s root package (its classes' common first segments). */
    fun referredBy(library: String, candidates: Set<String>, files: Map<String, File>): String? {
        val file = files[library] ?: return null
        val root = rootPackage(file) ?: return null
        val pattern = root.toByteArray()
        for (other in candidates.sorted()) {
            val jar = files[other] ?: continue
            if (contains(jar, pattern)) return other
        }
        return null
    }

    /** The package all of a jar's classes share, at least three segments deep (`software/amazon/awssdk/crt/`). */
    private fun rootPackage(file: File): String? = try {
        ZipFile(file).use { zip ->
            val packages = zip.entries().asSequence().filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF") }
                .map { it.name.substringBeforeLast('/', "") }.filter { it.count { c -> c == '/' } >= 2 }.toSet()
            if (packages.isEmpty()) return null
            // Segment by segment: a string prefix would cut `sagemaker` and `sagemakerruntime` to `sagemaker` (R073).
            val segments = packages.map { it.split('/') }.reduce { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } }
            if (segments.size < 3) null else segments.joinToString("/") + "/"
        }
    } catch (_: Exception) { null }

    private fun contains(jar: File, pattern: ByteArray): Boolean = try {
        ZipFile(jar).use { zip ->
            zip.entries().asSequence().filter { it.name.endsWith(".class") }.any { e ->
                val bytes = zip.getInputStream(e).use { it.readBytes() }
                indexOf(bytes, pattern) >= 0
            }
        }
    } catch (_: Exception) { false }

    private fun indexOf(data: ByteArray, pattern: ByteArray): Int {
        outer@ for (i in 0..data.size - pattern.size) {
            for (j in pattern.indices) if (data[i + j] != pattern[j]) continue@outer
            return i
        }
        return -1
    }

    /** The modules an application packages: itself and every project it depends on, transitively. */
    fun packaged(app: String, dependsOn: Map<String, Set<String>>): Set<String> {
        val seen = mutableSetOf(app)
        val queue = ArrayDeque(listOf(app))
        while (queue.isNotEmpty()) for (d in dependsOn[queue.removeFirst()].orEmpty()) if (seen.add(d)) queue += d
        return seen
    }

    /** A library an application needs only part of: its jar's bytes and the part the referenced classes reach. */
    data class Slim(val library: String, val bytes: Long, val needed: Long, val classes: Int, val apps: Set<String>)

    const val SLIM_MIN_BYTES = 5_000_000L

    /**
     * Slimming candidates: needed libraries of [SLIM_MIN_BYTES] or more. The part needed is the closure inside the jar
     * from the classes the reached code refers to; a generated service client (operations as `…Request`/`…Response`)
     * by its operations' closures, the client classes kept (the bound [JarSplit] computes).
     */
    fun slims(result: Result, bytecode: Map<String, Bytecode>, classArtifact: Map<String, String>, minBytes: Long = SLIM_MIN_BYTES): List<Slim> {
        val byLib = HashMap<String, MutableSet<String>>()
        val calls = HashMap<String, MutableSet<String>>()
        val appsOf = HashMap<String, MutableSet<String>>()
        val refs = bytecode.values.flatMap { it.references }.groupBy { it.fromClass }
        for (app in result.apps) for (c in app.reached) for (r in refs[c].orEmpty()) {
            val lib = classArtifact[r.toClass]?.let(::key) ?: continue
            if ((app.runtime[lib] ?: 0L) < minBytes) continue
            byLib.getOrPut(lib) { HashSet() } += r.toClass
            calls.getOrPut(lib) { HashSet() } += "${r.toClass}#${r.toMember}"
            appsOf.getOrPut(lib) { HashSet() } += app.path
        }
        return byLib.mapNotNull { (lib, used) ->
            val file = result.files[lib] ?: return@mapNotNull null
            val jar = JarSplit.read(file)
            val total = jar.values.sumOf { it.size }
            val internal = used.map { it.replace('.', '/') }
            val seeds = jar.keys.filter { k -> internal.any { k == it || k.startsWith("$it$") } }.toSet()
            // The classes referred to aren't in this jar (another artifact of the library holds them): nothing to say.
            if (seeds.isEmpty()) return@mapNotNull null
            val operations = JarSplit.operations(jar)
            val needed = if (operations.isEmpty()) JarSplit.closure(jar, seeds, emptySet())
            else {
                val root = internal.filter { it.endsWith("Client") }.minByOrNull { it.length }?.substringBeforeLast('/')
                val client = jar.keys.filter { root != null && it.substringBeforeLast('/') == root && "Async" !in it }.toSet()
                val ops = calls.getValue(lib).filter { it.substringBefore('#').replace('.', '/') in client }
                    .map { it.substringAfter('#').replaceFirstChar(Char::uppercase) }.filter { it in operations }.toSet()
                client + ops.flatMap { JarSplit.closure(jar, JarSplit.seeds(jar, it), client) }
            }
            Slim(lib, total, needed.sumOf { jar[it]?.size ?: 0L }, used.size, appsOf.getValue(lib))
        }.sortedByDescending { it.bytes - it.needed }
    }

    /** The metrics: all applications' external library bytes, and the bytes they carry without needing them, in MB. */
    fun metrics(result: Result): Map<String, Double> = mapOf(
        "appLibraryMB" to result.apps.sumOf { it.total } / 1e6,
        "appUnneededLibraryMB" to result.apps.sumOf { a -> a.unusedCode.values.sum() } / 1e6,
    )

    private fun mb(bytes: Long) = "%.1f MB".format(java.util.Locale.ROOT, bytes / 1e6)

    fun section(result: Result, slims: List<Slim>, limit: Int = 20): String = buildString {
        if (result.apps.isEmpty()) return ""
        appendLine("## External libraries per application")
        appendLine()
        appendLine(
            "What each application carries on its runtime classpath, in extracted bytes, against what its code needs (L1): a " +
                "class it reaches (its own, the entry points of the modules it packages, and what they refer to) uses the " +
                "library, or a needed library depends on it. Runtime-only libraries (a driver, a logging backend) no class " +
                "refers to show as not needed: check them before removing.",
        )
        appendLine()
        appendLine("| Application | Libraries | Extracted | Code libraries it doesn't need | Others no class refers to (check) |")
        appendLine("| --- | ---: | ---: | ---: | ---: |")
        for (a in result.apps.sortedByDescending { it.total }) {
            appendLine("| ${a.path} | ${a.runtime.size} | ${mb(a.total)} | ${mb(a.unusedCode.values.sum())} | ${mb(a.unneeded.values.sum() - a.unusedCode.values.sum())} |")
        }
        appendLine()
        if (result.proposals.isNotEmpty()) {
            appendLine("*Proposals*, by bytes saved over all applications (a library with the dependencies only it brings):")
            appendLine()
            appendLine("| Library | Its jar | Applications carrying it unneeded (saving each) | Used by | Proposal |")
            appendLine("| --- | ---: | --- | --- | --- |")
            for (p in result.proposals.take(limit)) {
                val apps = p.apps.entries.sortedBy { it.key }.joinToString { "${it.key} ${mb(it.value)}" }
                val users = if (p.users.isEmpty()) "no class" else p.users.entries.joinToString("; ") { (m, cs) ->
                    "$m: " + cs.take(3).joinToString { "`${it.substringAfterLast('.')}`" } + if (cs.size > 3) ", ${cs.size - 3} more" else ""
                }
                val proposal = when {
                    p.referredBy != null -> "`${p.referredBy}`, which the applications need, refers to it: needed where that library loads it (an optional dependency); check the code path before moving anything"
                    p.users.isEmpty() -> "no class refers to it: check whether it is runtime-only (a driver, a backend, a service provider); if not, remove the declaration"
                    else -> "move its users into a module only their applications take ([Move Class](https://refactoring.com/catalog/moveFunction.html))"
                }
                appendLine("| `${p.library}` | ${mb(p.bytes)} | $apps | $users | $proposal |")
            }
            if (result.proposals.size > limit) appendLine("| ${result.proposals.size - limit} more | | | | |")
            appendLine()
        }
        if (slims.isNotEmpty()) {
            appendLine("*Slimming candidates*: large libraries the applications need only a part of, the part their code reaches inside the jar (a generated service client by the operations it calls). Split the jar, or slim it in the build (`gda analyze jar`, D119).")
            appendLine()
            appendLine("| Library | Its jar | Part needed | Classes referred to | Applications |")
            appendLine("| --- | ---: | ---: | ---: | --- |")
            for (s in slims.take(limit)) appendLine("| `${s.library}` | ${mb(s.bytes)} | ${mb(s.needed)} | ${s.classes} | ${s.apps.sorted().joinToString()} |")
            appendLine()
        }
    }
}
