package me.blzr.gda.structure

/**
 * Variant shapes (F13, D182): the four ways a build spells "one of these kinds", and which other way each family wants.
 * The owner (2026-12-21): look both ways, a sealed type that should open up, an interface that should become an enum;
 * every shape judged for a change into every other one.
 *
 * - **enum**: the constants of one type ([GatheringEnums] judges them: case classes in other modules).
 * - **sealed**: a sealed class or interface and its permitted subclasses (the class files' `PermittedSubclasses`).
 * - **beans**: an open interface with three implementations or more in the build.
 * - **enums**: an interface two enums or more implement.
 *
 * What decides, per family: where its variants live (one module, or several); whether they hold state (their own
 * instance fields; a bean's injected dependencies are fields too); whether callers test which variant they hold
 * (*type switches*: a method testing two variants or more with `instanceof`, a `when` with `is` branches; an enum's
 * `when`); and whether each variant brings a module of its own into the family's module.
 *
 * - sealed → **enum**: three cases or more, none holding state: constants say the same, with a stable name to store.
 * - sealed → **beans**: two cases or more each bringing a module no other part of the family uses, at most one type
 *   switch: the root's module carries every case's dependencies for an exhaustiveness nobody uses.
 * - beans → **enum**: implementations without state and with short bodies (at most [MAX_CONSTANT_METHODS] methods, [MAX_CONSTANT_INSTRUCTIONS] instructions), all
 *   in one module (at most [MAX_ENUM] of them), none built by a framework: constants of an enum implementing it.
 * - beans → **sealed**: implementations all in the interface's module, tested by type in two places or more: sealed
 *   makes those tests exhaustive.
 * - enums → **enum**: the enums in one module, most of their users naming two of them or more: the split buys nothing.
 * - enum → sealed, enums or beans: [GatheringEnums.Strategy].
 */
object VariantShapes {
    enum class Shape { ENUM, SEALED, BEANS, ENUMS }

    /**
     * A class's direct supertypes (dotted, `Object` aside), its instance fields (injected dependencies included) and its
     * own methods (constructors, synthetic and generated `equals`/`hashCode`/`toString`/`copy`/`componentN` aside), and
     * those methods' instructions.
     */
    data class ClassShape(
        val cls: String, val supertypes: List<String>, val fields: Int, val methods: Int = 0, val instructions: Int = 0,
        /** Static fields besides a singleton's own (`INSTANCE`, a companion, compiler fields): a Kotlin object's properties. */
        val statics: Int = 0,
        /** Every constructor takes no argument: nothing passed to a base per instance (R153: subclasses passing a path). */
        val noArgs: Boolean = true,
    )

    private val COMPILER_STATICS = setOf("INSTANCE", "Companion", "\$VALUES", "\$ENTRIES", "\$stable", "\$\$delegatedProperties", "serialVersionUID")

    private val GENERATED_METHODS = Regex("""^(<init>|<clinit>|equals|hashCode|toString|copy|component\d+|readResolve)$""")

    /** A concrete or abstract class with a supertype; interfaces, enums, annotations and synthetic classes aside. */
    fun read(node: org.objectweb.asm.tree.ClassNode): ClassShape? {
        val skip = org.objectweb.asm.Opcodes.ACC_INTERFACE or org.objectweb.asm.Opcodes.ACC_ENUM or
            org.objectweb.asm.Opcodes.ACC_ANNOTATION or org.objectweb.asm.Opcodes.ACC_SYNTHETIC
        if (node.access and skip != 0 || BytecodeReader.isGenerated(node.name)) return null
        val supertypes = (listOfNotNull(node.superName) + node.interfaces)
            .filter { it != "java/lang/Object" && it != "java/lang/Enum" && it != "java/lang/Record" && !it.startsWith("java/io/Serializable") }
            .map { it.replace('/', '.') }
        if (supertypes.isEmpty()) return null
        val fields = node.fields.count { it.access and (org.objectweb.asm.Opcodes.ACC_STATIC or org.objectweb.asm.Opcodes.ACC_SYNTHETIC) == 0 }
        val own = node.methods.filter {
            it.access and (org.objectweb.asm.Opcodes.ACC_SYNTHETIC or org.objectweb.asm.Opcodes.ACC_BRIDGE) == 0 && !GENERATED_METHODS.matches(it.name)
        }
        val statics = node.fields.count { it.access and org.objectweb.asm.Opcodes.ACC_STATIC != 0 && it.name !in COMPILER_STATICS }
        val noArgs = node.methods.filter { it.name == "<init>" }.all { it.desc.startsWith("()") }
        return ClassShape(node.name.replace('/', '.'), supertypes, fields, own.size, own.sumOf { it.instructions.size() }, statics, noArgs)
    }

