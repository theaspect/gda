package me.blzr.gda.structure

import org.objectweb.asm.ClassReader
import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode
import org.objectweb.asm.tree.analysis.Analyzer
import org.objectweb.asm.tree.analysis.AnalyzerException
import org.objectweb.asm.tree.analysis.Frame
import org.objectweb.asm.tree.analysis.SourceInterpreter
import org.objectweb.asm.tree.analysis.SourceValue

/**
 * Value flow along call chains (F10, Q75): for each call, where each argument comes from, read with ASM's exact frames
 * (`Analyzer` with `SourceInterpreter`). Inside a method a value is followed through locals and casts to what made
 * it: a parameter of the method, a field, another call's result, a constant, a new object. Across methods, a parameter
 * origin is followed into the callers' arguments ([resolve]), so a string parameter's origins say what it holds: a
 * vendor's UUID turned into text, a code read from a row, a request's parameter.
 */
object ValueFlow {
    enum class Kind { PARAMETER, FIELD, CALL, CONSTANT, NEW, OTHER }

    /** Where a value comes from. [owner]/[name]: the field's or the called method's (dotted class, member); [index]: a parameter's. */
    data class Origin(val kind: Kind, val owner: String = "", val name: String = "", val index: Int = -1) {
        fun encode() = "$kind|$owner|$name|$index"

        companion object {
            fun decode(text: String): Origin = text.split('|').let { Origin(Kind.valueOf(it[0]), it[1], it[2], it[3].toInt()) }
        }
    }

    /** In [fromClass]'s [fromMember], argument [argument] (0-based, the receiver aside) of the call to [toClass]'s [toMember], of [type], comes from [origin]. */
    data class Flow(
        val fromClass: String, val fromMember: String, val toClass: String, val toMember: String,
        val argument: Int, val type: String, val origin: Origin,
    )

    /** What one class file holds: its calls' argument flows and its methods' parameters (`name:Type`, key `Class#member`). */
    data class ClassFlows(val flows: List<Flow>, val parameters: Map<String, List<String>>)

    /** Argument types worth keeping whatever their origin: what an id or a code is held in. */
    private val KEPT_TYPES = setOf("java.lang.String", "java.util.UUID", "int", "long", "java.lang.Integer", "java.lang.Long")

    /** Calls whose arguments say nothing about the program: Kotlin's null checks and the like. */
    private val SKIPPED_OWNERS = setOf("kotlin/jvm/internal/Intrinsics")

    /** Characters a constant can't carry into the cache's tab-separated, `|`-joined records. */
    private val UNSAFE = Regex("""[\t\r\n|]""")

    fun read(bytes: ByteArray): ClassFlows = read(ClassNode().also { ClassReader(bytes).accept(it, 0) })

