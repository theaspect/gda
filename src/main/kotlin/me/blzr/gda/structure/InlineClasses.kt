package me.blzr.gda.structure

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LineNumberNode

/**
 * Classes to inline (F3, [Inline Class](https://refactoring.com/catalog/inlineClass.html)): a small class with one
 * user, no supertype and no interface, folded into that user. Each one inlined is one atom fewer; when the user sits in
 * another module, a cross-module reference goes too, and maybe the module dependency.
 *
 * Small: [MAX_INSTRUCTIONS] instructions or fewer over its own methods (synthetic ones aside), so a Kotlin data class,
 * with its generated `equals`, `hashCode`, `copy` and `toString`, is rarely small. Entry points, enums, interfaces,
 * abstract classes, annotations and Kotlin objects' companions are left out; a class nested in another is part of it
 * already.
 */
object InlineClasses {
    /** [cls]'s size: [methods] own methods, [instructions] in them; [extends]: a supertype or an interface other than `Object`. */
    data class Size(val cls: String, val methods: Int, val instructions: Int, val extends: Boolean)

    /** A class to inline into its one [user]. */
    data class Candidate(val size: Size, val user: String)

    const val MAX_INSTRUCTIONS = 40

    /**
     * Annotations that make a small class a type of its own on purpose: a value class (its point is the type, F9), or a
     * class serialized, persisted or introspected by a framework (a DTO can't be folded into its user).
     */
    private val KEPT = listOf(
        "kotlin.jvm.JvmInline", "io.micronaut.core.annotation.Introspected", "io.micronaut.serde.annotation.Serdeable",
        "kotlinx.serialization.Serializable", "jakarta.persistence.", "javax.persistence.", "io.micronaut.data.annotation.",
        "com.fasterxml.jackson.", "io.micronaut.context.annotation.ConfigurationProperties",
    )

    fun read(node: ClassNode): Size? {
        if (node.access and (Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT or Opcodes.ACC_ENUM or Opcodes.ACC_ANNOTATION or Opcodes.ACC_SYNTHETIC) != 0) return null
        if (node.name.contains('$') || BytecodeReader.isGenerated(node.name)) return null
        val own = node.methods.filter { it.access and (Opcodes.ACC_SYNTHETIC or Opcodes.ACC_BRIDGE) == 0 }
        val instructions = own.sumOf { m -> m.instructions.count { it !is LabelNode && it !is LineNumberNode && it !is FrameNode } }
        val extends = node.superName != "java/lang/Object" || node.interfaces.any { !it.startsWith("java/io/Serializable") }
        return Size(BytecodeReader.topLevel(node.name), own.count { !it.name.startsWith("<") }, instructions, extends)
    }

    /** Small classes with no supertype and exactly one user class (references between classes, the class itself aside). */
    fun find(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Candidate> {
        val usersOf = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) if (r.fromClass != r.toClass) usersOf.getOrPut(r.toClass) { HashSet() } += r.fromClass
        val kept = bytecode.values.flatMap { read -> read.annotations.filterValues { names -> names.any { n -> KEPT.any { n.startsWith(it) } } }.keys }.toSet()
        return bytecode.values.flatMap { it.sizes }.mapNotNull { size ->
            if (size.extends || size.instructions > MAX_INSTRUCTIONS || size.cls in exclude || size.cls in kept) return@mapNotNull null
            val user = usersOf[size.cls]?.singleOrNull() ?: return@mapNotNull null
            Candidate(size, user)
        }
    }

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 30): String = buildString {
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        // Across modules first: inlining those removes a cross-module reference.
        val found = find(bytecode, exclude).sortedWith(
            compareByDescending<Candidate> { moduleOf[it.size.cls] != moduleOf[it.user] }.thenBy { it.size.instructions }.thenBy { it.size.cls },
        )
        if (found.isEmpty()) return ""
        val across = found.count { moduleOf[it.size.cls] != moduleOf[it.user] }
        appendLine("## Classes to inline")
        appendLine()
        appendLine(
            "Small classes ($MAX_INSTRUCTIONS instructions or fewer) with no supertype and one user class (F3, " +
                "[Inline Class](https://refactoring.com/catalog/inlineClass.html)): ${found.size}, $across of them used from " +
                "another module. Folding one into its user removes a class, and a cross-module reference when the two " +
                "modules differ. Keep a class that names a concept the user shouldn't hold (a value type, a seam for tests); " +
                "users from tests aren't counted.",
        )
        appendLine()
        appendLine("| Class | Module | Methods | Instructions | Its one user | User's module |")
        appendLine("| --- | --- | --- | --- | --- | --- |")
        for (c in found.take(limit)) {
            val module = moduleOf[c.size.cls] ?: "?"
            val userModule = moduleOf[c.user] ?: "?"
            appendLine("| `${c.size.cls.substringAfterLast('.')}` | $module | ${c.size.methods} | ${c.size.instructions} | `${c.user.substringAfterLast('.')}` | ${if (userModule == module) "same" else userModule} |")
        }
        if (found.size > limit) appendLine("| ${found.size - limit} more | | | | | |")
        appendLine()
    }
}
