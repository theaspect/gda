package me.blzr.gda.structure

import org.objectweb.asm.ClassReader
import org.objectweb.asm.Handle
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MultiANewArrayInsnNode
import org.objectweb.asm.tree.TypeInsnNode
import java.io.File
import java.util.zip.ZipFile

/**
 * Splitting one generated library jar into smaller jars without moving a class to another package (D119): the owner's
 * case is an SDK service client whose `model` package holds thousands of classes most users never load (a 48 MB
 * extracted jar against a function's size limit).
 *
 * The jar is read as bytecode, its build never run. An *operation* is a method of the client interface taking a
 * `…Request`; its closure is its request, response, marshaller and paginator classes and everything they reach,
 * the client classes aside (they name every operation). Operations group by the resource they act on
 * (`CreateTrainingJob`, `ListTrainingJobs` → `TrainingJob`), resources into families by their first word
 * (`Training…`). A family's exclusive classes form its jar; classes two families reach, and those no operation
 * reaches, stay in the core jar. Sizes are extracted bytes, what a function's limit counts.
 */
object JarSplit {
    /** One class file: its internal name, extracted size, and the classes of the jar it refers to. */
    /** [supers]: its superclass and interfaces inside the jar, what the verifier loads with it. */
    data class Entry(val name: String, val size: Long, val refs: Set<String>, val supers: Set<String> = emptySet())

    fun read(jar: File): Map<String, Entry> = ZipFile(jar).use { zip ->
        val raw = zip.entries().asSequence().filter { it.name.endsWith(".class") && !it.isDirectory }
            .associate { e -> e.name.removeSuffix(".class") to (e.size to zip.getInputStream(e).use { it.readBytes() }) }
        raw.mapValues { (name, v) ->
            val reader = ClassReader(v.second)
            val supers = (listOfNotNull(reader.superName) + reader.interfaces).filter { it in raw }.toSet()
            Entry(name, v.first, refs(v.second).filter { it in raw && it != name }.toSet(), supers)
        }
    }

    /**
     * Level A of slimming a generated client jar for one user (F039, Q83): keep what the JVM's verifier and the compiler
     * see when the client is used, drop the rest. Kept: every class outside the model, transform and paginator packages
     * (the asynchronous client aside, which a synchronous user never loads); every class the synchronous client
     * classes name (each operation's request, response, builder, marshaller, iterable, the modeled exceptions), with
     * their nested classes and supertypes; and the closures of the operations [uses] calls. Dropped: the deep shapes
     * of the other operations, loaded only when those operations run.
     */
    fun keepList(jar: Map<String, Entry>, root: String, uses: Set<String>): Set<String> {
        val deep = setOf("$root/model/", "$root/transform/", "$root/paginators/")
        val client = jar.keys.filter { it.substringBeforeLast('/') == root && "Async" !in it.substringAfterLast('/') }.toSet()
        val keep = HashSet<String>()
        keep += jar.keys.filter { k -> deep.none { k.startsWith(it) } && !(k.substringBeforeLast('/') == root && "Async" in k.substringAfterLast('/')) }
        for (c in client) keep += jar.getValue(c).refs.filter { r -> "Async" !in r.substringAfterLast('/') && !r.substringAfterLast('/').contains("Publisher") }
        keep += jar.keys.filter { it.substringAfterLast('/').substringBefore('$').endsWith("Exception") }
        // Every root-package class stops a closure: an async paginator's publisher names the async client, which names all.
        val stop = jar.keys.filter { it.substringBeforeLast('/') == root }.toSet()
        for (op in uses) keep += closure(jar, seeds(jar, op).filter { "Publisher" !in it }.toSet(), stop)
        // Nested classes go with their outer class (a request's Builder in the client's signatures), supertypes too.
        val outers = keep.map { it.substringBefore('$') }.toSet()
        keep += jar.keys.filter { it.contains('$') && it.substringBefore('$') in outers && deep.any { d -> it.startsWith(d) } && it.substringAfterLast('$').let { n -> n == "Builder" || n == "BuilderImpl" } && it.substringBefore('$') in client.flatMap { c -> jar.getValue(c).refs } }
        val queue = ArrayDeque(keep)
        while (queue.isNotEmpty()) for (s in jar[queue.removeFirst()]?.supers.orEmpty()) if (keep.add(s)) queue += s
        return keep
    }

