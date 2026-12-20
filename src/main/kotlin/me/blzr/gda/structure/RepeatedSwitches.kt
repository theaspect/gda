package me.blzr.gda.structure

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LookupSwitchInsnNode
import org.objectweb.asm.tree.TableSwitchInsnNode
import org.objectweb.asm.tree.TypeInsnNode

/**
 * Repeated switches (F1, [Replace Conditional with Polymorphism](https://refactoring.com/catalog/replaceConditionalWithPolymorphism.html)):
 * the same list of one enum's constants in several places, each a copy to keep in step. Read from bytecode:
 *
 * - **A switch**: Kotlin compiles a `when` over an enum to a `tableswitch` over `$WhenMappings.$EnumSwitchMapping$N`,
 *   javac to one over `$SwitchMap$…`; the mapping's static initializer says which constant each case key stands for.
 * - **A list**: a method naming three constants of one enum or more (`x in setOf(A, B, C)`, `x == A || x == B`).
 *
 * Only the target's own enums count; the enum's own class is left out.
 */
object RepeatedSwitches {
    /** [TYPE]: a method testing two classes or more with `instanceof` (a `when` with `is` branches), [Site.enum] empty (F13). */
    enum class Kind { SWITCH, LIST, TYPE }

    /** In [cls]'s [member], a [kind] naming [cases] of [enum] (dotted internal names, nested classes with `$`). */
    data class Site(val cls: String, val member: String, val enum: String, val kind: Kind, val cases: Set<String>)

    /** A switch before its mapping is known: the mapping field (`owner#name`) and the case keys. */
    data class Pending(val cls: String, val member: String, val mapping: String, val keys: Set<Int>)

    /** What one class file holds. [mappings]: mapping field → case key → (enum, constant). */
    data class ClassRead(
        val enums: Set<String>,
        val mappings: Map<String, Map<Int, Pair<String, String>>>,
        val pending: List<Pending>,
        val lists: List<Site>,
        /** The enum's constants, when the class is one (F12). */
        val constants: List<String> = emptyList(),
    )

    /** Fewer constants than this in one method are a comparison, not a list. */
    const val MIN_CASES = 3

    private val EMPTY = ClassRead(emptySet(), emptyMap(), emptyList(), emptyList())

    private fun isMapping(name: String) = name.startsWith("\$EnumSwitchMapping\$") || name.startsWith("\$SwitchMap\$")

    private fun dotted(internalName: String) = internalName.replace('/', '.')

    fun read(node: ClassNode): ClassRead {
        if (BytecodeReader.isGenerated(node.name)) return EMPTY
        val enums = if (node.access and Opcodes.ACC_ENUM != 0) setOf(dotted(node.name)) else emptySet()
        val holdsMappings = node.fields.any { isMapping(it.name) }
        val mappings = HashMap<String, HashMap<Int, Pair<String, String>>>()
        val pending = mutableListOf<Pending>()
        val lists = mutableListOf<Site>()
        val top = BytecodeReader.topLevel(node.name)
        for (method in node.methods) {
            if (holdsMappings && method.name == "<clinit>") {
                readMappings(method.instructions.toArray(), node.name, mappings)
                continue
            }
            val member = BytecodeReader.memberOf(node.name, method.name)
            val insns = method.instructions.toArray()
            val named = HashMap<String, MutableSet<String>>()
            for ((i, insn) in insns.withIndex()) {
                if (insn !is FieldInsnNode || insn.opcode != Opcodes.GETSTATIC) continue
                if (isMapping(insn.name)) {
                    keys(insns, i)?.let { pending += Pending(top, member, "${dotted(insn.owner)}#${insn.name}", it) }
                    continue
                }
                if (!isConstant(insn) || BytecodeReader.topLevel(insn.owner) == top) continue
                named.getOrPut(dotted(insn.owner)) { mutableSetOf() } += insn.name
            }
            for ((enum, cases) in named) if (cases.size >= MIN_CASES) lists += Site(top, member, enum, Kind.LIST, cases)
            val tested = insns.filterIsInstance<TypeInsnNode>().filter { it.opcode == Opcodes.INSTANCEOF && !it.desc.startsWith("[") }
                .map { dotted(it.desc) }.toSet()
            if (tested.size >= 2) lists += Site(top, member, "", Kind.TYPE, tested)
        }
        val constants = if (enums.isEmpty()) emptyList() else node.fields.filter { it.access and Opcodes.ACC_ENUM != 0 }.map { it.name }
        return ClassRead(enums, mappings, pending, lists, constants)
    }

