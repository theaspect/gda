package me.blzr.gda.structure

import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode
import java.security.MessageDigest

/**
 * The rest of Fowler's catalogue (F6), each where bytecode can see it:
 *
 * - **Data clumps** ([Introduce Parameter Object](https://refactoring.com/catalog/introduceParameterObject.html)): the
 *   same three parameters (name and type) in the signatures of many classes, from the parameters value flow reads.
 * - **Message chains** ([Hide Delegate](https://refactoring.com/catalog/hideDelegate.html)): three getters or more in a
 *   row, each called on the previous one's result.
 * - **Duplicated methods** ([Pull Up Method](https://refactoring.com/catalog/pullUpMethod.html)): the same body in
 *   classes sharing a supertype; elsewhere, [Extract Function](https://refactoring.com/catalog/extractFunction.html)
 *   into one place both reach.
 * - **Speculative generality** ([Collapse Hierarchy](https://refactoring.com/catalog/collapseHierarchy.html)): an
 *   interface or abstract class of the target with one implementation, used by nothing else than its implementation's
 *   users.
 * - Refused bequest is the *Extension points* section's wide contracts (stubbed methods).
 */
object Catalogue {
    /** [cls]'s getter chains (`A.getB > B.getC > C.getD` → count) and its method bodies' hashes (`member` → hash). */
    data class Read(val cls: String, val chains: Map<String, Int>, val bodies: Map<String, String>)

    /** Bodies shorter than this are too common to be a duplicate worth naming (getters, delegations). */
    const val MIN_BODY = 15

    fun read(node: ClassNode): Read? {
        if (BytecodeReader.isGenerated(node.name) || "\$Intercepted" in node.name) return null
        val chains = HashMap<String, Int>()
        val bodies = HashMap<String, String>()
        for (method in node.methods) {
            if (method.access and (Opcodes.ACC_SYNTHETIC or Opcodes.ACC_BRIDGE) != 0) continue
            val insns = method.instructions.toArray().filter { it !is LabelNode && it !is LineNumberNode && it !is FrameNode }
            chains(insns).forEach { chains.merge(it, 1, Int::plus) }
            // Lambda bodies and the classes inline functions copy in (`sortedBy`'s comparator) are the compiler's copies (R066).
            if (insns.size >= MIN_BODY && !method.name.startsWith("<") && !node.name.contains("inlined") && '$' !in method.name && !node.name.contains("\$sam\$")) bodies[BytecodeReader.memberOf(node.name, method.name) + method.desc] = hash(insns)
        }
        if (chains.isEmpty() && bodies.isEmpty()) return null
        return Read(BytecodeReader.topLevel(node.name), chains, bodies)
    }

    private fun isGetter(insn: AbstractInsnNode) =
        insn is MethodInsnNode && insn.opcode != Opcodes.INVOKESTATIC && insn.desc.startsWith("()L") &&
            (insn.name.startsWith("get") || insn.name.startsWith("is")) && !insn.owner.startsWith("java/") && !insn.owner.startsWith("kotlin/")

    /** Runs of getters, each on the previous result's type, three or more long. */
    private fun chains(insns: List<AbstractInsnNode>): List<String> {
        val out = mutableListOf<String>()
        var run = mutableListOf<MethodInsnNode>()
        fun flush() {
            if (run.size >= 3) out += run.joinToString(" > ") { "${it.owner.substringAfterLast('/').substringAfterLast('$')}.${it.name}" }
            run = mutableListOf()
        }
        for (insn in insns) {
            // Kotlin's null checks and safe calls between the calls (`DUP; IFNULL`, a cast) don't break a chain (R066).
            if (insn.opcode in setOf(Opcodes.DUP, Opcodes.CHECKCAST, Opcodes.IFNULL, Opcodes.IFNONNULL)) continue
            if (isGetter(insn)) {
                insn as MethodInsnNode
                val previous = run.lastOrNull()
                if (previous != null && Type.getReturnType(previous.desc).internalName != insn.owner) flush()
                run += insn
                continue
            }
            flush()
        }
        flush()
        return out
    }