    /** Every class a class file names: supertypes, field and method types, instructions, nested classes. */
    fun refs(bytes: ByteArray): Set<String> {
        val node = ClassNode().also { ClassReader(bytes).accept(it, ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES) }
        val out = HashSet<String>()
        fun type(t: Type) {
            when (t.sort) {
                Type.ARRAY -> type(t.elementType)
                Type.OBJECT -> out += t.internalName
                Type.METHOD -> { type(t.returnType); t.argumentTypes.forEach(::type) }
            }
        }
        fun desc(d: String?) = d?.let { type(Type.getType(it)) }
        node.superName?.let { out += it }
        out += node.interfaces
        node.outerClass?.let { out += it }
        node.innerClasses.forEach { ic -> out += ic.name; ic.outerName?.let { out += it } }
        node.fields.forEach { desc(it.desc) }
        for (m in node.methods) {
            desc(m.desc)
            out += m.exceptions
            for (insn in m.instructions) when (insn) {
                is MethodInsnNode -> { if (!insn.owner.startsWith("[")) out += insn.owner; desc(insn.desc) }
                is FieldInsnNode -> { out += insn.owner; desc(insn.desc) }
                is TypeInsnNode -> type(Type.getObjectType(insn.desc))
                is LdcInsnNode -> (insn.cst as? Type)?.let(::type)
                is MultiANewArrayInsnNode -> desc(insn.desc)
                is InvokeDynamicInsnNode -> insn.bsmArgs.forEach { a -> if (a is Handle) { out += a.owner; desc(a.desc) } else if (a is Type) type(a) }
            }
        }
        return out
    }

    /** The operations: a `…Request` class with its `…Response` (`CreateModelRequest`, `CreateModelResponse` → `CreateModel`). */
    fun operations(jar: Map<String, Entry>): Set<String> {
        val simple = jar.keys.map { it.substringAfterLast('/') }.toSet()
        // A base request others extend (`SageMakerRequest`) is no operation (R: level B stubbed it, breaking compilation).
        val bases = jar.values.flatMap { it.supers }.map { it.substringAfterLast('/') }.toSet()
        return simple.filter { it.endsWith("Request") && it !in bases && it.removeSuffix("Request") + "Response" in simple }.map { it.removeSuffix("Request") }.toSet()
    }

    /**
     * Level B (F039): of level A's [keep], the classes of operations [uses] doesn't call (their request, response,
     * marshaller and iterable, nested classes too), to be replaced by empty stubs of the same name and superclass. The
     * verifier only needs the class hierarchy when it links the client; the compiler refuses a call that needs more.
     */
    fun stubs(jar: Map<String, Entry>, keep: Set<String>, uses: Set<String>): Set<String> {
        val unused = operations(jar) - uses
        val roles = listOf("Request", "Response", "RequestMarshaller", "Iterable")
        return keep.filter { k ->
            val outer = k.substringAfterLast('/').substringBefore('$')
            roles.any { r -> outer.endsWith(r) && outer.removeSuffix(r) in unused }
        }.toSet()
    }

    /** An operation's seeds: its request, response, marshaller and paginators, wherever they are in the jar. */
    fun seeds(jar: Map<String, Entry>, operation: String): Set<String> = jar.keys.filter { k ->
        val simple = k.substringAfterLast('/')
        simple == "${operation}Request" || simple == "${operation}Response" || simple == "${operation}RequestMarshaller" ||
            simple.startsWith("${operation}Iterable") || simple.startsWith("${operation}Publisher") ||
            simple.startsWith("${operation}Request$") || simple.startsWith("${operation}Response$")
    }.toSet()