    /** A static field of its own class's type: an enum constant (a Kotlin object's `INSTANCE` aside). */
    private fun isConstant(insn: FieldInsnNode) =
        insn.desc == "L${insn.owner};" && insn.name != "INSTANCE" && insn.name != "Companion"

    /**
     * A mapping's static initializer: `mapping[Enum.X.ordinal()] = key`, stored through the field itself (javac, which
     * loads it for each entry) or through a local array put into the field at the end (Kotlin).
     */
    private fun readMappings(insns: Array<AbstractInsnNode>, owner: String, into: HashMap<String, HashMap<Int, Pair<String, String>>>) {
        var current: String? = null
        val buffer = mutableListOf<Pair<Int, Pair<String, String>>>()
        var constant: Pair<String, String>? = null
        var key: Int? = null
        for (insn in insns) {
            when {
                insn is FieldInsnNode && isMapping(insn.name) && insn.opcode == Opcodes.GETSTATIC -> current = "${dotted(insn.owner)}#${insn.name}"
                insn is FieldInsnNode && isMapping(insn.name) && insn.opcode == Opcodes.PUTSTATIC -> {
                    into.getOrPut("${dotted(owner)}#${insn.name}") { HashMap() }.putAll(buffer)
                    buffer.clear()
                }
                insn is FieldInsnNode && insn.opcode == Opcodes.GETSTATIC && isConstant(insn) -> {
                    constant = dotted(insn.owner) to insn.name
                    key = null
                }
                insn.opcode == Opcodes.IASTORE -> {
                    val c = constant
                    val k = key
                    if (c != null && k != null) {
                        val target = current
                        if (target != null) into.getOrPut(target) { HashMap() }[k] = c else buffer += k to c
                    }
                    constant = null
                    key = null
                }
                constant != null -> intValue(insn)?.let { key = it }
            }
        }
    }

    private fun intValue(insn: AbstractInsnNode): Int? = when {
        insn.opcode in Opcodes.ICONST_M1..Opcodes.ICONST_5 -> insn.opcode - Opcodes.ICONST_0
        insn is IntInsnNode && (insn.opcode == Opcodes.BIPUSH || insn.opcode == Opcodes.SIPUSH) -> insn.operand
        insn is LdcInsnNode && insn.cst is Int -> insn.cst as Int
        else -> null
    }

    /** The case keys of the first switch after a mapping is loaded (a few instructions on, past a null check). */
    private fun keys(insns: Array<AbstractInsnNode>, from: Int): Set<Int>? {
        for (insn in insns.drop(from + 1).take(24)) {
            when (insn) {
                is TableSwitchInsnNode -> return (insn.min..insn.max).filterIndexed { i, _ -> insn.labels[i] != insn.dflt }.toSet()
                is LookupSwitchInsnNode -> return insn.keys.toSet()
            }
        }
        return null
    }

    /** The sites of a set of class files, switches resolved through the mappings they hold. */
    fun resolve(reads: List<ClassRead>): List<Site> {
        val mappings = reads.flatMap { it.mappings.entries }.associate { it.key to it.value }
        val switches = reads.flatMap { it.pending }.mapNotNull { p ->
            val entries = mappings[p.mapping] ?: return@mapNotNull null
            val cases = p.keys.mapNotNull { entries[it] }
            val enum = cases.firstOrNull()?.first ?: return@mapNotNull null
            Site(p.cls, p.member, enum, Kind.SWITCH, cases.map { it.second }.toSet())
        }
        return (switches + reads.flatMap { it.lists }).distinct()
    }

    /** Sites of one enum whose cases mostly agree (Jaccard at least [SAME]), a list copied into each. */
    data class Copies(val enum: String, val sites: List<Site>) {
        val union: Set<String> = sites.flatMapTo(sortedSetOf()) { it.cases }
        val common: Set<String> = sites.map { it.cases }.reduce { a, b -> a intersect b }
        val drift: Set<String> = union - common
    }

    private const val SAME = 0.6

    private fun jaccard(a: Set<String>, b: Set<String>) = (a intersect b).size.toDouble() / (a union b).size

    /** Groups of copies per enum, the target's own enums only, two places or more. */
    fun copies(sites: List<Site>, enums: Set<String>, exclude: Set<String> = emptySet()): List<Copies> {
        val kept = sites.filter { it.enum in enums && it.cls !in exclude && it.cases.size >= MIN_CASES }
            .groupBy { Triple(it.cls, it.member, it.enum) }.map { (_, same) -> same.maxBy { it.cases.size } }
        val groups = mutableListOf<Copies>()
        for ((enum, ofEnum) in kept.groupBy { it.enum }) {
            val clusters = mutableListOf<MutableList<Site>>()
            for (site in ofEnum.sortedByDescending { it.cases.size }) {
                val home = clusters.firstOrNull { c -> jaccard(c.first().cases, site.cases) >= SAME }
                if (home != null) home += site else clusters += mutableListOf(site)
            }
            clusters.filter { it.size >= 2 }.forEach { groups += Copies(enum, it) }
        }
        return groups.sortedWith(compareByDescending<Copies> { it.sites.size * it.union.size }.thenBy { it.enum })
    }

