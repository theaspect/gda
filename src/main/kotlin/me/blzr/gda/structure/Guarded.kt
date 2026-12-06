package me.blzr.gda.structure

/**
 * Types carrying a guarded capability (D107): a split made for security, such as a read API beside a writing API
 * that extends it, each obtained apart, so that code which only reads cannot write. gda never splits such a type, and
 * it reports who holds one and who could hold its unguarded ancestor instead (least privilege).
 *
 * A pattern is a glob (`*` any characters); one without a dot matches the simple name (a nested class's own name),
 * one with a dot the full name.
 */
class Guarded(patterns: List<String>) {
    private val matchers = patterns.filter { it.isNotBlank() }.map { p ->
        Regex(p.trim().split('*').joinToString(".*") { Regex.escape(it) }) to ('.' in p)
    }

    val isEmpty: Boolean get() = matchers.isEmpty()

    fun of(cls: String): Boolean {
        val simple = cls.substringAfterLast('.').substringAfterLast('$')
        return matchers.any { (regex, full) -> regex.matches(if (full) cls else simple) }
    }

    /** The classes referring to a guarded type, by module: the guarded types themselves and their subtypes aside. */
    fun holders(bytecode: Map<String, Bytecode>): Map<String, Map<String, Set<String>>> {
        if (isEmpty) return emptyMap()
        val subtypes = bytecode.values.flatMap { it.references }.filter { it.kind == ReferenceKind.INHERIT && of(it.toClass) }
            .mapTo(HashSet()) { it.fromClass }
        return bytecode.mapValues { (_, read) ->
            read.references.filter { it.kind != ReferenceKind.INHERIT && !it.generated && of(it.toClass) && !of(it.fromClass) && it.fromClass !in subtypes && it.fromClass != it.toClass }
                .groupBy({ it.fromClass.substringBefore('$') }, { it.toClass }).mapValues { it.value.toSortedSet() }
        }.filterValues { it.isNotEmpty() }
    }

    fun section(bytecode: Map<String, Bytecode>, narrowings: List<NarrowTypes.Narrowing>): String = buildString {
        val holders = holders(bytecode)
        if (holders.isEmpty()) return ""
        appendLine("## Guarded capabilities")
        appendLine()
        appendLine("Types split apart for security (`guarded`, D107): who holds one, by module. gda never splits them.")
        appendLine()
        val privilege = narrowings.filter { of(it.concrete) && !of(it.iface) }
        if (privilege.isNotEmpty()) {
            appendLine("Least privilege: these hold a guarded type but use only members of an unguarded ancestor; take that instead.")
            appendLine()
            appendLine("| User | Holds | Could hold | Members used |")
            appendLine("| --- | --- | --- | --- |")
            for (n in privilege.sortedBy { it.user }) {
                appendLine("| `${n.user.substringAfterLast('.')}` | `${n.concrete.substringAfterLast('.')}` | `${n.iface.substringAfterLast('.')}` | ${n.used.sorted().joinToString()} |")
            }
            appendLine()
        }
        appendLine("| Module | Classes holding one | Guarded types |")
        appendLine("| --- | ---: | --- |")
        for ((module, users) in holders.entries.sortedByDescending { it.value.size }) {
            val types = users.values.flatten().toSortedSet().joinToString { "`${it.substringAfterLast('.')}`" }
            appendLine("| $module | ${users.size} | $types |")
        }
        appendLine()
    }
}