    data class Advice(
        val root: String,
        val module: String,
        val now: Shape,
        val to: Shape,
        val variants: Int,
        /** Variants per module. */
        val homes: Map<String, Int>,
        /** Methods telling the variants apart (type switches, an enum's switches). */
        val switches: Int,
        val why: String,
    )

    /** Implementations of an interface without state beyond which an enum stops being the simpler spelling. */
    const val MAX_ENUM = 30

    /** Own methods, and their instructions, beyond which a variant is a strategy, not a constant's body (a few lines). */
    const val MAX_CONSTANT_METHODS = 3
    const val MAX_CONSTANT_INSTRUCTIONS = 60

    /** Annotation packages of the frameworks that build a class themselves. */
    private val FRAMEWORKS = listOf("jakarta.inject.", "javax.inject.", "io.micronaut.", "org.springframework.", "com.google.inject.")

    /** Fewest implementations for an open interface to count as a family. */
    const val MIN_IMPLEMENTATIONS = 3

    private fun top(cls: String) = cls.substringBefore('$')

    /** A compiler-made class (a lambda, an anonymous object): `Outer$run$1`. */
    private fun anonymous(cls: String) = cls.split('$').drop(1).any { part -> part.isEmpty() || part.first().isDigit() || part.first().isLowerCase() }

    fun find(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Advice> {
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        fun module(cls: String) = moduleOf[top(cls)]
        val fields = bytecode.values.flatMap { it.classShapes }.associateBy { it.cls }
        val shapes = bytecode.values.flatMap { it.shapes.entries }.associate { it.key to it.value }
        val enums = bytecode.values.flatMapTo(HashSet()) { it.enums }
        val sealed = bytecode.values.flatMap { it.sealed.entries }.associate { it.key to it.value }
            .filterKeys { module(it) != null && top(it) !in exclude }
        val typeSites = bytecode.values.flatMap { it.switches }.filter { it.kind == RepeatedSwitches.Kind.TYPE && top(it.cls) !in exclude }
        val implementations = fields.values.filter { !anonymous(it.cls) && top(it.cls) !in exclude }
            .flatMap { f -> f.supertypes.map { it to f.cls } }.groupBy({ it.first }, { it.second })
        // Modules each top-level class refers to.
        val reaches = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) {
            val to = moduleOf[r.toClass] ?: continue
            reaches.getOrPut(r.fromClass) { HashSet() } += to
        }

        val annotations = bytecode.values.flatMap { it.annotations.entries }.associate { it.key to it.value }
        // A framework builds and injects it (a repository, a bean): no constant can stand in for it.
        fun managed(cls: String) = "abstract" in shapes[cls].orEmpty() ||
            annotations[top(cls)].orEmpty().any { a -> FRAMEWORKS.any { a.startsWith(it) } }
        // No state: no instance fields, no static ones (an object's properties), nothing passed to a base (R153).
        fun stateless(cls: String) = fields[cls]?.let { it.fields == 0 && it.statics == 0 && it.noArgs } == true && !managed(cls)
        // A constant's body stays short: a class with more methods is a strategy and keeps its own name.
        fun small(cls: String) = (fields[cls]?.methods ?: 0) <= MAX_CONSTANT_METHODS && (fields[cls]?.instructions ?: 0) <= MAX_CONSTANT_INSTRUCTIONS
        fun homes(variants: Collection<String>) = variants.groupingBy { module(it) ?: "?" }.eachCount()
        fun switches(variants: Set<String>) = typeSites.filter { site -> site.cases.count { it in variants } >= 2 }
            .map { it.cls to it.member }.toSet().size

        val advice = mutableListOf<Advice>()
        for ((root, subs) in sealed) {
            val home = module(root) ?: continue
            val variants = subs.toSet()
            val typeSwitches = switches(variants)
            if (subs.size >= 3 && subs.all { stateless(it) && small(it) }) {
                advice += Advice(root, home, Shape.SEALED, Shape.ENUM, subs.size, homes(subs), typeSwitches,
                    "every case an object without state: constants say the same, with a stable name to store")
                continue
            }
            // A top-level case's modules that neither the root nor another case reaches.
            val own = subs.filter { !it.contains('$') }.associateWith { reaches[it].orEmpty() - home }
            val specific = own.filter { (case, modules) ->
                (modules - reaches[root].orEmpty() - own.filterKeys { it != case }.values.flatten().toSet()).isNotEmpty()
            }
            if (specific.size >= 2 && typeSwitches <= 1) {
                advice += Advice(root, home, Shape.SEALED, Shape.BEANS, subs.size, homes(subs), typeSwitches,
                    "${specific.size} cases each bring a module of their own (${specific.keys.take(3).joinToString { it.substringAfterLast('.') }}), " +
                        "tested by type in $typeSwitches place(s): open it, each case a bean where its dependency is")
            }
        }
        for ((root, impls) in implementations) {
            val home = module(root) ?: continue
            if ("interface" !in shapes[root].orEmpty() || root in sealed || top(root) in exclude) continue
            val ofEnums = impls.filter { it in enums }
            if (ofEnums.size >= 2 && ofEnums.size == impls.size) {
                val modules = ofEnums.mapNotNull(::module).toSet()
                val users = HashMap<String, MutableSet<String>>()
                for (read in bytecode.values) for (r in read.references) {
                    if (r.toClass in ofEnums && r.fromClass !in ofEnums && r.fromClass != root) users.getOrPut(r.fromClass) { HashSet() } += r.toClass
                }
                val together = users.values.count { it.size >= 2 }
                if (modules.size == 1 && users.isNotEmpty() && together * 2 >= users.size) {
                    advice += Advice(root, home, Shape.ENUMS, Shape.ENUM, ofEnums.size, homes(ofEnums), 0,
                        "$together of ${users.size} users name two of the enums or more, all in ${modules.single()}: one enum")
                }
                continue
            }
            if (impls.size < MIN_IMPLEMENTATIONS || ofEnums.isNotEmpty()) continue
            val modules = impls.mapNotNull(::module).toSet()
            val typeSwitches = switches(impls.toSet())
            if (impls.size <= MAX_ENUM && modules.size == 1 && impls.all { stateless(it) && small(it) }) {
                advice += Advice(root, home, Shape.BEANS, Shape.ENUM, impls.size, homes(impls), typeSwitches,
                    "${impls.size} implementations without state or dependencies, all in ${modules.single()}: constants of an enum implementing it")
            } else if (modules == setOf(home) && typeSwitches >= 2) {
                advice += Advice(root, home, Shape.BEANS, Shape.SEALED, impls.size, homes(impls), typeSwitches,
                    "every implementation in its module, tested by type in $typeSwitches places: sealed makes those tests exhaustive")
            }
        }
        for (f in GatheringEnums.find(bytecode, exclude)) {
            val to = when (f.strategy) {
                GatheringEnums.Strategy.KEEP, GatheringEnums.Strategy.MOVE -> continue
                GatheringEnums.Strategy.UNTAG -> Shape.SEALED
                GatheringEnums.Strategy.SEALED -> Shape.SEALED
                GatheringEnums.Strategy.ENUMS -> Shape.ENUMS
                GatheringEnums.Strategy.BEANS -> Shape.BEANS
            }
            val homesOfCases = f.cases.values.flatten().groupingBy { module(it) ?: "?" }.eachCount()
            advice += Advice(f.enum, f.module, Shape.ENUM, to, f.constants, homesOfCases, f.shared.size,
                "${f.cases.size} of ${f.constants} cases have classes of their own (see *Gathering enums*)")
        }
        return advice.sortedWith(compareBy<Advice>({ it.now }, { it.to }).thenByDescending { it.variants }.thenBy { it.root })
    }