    /** An enum's switches in different methods: the type code [Replace Conditional with Polymorphism] is about. */
    data class Switched(val enum: String, val sites: List<Site>)

    /** The target's enums switched over in two methods or more, any number of cases. */
    fun switched(sites: List<Site>, enums: Set<String>, exclude: Set<String> = emptySet()): List<Switched> =
        sites.filter { it.kind == Kind.SWITCH && it.enum in enums && it.cls !in exclude }
            .distinctBy { Triple(it.cls, it.member, it.enum) }
            .groupBy { it.enum }.filterValues { it.size >= 2 }
            .map { (enum, of) -> Switched(enum, of.sortedByDescending { it.cases.size }) }
            .sortedWith(compareByDescending<Switched> { it.sites.size }.thenBy { it.enum })

    private fun simple(enum: String) = enum.substringAfterLast('.').replace('$', '.')

    private fun place(s: Site) = "`${s.cls.substringAfterLast('.')}.${s.member}` (${s.kind.name.lowercase()} of ${s.cases.size})"

    private fun places(sites: List<Site>, shown: Int = 6) =
        sites.take(shown).joinToString("; ") { place(it) } + if (sites.size > shown) "; ${sites.size - shown} more" else ""

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 20): String = buildString {
        val enums = bytecode.values.flatMapTo(HashSet()) { it.enums }
        val sites = bytecode.values.flatMap { it.switches }
        val switched = switched(sites, enums, exclude)
        val groups = copies(sites, enums, exclude)
        if (switched.isEmpty() && groups.isEmpty()) return ""
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        fun modules(of: List<Site>) = of.mapNotNull { moduleOf[it.cls] }.toSet().size
        appendLine("## Repeated switches")
        appendLine()
        appendLine(
            "The same enum switched over in several places, and the same list of its constants copied (F1). Each copy must " +
                "change when a constant is added. Switches over one enum in many places are a candidate for " +
                "[Replace Conditional with Polymorphism](https://refactoring.com/catalog/replaceConditionalWithPolymorphism.html): " +
                "the behaviour on the constants, or a handler per case injected as a list.",
        )
        appendLine()
        if (switched.isNotEmpty()) {
            appendLine("| Enum switched over | Switches | Classes | Modules | Where |")
            appendLine("| --- | --- | --- | --- | --- |")
            for (s in switched.take(limit)) {
                appendLine("| `${simple(s.enum)}` | ${s.sites.size} | ${s.sites.map { it.cls }.toSet().size} | ${modules(s.sites)} | ${places(s.sites)} |")
            }
            if (switched.size > limit) appendLine("| ${switched.size - limit} more | | | | |")
            appendLine()
        }
        fun copiesTable(title: String, of: List<Copies>, shown: Int) {
            if (of.isEmpty()) return
            appendLine(title)
            appendLine()
            appendLine("| Enum | Places | Cases | Drift | Where |")
            appendLine("| --- | --- | --- | --- | --- |")
            for (g in of.take(shown)) {
                val drift = if (g.drift.isEmpty()) "none" else g.drift.take(6).joinToString { "`$it`" } + if (g.drift.size > 6) ", ${g.drift.size - 6} more" else ""
                appendLine("| `${simple(g.enum)}` | ${g.sites.size} in ${modules(g.sites)} module(s) | ${g.union.size} | $drift | ${places(g.sites)} |")
            }
            if (of.size > shown) appendLine("| ${of.size - shown} more | | | | |")
            appendLine()
        }
        val (withSwitch, listsOnly) = groups.partition { g -> g.sites.any { it.kind == Kind.SWITCH } }
        copiesTable(
            "*Copied case lists*: switches (and sets) naming mostly the same constants. *Drift*: constants some copies have " +
                "and others lack, a copy left behind or a deliberate difference to check.",
            withSwitch, limit,
        )
        copiesTable(
            "*Copied lists of constants*, no switch among them: mostly data (a configuration, a list of fields). A list " +
                "repeated with small differences may want one named set the copies extend; fields listed alike by a parser, " +
                "a sync service and a configuration are mirrored code (F8).",
            listsOnly, limit / 2,
        )
    }
}