    /** A body's fingerprint: opcodes and operands, local slots and labels aside so a renamed variable doesn't hide a copy. */
    private fun hash(insns: List<AbstractInsnNode>): String {
        val text = insns.joinToString(";") { i ->
            when (i) {
                is MethodInsnNode -> "${i.opcode} ${i.owner}.${i.name}${i.desc}"
                is FieldInsnNode -> "${i.opcode} ${i.owner}.${i.name}"
                is TypeInsnNode -> "${i.opcode} ${i.desc}"
                is LdcInsnNode -> "${i.opcode} ${i.cst}"
                is IntInsnNode -> "${i.opcode} ${i.operand}"
                is VarInsnNode -> "${i.opcode}"
                is IincInsnNode -> "${i.opcode}"
                else -> "${i.opcode}"
            }
        }
        return MessageDigest.getInstance("MD5").digest(text.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }

    /** A clump: parameters met together in [methods] methods of [classes] classes. */
    data class Clump(val parameters: List<String>, val classes: Set<String>, val methods: Int, val example: String)

    const val MIN_CLUMP_CLASSES = 4

    fun clumps(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Clump> {
        val found = HashMap<List<String>, Pair<MutableSet<String>, MutableList<String>>>()
        for (read in bytecode.values) for ((key, params) in read.parameters) {
            val cls = key.substringBefore('#')
            val member = key.substringAfter('#')
            // Generated stubs repeat their method's parameters: defaults (`$default`), lambdas, accessors.
            val name = member.substringBefore('(')
            if (cls in exclude || '$' in name || name == "copy" || params.size < 3) continue
            // An enum's constructor takes its constant's name and ordinal first: the compiler's, not the class's.
            val named = params.filter { !it.startsWith("$") }.map { p -> p.substringBefore(':') + ": " + p.substringAfter(':').substringAfterLast('.') }
                .filter { !it.startsWith("p") || it.substringBefore(':').drop(1).toIntOrNull() == null }
                .filter { !it.endsWith(": Continuation") }.distinct().sorted()
            if (named.size < 3 || named.size > 12) continue
            for (i in named.indices) for (j in i + 1 until named.size) for (k in j + 1 until named.size) {
                val (classes, methods) = found.getOrPut(listOf(named[i], named[j], named[k])) { HashSet<String>() to mutableListOf() }
                classes += cls
                methods += "${cls.substringAfterLast('.')}.${member.substringBefore('(')}"
            }
        }
        // One method implemented by many classes (an abstract method's overrides) repeats its parameters by design: two
        // method names at least (R066: one job framework method in 76 controllers). Triples met in the same methods join.
        return found.filterValues { (classes, methods) -> classes.size >= MIN_CLUMP_CLASSES && methods.map { it.substringAfter('.') }.toSet().size >= 2 }
            .entries.groupBy { it.value.second.toSet() }
            .map { (methods, triples) ->
                Clump(triples.flatMap { it.key }.distinct().sorted(), triples.first().value.first, methods.size, methods.first())
            }
            .sortedWith(compareByDescending<Clump> { it.classes.size }.thenByDescending { it.methods }.thenBy { it.parameters.joinToString() })
    }

    /** A body met in several classes; [common]: a supertype all of them have (pull up), else none. */
    data class Duplicate(val member: String, val classes: List<String>, val common: String?)

    fun duplicates(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Duplicate> {
        val target = bytecode.values.flatMapTo(HashSet()) { it.classes }
        // The target's own supertypes: `Object` and a framework's base say nothing about where to pull up.
        val supertypes = bytecode.values.flatMap { it.references }.filter { it.kind == ReferenceKind.INHERIT && it.fromClass != it.toClass && it.toClass in target }
            .groupBy({ it.fromClass }, { it.toClass }).mapValues { it.value.toSet() }
        val byHash = HashMap<String, MutableList<Pair<String, String>>>()
        for (read in bytecode.values) for (c in read.catalogue) {
            if (c.cls in exclude) continue
            for ((member, hash) in c.bodies) byHash.getOrPut(hash) { mutableListOf() } += c.cls to member
        }
        return byHash.values.filter { places -> places.map { it.first }.toSet().size >= 2 }.map { places ->
            val classes = places.map { it.first }.distinct().sorted()
            val common = classes.map { supertypes[it].orEmpty() }.reduce { a, b -> a intersect b }.minOrNull()
            Duplicate(places.first().second.substringBefore('('), classes, common)
        }.sortedWith(compareByDescending<Duplicate> { it.common != null }.thenByDescending { it.classes.size }.thenBy { it.member })
    }

    /** An abstraction with one implementation: [abstraction], [implementation], and whether anything else refers to it. */
    data class Single(val abstraction: String, val implementation: String, val users: Int)

    fun singles(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Single> {
        val abstract = bytecode.values.flatMap { read -> read.shapes.filterValues { "interface" in it || "abstract" in it }.keys }.toSet()
        val references = bytecode.values.flatMap { it.references }
        val implementations = references.filter { it.kind == ReferenceKind.INHERIT && it.toClass in abstract && it.fromClass != it.toClass }
            .groupBy({ it.toClass }, { it.fromClass }).mapValues { it.value.toSet() }
        val usersOf = references.filter { it.kind != ReferenceKind.INHERIT && it.fromClass != it.toClass }.groupBy({ it.toClass }, { it.fromClass })
            .mapValues { it.value.toSet() }
        return implementations.filter { (a, impls) -> impls.size == 1 && a !in exclude }.map { (a, impls) ->
            Single(a, impls.single(), (usersOf[a].orEmpty() - impls.single()).size)
        }.sortedWith(compareBy<Single> { it.users }.thenBy { it.abstraction })
    }

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), keepAbstractions: Set<String> = emptySet(), limit: Int = 15): String = buildString {
        val clumps = clumps(bytecode, exclude)
        val chains = bytecode.values.flatMap { it.catalogue }.filter { it.cls !in exclude }
            .flatMap { c -> c.chains.entries.map { Triple(it.key, c.cls, it.value) } }
            .groupBy { it.first }.map { (chain, of) -> Triple(chain, of.map { it.second }.toSet(), of.sumOf { it.third }) }
            .filter { it.second.size >= 2 }.sortedWith(compareByDescending<Triple<String, Set<String>, Int>> { it.second.size }.thenByDescending { it.third })
        val duplicates = duplicates(bytecode, exclude)
        val singles = singles(bytecode, exclude + keepAbstractions)
        if (clumps.isEmpty() && chains.isEmpty() && duplicates.isEmpty() && singles.isEmpty()) return ""
        appendLine("## More of the catalogue")
        appendLine()
        appendLine("Smells of Fowler's catalogue that bytecode shows (F6), each with its refactoring. Refused bequest is in *Extension points* (contracts whose implementations stub methods).")
        appendLine()
        if (clumps.isNotEmpty()) {
            appendLine("*Data clumps* ([Introduce Parameter Object](https://refactoring.com/catalog/introduceParameterObject.html)): three parameters met together in the methods of many classes.")
            appendLine()
            appendLine("| Parameters | Classes | Methods | Example |")
            appendLine("| --- | ---: | ---: | --- |")
            for (c in clumps.take(limit)) appendLine("| ${c.parameters.joinToString { "`$it`" }} | ${c.classes.size} | ${c.methods} | `${c.example}` |")
            appendLine()
        }
        if (chains.isNotEmpty()) {
            appendLine("*Message chains* ([Hide Delegate](https://refactoring.com/catalog/hideDelegate.html)): getters called each on the previous one's result, in several classes; each class knows the whole path.")
            appendLine()
            appendLine("| Chain | Classes | Times |")
            appendLine("| --- | ---: | ---: |")
            for ((chain, classes, times) in chains.take(limit)) appendLine("| `${chain.replace(" > ", " → ")}` | ${classes.size} | $times |")
            appendLine()
        }
        if (duplicates.isNotEmpty()) {
            appendLine("*Duplicated methods*: the same body (${MIN_BODY} instructions or more) in several classes. With a common supertype, [Pull Up Method](https://refactoring.com/catalog/pullUpMethod.html); without, [Extract Function](https://refactoring.com/catalog/extractFunction.html) into one place both reach.")
            appendLine()
            appendLine("| Method | Classes | Common supertype |")
            appendLine("| --- | --- | --- |")
            for (d in duplicates.take(limit)) {
                appendLine("| `${d.member}` | ${d.classes.take(4).joinToString { "`${it.substringAfterLast('.')}`" }}${if (d.classes.size > 4) ", ${d.classes.size - 4} more" else ""} | ${d.common?.let { "`${it.substringAfterLast('.')}`" } ?: "none"} |")
            }
            if (duplicates.size > limit) appendLine("| ${duplicates.size - limit} more | | |")
            appendLine()
        }
        if (singles.isNotEmpty()) {
            appendLine("*One implementation* ([Collapse Hierarchy](https://refactoring.com/catalog/collapseHierarchy.html)): ${singles.size} interfaces or abstract classes of the target with one implementation, API modules aside; those referred to by no one but their implementation first. A seam for tests or a contract for another service is a reason to keep one.")
            appendLine()
            appendLine("| Abstraction | Implementation | Other users |")
            appendLine("| --- | --- | ---: |")
            for (s in singles.take(limit)) appendLine("| `${s.abstraction.substringAfterLast('.')}` | `${s.implementation.substringAfterLast('.')}` | ${s.users} |")
            if (singles.size > limit) appendLine("| ${singles.size - limit} more | | |")
            appendLine()
        }
    }
}
