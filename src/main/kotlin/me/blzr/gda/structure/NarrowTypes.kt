package me.blzr.gda.structure

/**
 * Depending on an interface instead of a class (Q65, the owner): a class referring to a concrete class whose members
 * it uses are all declared by one of that class's interfaces (Kotlin's hierarchies of small interfaces, its stand-in
 * for sum types) could take the interface instead, a small change. When every reference of one module to another
 * can be narrowed so, to interfaces outside that module, the module dependency goes: a cascade. A sub-interface
 * narrows to an ancestor the same way.
 */
object NarrowTypes {
    /** [user] could refer to [iface] instead of [concrete]: it uses [used] only. */
    data class Narrowing(val user: String, val concrete: String, val iface: String, val used: Set<String>)

    /** The dependency of [from] on [to] goes once these narrowings are made. */
    data class Removal(val from: String, val to: String, val narrowings: List<Narrowing>)

    fun find(bytecode: Map<String, Bytecode>): List<Narrowing> {
        val members = bytecode.values.flatMap { it.members.entries }.associate { it.key to it.value }
        val interfaces = members.keys
        val build = bytecode.values.flatMapTo(HashSet()) { it.classes }
        val references = bytecode.values.flatMap { it.references }.filter { !it.generated }
        val supers = references.filter { it.kind == ReferenceKind.INHERIT && it.fromClass != it.toClass }
            .groupBy({ it.fromClass }, { it.toClass }).mapValues { it.value.toSet() }
        fun ancestors(cls: String): Set<String> {
            val seen = HashSet<String>()
            val queue = ArrayDeque(supers[cls].orEmpty())
            while (queue.isNotEmpty()) { val next = queue.removeFirst(); if (seen.add(next)) queue += supers[next].orEmpty() }
            return seen
        }
        // The referenced type may be an interface too: a sub-interface narrows to the ancestor declaring what is used
        // (a writing API used only to read, D107).
        return references.filter { it.kind != ReferenceKind.INHERIT && it.fromClass != it.toClass && it.toClass in build }
            .groupBy({ it.fromClass to it.toClass }, { it.toMember })
            .mapNotNull { (pair, names) ->
                val (user, concrete) = pair
                val used = names.filter { it.isNotEmpty() }.toSet()
                // Creating it, or reaching its companion, needs the class itself.
                if (used.isEmpty() || "<init>" in used || used.any { it.startsWith("Companion") }) return@mapNotNull null
                val iface = ancestors(concrete).filter { it in interfaces && members.getValue(it).containsAll(used) }
                    .minByOrNull { members.getValue(it).size } ?: return@mapNotNull null
                Narrowing(user, concrete, iface, used)
            }
    }

    /**
     * The module dependencies that go when every reference of one module to another is narrowed to an interface outside
     * the other: [moduleOf] a class's module.
     */
    fun removals(bytecode: Map<String, Bytecode>, narrowings: List<Narrowing>, moduleOf: (String) -> String?): List<Removal> {
        val byPair = narrowings.associateBy { it.user to it.concrete }
        val pairs = bytecode.values.flatMap { it.references }
            .filter { !it.generated && it.fromClass != it.toClass }
            .mapNotNull { r -> val from = moduleOf(r.fromClass); val to = moduleOf(r.toClass); if (from == null || to == null || from == to) null else Triple(from, to, r.fromClass to r.toClass) }
            .groupBy({ it.first to it.second }, { it.third }).mapValues { it.value.toSet() }
        return pairs.mapNotNull { (modules, classPairs) ->
            val narrowed = classPairs.map { byPair[it] }
            if (narrowed.any { it == null || moduleOf(it.iface) == modules.second }) null
            else Removal(modules.first, modules.second, narrowed.filterNotNull())
        }.sortedBy { it.narrowings.size }
    }

    fun section(narrowings: List<Narrowing>, removals: List<Removal>, limit: Int = 25): String = buildString {
        if (narrowings.isEmpty()) return ""
        appendLine("## Depend on an interface")
        appendLine()
        appendLine(
            "Classes referring to a class (or a sub-interface) whose members they use are all declared by one of its interfaces (Q65): " +
                "take the interface instead. ${narrowings.size} such references; ${removals.size} module dependencies go when " +
                "all of one module's references to another are narrowed so (fewest changes first).",
        )
        appendLine()
        if (removals.isNotEmpty()) {
            appendLine("| Dependency that goes | Changes | Narrowings |")
            appendLine("| --- | ---: | --- |")
            for (r in removals.take(limit)) {
                appendLine("| ${r.from} → ${r.to} | ${r.narrowings.size} | ${r.narrowings.take(4).joinToString { "`${it.user.substringAfterLast('.')}`: `${it.concrete.substringAfterLast('.')}` → `${it.iface.substringAfterLast('.')}`" }} |")
            }
            appendLine()
        }
        appendLine("| User | Refers to | Interface | Members used |")
        appendLine("| --- | --- | --- | --- |")
        for (n in narrowings.sortedBy { it.used.size }.take(limit)) {
            appendLine("| `${n.user.substringAfterLast('.')}` | `${n.concrete.substringAfterLast('.')}` | `${n.iface.substringAfterLast('.')}` | ${n.used.sorted().joinToString()} |")
        }
        appendLine()
    }
}