    /** What [seeds] reach, [stop] classes not entered. */
    fun closure(jar: Map<String, Entry>, seeds: Set<String>, stop: Set<String>): Set<String> {
        val seen = HashSet<String>()
        val queue = ArrayDeque(seeds)
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            if (c in stop || !seen.add(c)) continue
            jar[c]?.refs?.forEach { if (it !in seen) queue += it }
        }
        return seen
    }

    private val VERBS = Regex("""^(Create|Describe|List|Delete|Update|Stop|Start|Add|Get|Put|Search|Batch\w*?|Register|Deregister|Associate|Disassociate|Import|Export|Send|Retry|Enable|Disable|Query|Render|Attach|Detach|Invoke|Remove|Accept|Reject|Cancel|Promote|Discover|Rollback|Restore|Copy|Run|Upgrade|Verify|Validate|Tag|Untag)(?=[A-Z])""")

    /** The resource an operation acts on: its name without the verb, a list's plural made singular. */
    fun resource(operation: String): String {
        val noun = VERBS.replace(operation, "").ifEmpty { operation }
        return when {
            noun.endsWith("ies") -> noun.dropLast(3) + "y"
            noun.endsWith("sses") -> noun.dropLast(2)
            noun.endsWith("s") && !noun.endsWith("ss") && !noun.endsWith("us") -> noun.dropLast(1)
            else -> noun
        }
    }

    /** A resource's family: its first word (`TrainingJob` → `Training`). */
    fun family(resource: String) = resource.takeWhile { it.isUpperCase() } + resource.dropWhile { it.isUpperCase() }.takeWhile { it.isLowerCase() || it.isDigit() }

    /**
     * A family: its [operations], the classes its jar holds ([exclusive]), all its operations reach ([reached]), and the
     * families whose jars it needs ([dependsOn]): a family that mostly reaches others' shapes (a search) depends on their
     * jars instead of making those shapes shared.
     */
    data class Family(val name: String, val operations: Set<String>, val exclusive: Set<String>, val reached: Set<String>, val dependsOn: Set<String> = emptySet())

    data class Split(
        val jar: Map<String, Entry>,
        val client: Set<String>,
        val families: List<Family>,
        val core: Set<String>,
        val closures: Map<String, Set<String>>,
        /** The asynchronous client and the publishers its paginators return: a jar of their own, a synchronous user needs none. */
        val async: Set<String> = emptySet(),
    ) {
        fun size(classes: Collection<String>) = classes.sumOf { jar[it]?.size ?: 0L }
        val total get() = size(jar.keys)
    }

    /**
     * The split: per family, the classes only its operations reach; the core, everything else. [root]: the service's
     * root package (`com/example/services/shop`), whose classes (the clients, their builders and
     * configuration) name every operation: the stop set.
     */
    fun split(jar: Map<String, Entry>, root: String, byResource: Boolean = false): Split {
        val client = jar.keys.filter { it.substringBeforeLast('/') == root }.toSet()
        val operations = operations(jar)
        val closures = operations.associateWith { closure(jar, seeds(jar, it), client) }
        // By resource, finer jars (J3: a family of 38 operations where a user calls 3).
        val familyOf = operations.associateWith { if (byResource) resource(it) else family(resource(it)) }
        val reachedBy = HashMap<String, MutableSet<String>>()
        for ((op, classes) in closures) for (c in classes) reachedBy.getOrPut(c) { HashSet() } += familyOf.getValue(op)
        // The asynchronous side is a jar of its own (J001: 1.9 MB of the client the owner's synchronous code never loads).
        val async = jar.keys.filter { k -> k.substringAfterLast('/').let { "Async" in it || (k.contains("/paginators/") && "Publisher" in it) } }.toSet()
        val size = { classes: Collection<String> -> classes.sumOf { jar[it]?.size ?: 0L } }
        val reachedOf = operations.groupBy { familyOf.getValue(it) }.mapValues { (_, ops) -> ops.flatMapTo(HashSet()) { closures.getValue(it) } - async }
        // A consumer reaches more shared bytes than its own (J001: a search family, 6.3 MB reached, 1.7 MB its own):
        // ownership is decided among the other families, and the consumer depends on the owners' jars.
        val consumers = reachedOf.filter { (_, reached) ->
            val own = reached.filter { reachedBy[it]?.size == 1 }
            size(reached) - size(own) > size(own)
        }.keys
        val owners = HashMap<String, MutableSet<String>>()
        for ((f, reached) in reachedOf) if (f !in consumers) for (c in reached) owners.getOrPut(c) { HashSet() } += f
        val families = reachedOf.map { (name, reached) ->
            val ops = operations.filter { familyOf.getValue(it) == name }.toSortedSet()
            if (name !in consumers) return@map Family(name, ops, reached.filter { owners[it]?.size == 1 }.toSet(), reached)
            val mine = reached.filter { owners[it].isNullOrEmpty() && reachedBy[it]?.size == 1 }.toSet()
            val needs = reached.mapNotNull { c -> owners[c]?.singleOrNull() }.toSet()
            Family(name, ops, mine, reached, needs)
        }
        val exclusive = families.flatMapTo(HashSet()) { it.exclusive }
        return Split(jar, client - async, families.sortedByDescending { f -> size(f.exclusive) }, jar.keys - exclusive - async, closures, async)
    }

    /**
     * The split as files, one per jar: `core.txt`, `async.txt`, `family-<name>.txt`, each a class file path per line
     * (`a/b/C.class`), and `families.tsv` (family, operations, the families it depends on): what a packaging step
     * includes in each jar.
     */
    fun writeLists(split: Split, dir: File) {
        dir.mkdirs()
        fun write(name: String, classes: Collection<String>) =
            File(dir, name).writeText(classes.sorted().joinToString("\n", postfix = "\n") { "$it.class" })
        write("core.txt", split.core)
        write("async.txt", split.async)
        for (f in split.families) write("family-${f.name.lowercase()}.txt", f.exclusive)
        File(dir, "families.tsv").writeText(split.families.joinToString("\n", postfix = "\n") { f ->
            "${f.name.lowercase()}\t${f.operations.joinToString(",")}\t${f.dependsOn.joinToString(",") { it.lowercase() }}"
        })
    }

    private fun mb(bytes: Long) = "%.1f MB".format(java.util.Locale.ROOT, bytes / 1_000_000.0)

    /**
     * The report. [uses]: operations a user calls (the owner's application), to size what it needs: the core plus the
     * families of those operations, and, as the lower bound, the core's client plus the operations' closures alone.
     */
    fun report(split: Split, jarName: String, uses: Set<String>): String = buildString {
        val jar = split.jar
        appendLine("# Splitting `$jarName`")
        appendLine()
        appendLine("Read as bytecode: ${jar.size} classes, ${mb(split.total)} extracted; ${split.closures.size} operations in ${split.families.size} families (D119).")
        appendLine()
        appendLine("## By package")
        appendLine()
        appendLine("| Package | Classes | Extracted |")
        appendLine("| --- | ---: | ---: |")
        for ((pkg, of) in jar.values.groupBy { it.name.substringBeforeLast('/') }.entries.sortedByDescending { e -> e.value.sumOf { it.size } }.take(12)) {
            appendLine("| `${pkg.replace('/', '.')}` | ${of.size} | ${mb(of.sumOf { it.size })} |")
        }
        appendLine()
        val sizes = split.closures.values.map { split.size(it) }.sorted()
        appendLine("## Operations")
        appendLine()
        appendLine("One operation's closure (request, response, marshaller, paginators and what they reach): median ${mb(sizes[sizes.size / 2])}, largest ${mb(sizes.last())}. The client classes (${split.client.size}, ${mb(split.size(split.client))}) name every operation's request and response, so they stay in the core.")
        appendLine()
        appendLine("## Families")
        appendLine()
        val core = split.core
        val shared = core - split.client - core.filter { it.substringAfterLast('/').let { s -> !s.endsWith("Request") && !s.endsWith("Response") } && split.closures.values.none { c -> it in c } }.toSet()
        appendLine("Core jar: ${core.size} classes, ${mb(split.size(core))}: the synchronous client ${mb(split.size(split.client))}, shapes several families reach ${mb(split.size(shared))}, the rest (endpoints, auth, waiters, unreached) ${mb(split.size(core) - split.size(split.client) - split.size(shared))}. Asynchronous jar (the async client, its paginators' publishers): ${split.async.size} classes, ${mb(split.size(split.async))}.")
        val consumers = split.families.filter { it.dependsOn.isNotEmpty() }
        if (consumers.isNotEmpty()) appendLine("Families depending on others' jars (they mostly reach shared shapes): " + consumers.joinToString { "`${it.name}` → ${it.dependsOn.size} families" } + ".")
        appendLine()
        appendLine("Family jars, largest first:")
        appendLine()
        appendLine("| Family | Operations | Exclusive classes | Its jar | Reached in all |")
        appendLine("| --- | ---: | ---: | ---: | ---: |")
        for (f in split.families.take(40)) appendLine("| `${f.name}` | ${f.operations.size} | ${f.exclusive.size} | ${mb(split.size(f.exclusive))} | ${mb(split.size(f.reached))} |")
        if (split.families.size > 40) appendLine("| ${split.families.size - 40} more | | | ${mb(split.families.drop(40).sumOf { split.size(it.exclusive) })} | |")
        appendLine()
        if (uses.isNotEmpty()) {
            val known = uses.filter { it in split.closures }
            val used = split.families.filter { f -> f.operations.any { it in known } }
            val families = (used + split.families.filter { f -> used.any { u -> f.name in u.dependsOn } }).distinctBy { it.name }
            val needed = core + families.flatMap { it.exclusive }
            val minimal = split.client + known.flatMap { split.closures.getValue(it) - split.async }
            appendLine("## One user")
            appendLine()
            appendLine("Operations used: ${known.sorted().joinToString { "`$it`" }}${if (known.size < uses.size) "; not found: ${(uses - known.toSet()).joinToString()}" else ""}.")
            appendLine()
            appendLine("| Layout | Classes | Extracted |")
            appendLine("| --- | ---: | ---: |")
            appendLine("| The whole jar today | ${jar.size} | ${mb(split.total)} |")
            appendLine("| The core and the families used (${families.joinToString { it.name }}), synchronous | ${needed.size} | ${mb(split.size(needed))} |")
            appendLine("| Lower bound: the synchronous client and these operations' closures | ${minimal.size} | ${mb(split.size(minimal))} |")
            appendLine()
            appendLine(
                "Caveat, unverified: the client interface's methods name every operation's request and response class. The JVM " +
                    "loads a class when code using it runs, so a family jar left off the classpath matters only to its own " +
                    "operations, unless the verifier needs a missing class while linking the client: to check on a real run.",
            )
            appendLine()
        }
    }
}