    private fun simple(cls: String) = cls.substringAfterLast('.').replace('$', '.')

    private fun counts(m: Map<String, Int>, shown: Int = 3) = m.entries.sortedByDescending { it.value }
        .let { e -> e.take(shown).joinToString(", ") { "${it.key} ${it.value}" } + if (e.size > shown) ", …" else "" }

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 30): String = buildString {
        val found = find(bytecode, exclude)
        if (found.isEmpty()) return ""
        appendLine("## Variant shapes")
        appendLine()
        appendLine(
            "Families of kinds spelled one way that another way would fit better (F13, D182): an *enum*'s constants, a " +
                "*sealed* type's cases, an open interface's implementations (*beans*), or *enums* sharing an interface. " +
                "*Where*: the variants per module (for an enum, its cases' own classes). *Switches*: methods telling the " +
                "variants apart (`is`/`instanceof` on two or more, an enum's `when`). An enum or sealed type keeps every case " +
                "in one module and its switches exhaustive; beans let each case live where its dependencies are; an enum per " +
                "module lets each module own its cases.",
        )
        appendLine()
        appendLine("| Family | Module | Now | Into | Variants | Where | Switches | Why |")
        appendLine("| --- | --- | --- | --- | ---: | --- | ---: | --- |")
        for (a in found.take(limit)) {
            appendLine(
                "| `${simple(a.root)}` | ${a.module} | ${a.now.name.lowercase()} | **${a.to.name.lowercase()}** | ${a.variants} | " +
                    "${counts(a.homes)} | ${a.switches} | ${a.why} |",
            )
        }
        if (found.size > limit) appendLine("| ${found.size - limit} more | | | | | | | |")
        appendLine()
    }
}
