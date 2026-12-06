package me.blzr.gda.structure

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode

/**
 * Middle men (F2, [Remove Middle Man](https://refactoring.com/catalog/removeMiddleMan.html)): classes whose methods
 * mostly forward to one other class, passing their parameters straight on and returning its result. Their users could
 * call the delegate themselves; when the middle man sits in another module than the delegate, removing it can drop a
 * module dependency from the users' side, or add one.
 *
 * A forwarding method, in bytecode: an optional field load of `this`, the method's parameters loaded (casts allowed),
 * one call, a return. Kotlin's parameter null checks are skipped. Getters and setters of the class's own fields are
 * not counted either way; constructors, static initializers, synthetic and bridge methods neither.
 */
object MiddleMen {
    /** [cls] (top-level, dotted) has [methods] counted methods, [forwarding] of them forwarding to each delegate class. */
    data class Shape(val cls: String, val methods: Int, val forwarding: Map<String, Int>, val implements: Boolean)

    /** A middle man: [shape] forwards [share] of its methods to [delegate]. */
    data class MiddleMan(val shape: Shape, val delegate: String) {
        val forwarded get() = shape.forwarding.getValue(delegate)
        val share get() = forwarded.toDouble() / shape.methods
    }

    const val MIN_FORWARDING = 3
    const val MIN_SHARE = 0.75

    private val SKIPPED_OWNERS = setOf("kotlin/jvm/internal/Intrinsics")

    fun read(node: ClassNode): Shape? {
        if (node.access and (Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT or Opcodes.ACC_ENUM or Opcodes.ACC_ANNOTATION) != 0) return null
        if (node.name.contains('$') || BytecodeReader.isGenerated(node.name)) return null
        // Kotlin's class delegation (`: Api by impl`) forwards on purpose: an adapter, not a middle man.
        if (node.fields.any { it.name.startsWith("\$\$delegate_") }) return null
        var methods = 0
        val forwarding = HashMap<String, Int>()
        for (method in node.methods) {
            if (method.name.startsWith("<") || method.access and (Opcodes.ACC_SYNTHETIC or Opcodes.ACC_BRIDGE) != 0) continue
            if (method.access and Opcodes.ACC_PUBLIC == 0) continue
            val insns = method.instructions.toArray().filter { it !is LabelNode && it !is LineNumberNode && it !is FrameNode }
                .let(::withoutNullChecks)
            if (isAccessor(insns, node.name)) continue
            methods++
            forwardsTo(insns, method, node.name)?.let { forwarding.merge(BytecodeReader.topLevel(it), 1, Int::plus) }
        }
        forwarding.remove(BytecodeReader.topLevel(node.name))
        if (forwarding.isEmpty()) return null
        val implements = node.interfaces.any { !it.startsWith("kotlin/") && !it.startsWith("java/io/Serializable") }
        return Shape(BytecodeReader.topLevel(node.name), methods, forwarding, implements)
    }

    /** Drops `LDC name; INVOKESTATIC Intrinsics.check…(…)` pairs and their parameter loads. */
    private fun withoutNullChecks(insns: List<AbstractInsnNode>): List<AbstractInsnNode> {
        val out = mutableListOf<AbstractInsnNode>()
        var i = 0
        while (i < insns.size) {
            val a = insns[i]
            val b = insns.getOrNull(i + 1)
            val c = insns.getOrNull(i + 2)
            // `ALOAD p; LDC; check` on a parameter, `DUP; LDC; check` on a call's result.
            if ((a is VarInsnNode || a.opcode == Opcodes.DUP) && b is LdcInsnNode && c is MethodInsnNode && c.owner in SKIPPED_OWNERS) { i += 3; continue }
            if (a is MethodInsnNode && a.owner in SKIPPED_OWNERS) { i++; continue }
            out += a
            i++
        }
        return out
    }

    /** `return this.field` or `this.field = p; return`. */
    private fun isAccessor(insns: List<AbstractInsnNode>, owner: String): Boolean {
        val ops = insns.map { it.opcode }
        val getter = ops.size == 3 && ops[0] == Opcodes.ALOAD && (insns[1] as? FieldInsnNode)?.let { it.opcode == Opcodes.GETFIELD && it.owner == owner } == true && ops[2] in Opcodes.IRETURN..Opcodes.ARETURN
        val setter = ops.size == 4 && ops[0] == Opcodes.ALOAD && ops[1] in Opcodes.ILOAD..Opcodes.ALOAD && (insns[2] as? FieldInsnNode)?.let { it.opcode == Opcodes.PUTFIELD && it.owner == owner } == true && ops[3] == Opcodes.RETURN
        return getter || setter
    }