    fun read(node: ClassNode): ClassFlows {
        // A class generated for another (Micronaut's `$Bean$Definition`) passes values out of arrays it was handed:
        // 611 of one id's origins in R059 were such array elements. Its flows say nothing about the program.
        if (BytecodeReader.isGenerated(node.name)) return ClassFlows(emptyList(), emptyMap())
        val top = BytecodeReader.topLevel(node.name)
        val flows = mutableListOf<Flow>()
        val parameters = HashMap<String, List<String>>()
        for (method in node.methods) {
            // Members carry their descriptor here: overloads share a name but not their parameters (R059).
            val member = BytecodeReader.memberOf(node.name, method.name) + method.desc
            val arguments = Type.getArgumentTypes(method.desc)
            parameters["$top#$member"] = arguments.mapIndexed { i, type -> "${parameterName(method, i, arguments)}:${type.className}" }
            if (method.instructions.size() == 0) continue
            val frames = try { Analyzer(SourceInterpreter()).analyze(node.name, method) } catch (_: AnalyzerException) { continue }
            for (insn in method.instructions) {
                val frame = frames[method.instructions.indexOf(insn)] ?: continue
                // A call passes its arguments to the callee's parameters; a lambda's creation passes what it captures to
                // the first parameters of the method holding its body (after the receiver, for an instance method).
                val (owner, callee, shift) = when {
                    insn is MethodInsnNode && insn.owner !in SKIPPED_OWNERS && !insn.owner.startsWith("[") ->
                        Triple(insn.owner, insn.name + insn.desc, 0)
                    insn is InvokeDynamicInsnNode && insn.bsm.owner == "java/lang/invoke/LambdaMetafactory" ->
                        (insn.bsmArgs.getOrNull(1) as? Handle)?.let { body ->
                            Triple(body.owner, body.name + body.desc, if (body.tag == Opcodes.H_INVOKESTATIC) 0 else -1)
                        } ?: continue
                    else -> continue
                }
                val types = Type.getArgumentTypes(insn.desc())
                val base = frame.stackSize - types.size
                for ((k, type) in types.withIndex()) {
                    val argument = k + shift
                    if (argument < 0) continue
                    for (origin in origins(frame.getStack(base + k), frames, method, depth = 0)) {
                        if (!keep(type.className, origin)) continue
                        flows += Flow(top, member, BytecodeReader.topLevel(owner), BytecodeReader.memberOf(owner, callee), argument, type.className, origin)
                    }
                }
            }
        }
        return ClassFlows(flows.distinct(), parameters)
    }

    private fun AbstractInsnNode.desc(): String = when (this) {
        is MethodInsnNode -> desc
        is InvokeDynamicInsnNode -> desc
        else -> "()V"
    }

    /**
     * Whether a flow is worth keeping: a parameter passed on, always; otherwise only into an id-like type, and a
     * constant only into a string (numbers are mostly the masks of Kotlin's default-argument stubs: 175 000 in R059).
     */
    private fun keep(type: String, origin: Origin): Boolean = when {
        origin.kind == Kind.PARAMETER -> true
        type !in KEPT_TYPES -> false
        origin.kind == Kind.CONSTANT -> type == "java.lang.String"
        else -> true
    }

    /** A parameter's name from the local variable table, or `p<i>` without debug information. */
    private fun parameterName(method: MethodNode, i: Int, arguments: Array<Type>): String {
        val slot = (if (method.access and Opcodes.ACC_STATIC != 0) 0 else 1) + arguments.take(i).sumOf { it.size }
        return method.localVariables?.firstOrNull { it.index == slot && it.start == method.instructions.first }?.name
            ?: method.localVariables?.firstOrNull { it.index == slot }?.name ?: "p$i"
    }

    /** The parameter index of local [slot], or -1 when it is a local of the method's own (or `this`). */
    private fun parameterOf(method: MethodNode, slot: Int): Int {
        var at = if (method.access and Opcodes.ACC_STATIC != 0) 0 else 1
        for ((i, type) in Type.getArgumentTypes(method.desc).withIndex()) {
            if (at == slot) return i
            at += type.size
        }
        return -1
    }

    private fun origins(value: SourceValue, frames: Array<Frame<SourceValue>?>, method: MethodNode, depth: Int): Set<Origin> {
        if (depth > 6) return setOf(Origin(Kind.OTHER))
        return value.insns.flatMapTo(LinkedHashSet()) { insn -> origin(insn, frames, method, depth) }
    }

    private fun origin(insn: AbstractInsnNode, frames: Array<Frame<SourceValue>?>, method: MethodNode, depth: Int): Set<Origin> {
        val frame = frames[method.instructions.indexOf(insn)] ?: return setOf(Origin(Kind.OTHER))
        fun top() = frame.getStack(frame.stackSize - 1)
        return when {
            insn is VarInsnNode && insn.opcode in Opcodes.ILOAD..Opcodes.ALOAD -> {
                val local = frame.getLocal(insn.`var`)
                val stores = local.insns.filterIsInstance<VarInsnNode>()
                if (stores.isEmpty()) {
                    val index = parameterOf(method, insn.`var`)
                    setOf(if (index >= 0) Origin(Kind.PARAMETER, index = index) else Origin(Kind.OTHER, name = "this"))
                } else stores.flatMapTo(LinkedHashSet()) { store ->
                    val at = frames[method.instructions.indexOf(store)] ?: return@flatMapTo setOf(Origin(Kind.OTHER))
                    origins(at.getStack(at.stackSize - 1), frames, method, depth + 1)
                }
            }
            insn is TypeInsnNode && insn.opcode == Opcodes.CHECKCAST -> origins(top(), frames, method, depth + 1)
            insn is TypeInsnNode && insn.opcode == Opcodes.NEW -> setOf(Origin(Kind.NEW, BytecodeReader.topLevel(insn.desc)))
            insn is MethodInsnNode -> setOf(Origin(Kind.CALL, BytecodeReader.topLevel(insn.owner), BytecodeReader.memberOf(insn.owner, insn.name)))
            insn is InvokeDynamicInsnNode -> setOf(Origin(Kind.CALL, "invokedynamic", insn.name))
            insn is FieldInsnNode -> setOf(Origin(Kind.FIELD, BytecodeReader.topLevel(insn.owner), insn.name))
            insn is LdcInsnNode -> setOf(Origin(Kind.CONSTANT, name = insn.cst.toString().take(40).replace(UNSAFE, " ")))
            insn.opcode in Opcodes.ACONST_NULL..Opcodes.SIPUSH -> setOf(Origin(Kind.CONSTANT))
            insn.opcode == Opcodes.DUP -> origins(top(), frames, method, depth + 1)
            insn.opcode == Opcodes.AALOAD -> setOf(Origin(Kind.OTHER, name = "an array element"))
            insn.opcode == Opcodes.ARRAYLENGTH -> setOf(Origin(Kind.OTHER, name = "an array's length"))
            insn.opcode in Opcodes.IADD..Opcodes.I2S || insn.opcode in Opcodes.LCMP..Opcodes.DCMPG -> setOf(Origin(Kind.OTHER, name = "a computed number"))
            else -> setOf(Origin(Kind.OTHER, name = "op${insn.opcode}"))
        }
    }

    /**
     * The terminal origins of [toClass]'s [toMember] argument [argument], parameters followed into their callers' arguments
     * (at most [maxDepth] calls up). A parameter no caller in the build passes stays a parameter: an entry's input.
     */
    fun resolve(flows: List<Flow>, maxDepth: Int = 6): (toClass: String, toMember: String, argument: Int) -> Map<Origin, Int> {
        val into = flows.groupBy { Triple(it.toClass, it.toMember, it.argument) }
        val memo = HashMap<Triple<String, String, Int>, Map<Origin, Int>>()
        fun walk(key: Triple<String, String, Int>, depth: Int, seen: Set<Triple<String, String, Int>>): Map<Origin, Int> {
            memo[key]?.let { return it }
            val result = HashMap<Origin, Int>()
            for (flow in into[key].orEmpty()) {
                val origin = flow.origin
                val up = Triple(flow.fromClass, flow.fromMember, origin.index)
                if (origin.kind == Kind.PARAMETER && depth < maxDepth && up !in seen && into.containsKey(up)) {
                    walk(up, depth + 1, seen + key).forEach { (o, n) -> result.merge(o, n, Int::plus) }
                } else {
                    val terminal = if (origin.kind == Kind.PARAMETER) origin.copy(owner = flow.fromClass, name = flow.fromMember) else origin
                    result.merge(terminal, 1, Int::plus)
                }
            }
            if (depth == 0) memo[key] = result
            return result
        }
        return { cls, member, argument -> walk(Triple(cls, member, argument), 0, emptySet()) }
    }

    /** Names that hold an identity or a code (F9). */
    private val ID_NAME = Regex("""(Id|Code|Number|No|Key)$""")