    /** The class a forwarding method calls, or null when the method does anything else. */
    private fun forwardsTo(insns: List<AbstractInsnNode>, method: MethodNode, owner: String): String? {
        var i = 0
        val static = method.access and Opcodes.ACC_STATIC != 0
        // The receiver: `this.field`, a static field, or nothing (a static call).
        if (!static && insns.getOrNull(0)?.let { it is VarInsnNode && it.`var` == 0 } == true &&
            insns.getOrNull(1)?.let { it is FieldInsnNode && it.opcode == Opcodes.GETFIELD && it.owner == owner } == true) i = 2
        else if (insns.getOrNull(0)?.let { it is FieldInsnNode && it.opcode == Opcodes.GETSTATIC } == true) i = 1
        val firstParameter = if (static) 0 else 1
        while (i < insns.size) {
            val insn = insns[i]
            if (insn is VarInsnNode && insn.opcode in Opcodes.ILOAD..Opcodes.ALOAD && insn.`var` >= firstParameter) { i++; continue }
            if (insn is TypeInsnNode && insn.opcode == Opcodes.CHECKCAST) { i++; continue }
            break
        }
        val call = insns.getOrNull(i) as? MethodInsnNode ?: return null
        if (call.owner.startsWith("[") || call.owner.startsWith("java/") || call.owner.startsWith("kotlin/")) return null
        val rest = insns.drop(i + 1).filterNot { it is TypeInsnNode && it.opcode == Opcodes.CHECKCAST }
        if (rest.size != 1 || rest[0].opcode !in Opcodes.IRETURN..Opcodes.RETURN) return null
        return call.owner
    }

    /** The middle men among [shapes]: one delegate taking [MIN_SHARE] of the methods, [MIN_FORWARDING] at least. */
    fun find(shapes: List<Shape>, exclude: Set<String> = emptySet()): List<MiddleMan> = shapes.mapNotNull { shape ->
        if (shape.cls in exclude) return@mapNotNull null
        val (delegate, count) = shape.forwarding.maxBy { it.value }
        if (count < MIN_FORWARDING || count.toDouble() / shape.methods < MIN_SHARE) return@mapNotNull null
        MiddleMan(shape, delegate)
    }.sortedWith(compareByDescending<MiddleMan> { it.forwarded }.thenBy { it.shape.cls })

    /**
     * The report section. [dependsOn]: each module's project dependencies, to tell whether a user's module already
     * reaches the delegate's (removing the middle man is then free) or would need a new dependency.
     */
    fun section(bytecode: Map<String, Bytecode>, dependsOn: Map<String, Set<String>>, exclude: Set<String> = emptySet(), limit: Int = 25): String = buildString {
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        // A wrapper of a library confines it on purpose (R061: an extension file over a framework's repository): only
        // delegates of the target's own count.
        val found = find(bytecode.values.flatMap { it.middleMen }, exclude).filter { it.delegate in moduleOf }
        if (found.isEmpty()) return ""
        val usersOf = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) if (r.fromClass != r.toClass) usersOf.getOrPut(r.toClass) { HashSet() } += r.fromClass
        // Direct dependencies only: an `implementation` dependency's own dependencies don't compile into its users.
        fun reaches(from: String, to: String) = from == to || to in dependsOn[from].orEmpty()
        appendLine("## Middle men")
        appendLine()
        appendLine(
            "Classes whose methods mostly forward to one other class, passing their parameters straight on (F2, " +
                "[Remove Middle Man](https://refactoring.com/catalog/removeMiddleMan.html)). Their users could call the " +
                "delegate. *Users' modules*: those depending on the delegate's module directly already (free to switch) and those that " +
                "would need a new dependency. A middle man implementing an interface may be a deliberate adapter or facade " +
                "(a boundary, a narrowing, a test seam): check before removing it.",
        )
        appendLine()
        appendLine("| Middle man | Module | Delegate | Module | Forwards | Users | Users' modules: reach / would need |")
        appendLine("| --- | --- | --- | --- | --- | --- | --- |")
        for (m in found.take(limit)) {
            val module = moduleOf[m.shape.cls] ?: "?"
            val delegateModule = moduleOf.getValue(m.delegate)
            val users = usersOf[m.shape.cls].orEmpty() - m.shape.cls
            val userModules = users.mapNotNull { moduleOf[it] }.toSortedSet()
            val (reach, need) = userModules.partition { reaches(it, delegateModule) }
            val name = "`${m.shape.cls.substringAfterLast('.')}`" + if (m.shape.implements) " (implements an interface)" else ""
            appendLine(
                "| $name | $module | `${m.delegate.substringAfterLast('.')}` | $delegateModule | ${m.forwarded} of ${m.shape.methods} | " +
                    "${users.size} | ${reach.size} / ${if (need.isEmpty()) "0" else need.joinToString()} |",
            )
        }
        if (found.size > limit) appendLine("| ${found.size - limit} more | | | | | | |")
        appendLine()
    }
}