    /** How an origin reads in the report. */
    fun describe(origin: Origin): String {
        val owner = origin.owner.substringAfterLast('.')
        val name = origin.name.substringBefore('(')
        return when (origin.kind) {
            Kind.CALL -> when {
                origin.owner == "java.util.UUID" && name == "toString" -> "a UUID as text"
                origin.owner == "invokedynamic" -> "a concatenation"
                origin.owner.startsWith("java.util.") && name in ELEMENT_ACCESS -> "an element of a collection"
                else -> "`$owner.$name`"
            }
            Kind.FIELD -> if (COROUTINE_SPILL.matches(name)) "a suspended function's saved local" else "field `$owner.$name`"
            Kind.CONSTANT -> if (name.isEmpty()) "a constant" else "constant \"$name\""
            Kind.PARAMETER -> "input of `$owner.$name`"
            Kind.NEW -> "a new `$owner`"
            Kind.OTHER -> name.ifEmpty { "other" }
        }
    }

    private val ELEMENT_ACCESS = setOf("next", "get", "getKey", "getValue", "first", "last", "getOrNull", "firstOrNull", "single")
    private val COROUTINE_SPILL = Regex("""[LIJZ]\$\d+""")

    /** Per string parameter name like an id: its origins' descriptions with counts, and how many methods declare it. */
    data class Origins(val byName: Map<String, Map<String, Int>>, val methods: Map<String, Int>)

    fun originsByName(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): Origins {
        val flows = bytecode.values.flatMap { it.flows }
        if (flows.isEmpty()) return Origins(emptyMap(), emptyMap())
        val parameters = bytecode.values.flatMap { it.parameters.entries }.associate { it.key to it.value }
        val origins = resolve(flows)
        val byName = HashMap<String, HashMap<String, Int>>()
        val methodsOf = HashMap<String, Int>()
        for ((key, params) in parameters) {
            val cls = key.substringBefore('#')
            if (cls in exclude) continue
            val member = key.substringAfter('#')
            for ((i, param) in params.withIndex()) {
                // A lambda's captured value is named `$name`: the same name.
                val (name, type) = param.split(':', limit = 2).let { it[0].removePrefix("$") to it[1] }
                if (type != "java.lang.String" || !ID_NAME.containsMatchIn(name)) continue
                val found = origins(cls, member, i)
                if (found.isEmpty()) continue
                methodsOf.merge(name, 1, Int::plus)
                val counts = byName.getOrPut(name) { HashMap() }
                found.forEach { (o, n) -> counts.merge(describe(o), n, Int::plus) }
            }
        }
        return Origins(byName, methodsOf)
    }

    /**
     * The report section: for each string parameter named like an id or a code, what its values come from, across all
     * methods declaring it. A name whose origins mix a UUID's text with codes read elsewhere is several concepts (F9 d).
     */
    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 30): String =
        section(originsByName(bytecode, exclude), limit)

    fun section(origins: Origins, limit: Int = 30): String = buildString {
        val byName = origins.byName
        val methodsOf = origins.methods
        if (byName.isEmpty()) return ""
        appendLine("## What string ids hold")
        appendLine()
        appendLine(
            "String parameters named like an id or a code, and where their values come from, followed back through the " +
                "callers (F10). One name with origins of different kinds (a UUID's text, a code read from a row, a request's " +
                "input) is several concepts: give each its own type before merging aliases (F9; " +
                "[Replace Primitive with Object](https://refactoring.com/catalog/replacePrimitiveWithObject.html)).",
        )
        appendLine()
        appendLine("| Parameter | Methods | Origins (most frequent first) |")
        appendLine("| --- | ---: | --- |")
        for ((name, counts) in byName.entries.sortedByDescending { methodsOf.getValue(it.key) }.take(limit)) {
            val top = counts.entries.sortedByDescending { it.value }.take(6).joinToString { "${it.key} ×${it.value}" }
            appendLine("| `$name` | ${methodsOf.getValue(name)} | $top |")
        }
        appendLine()
    }
}
