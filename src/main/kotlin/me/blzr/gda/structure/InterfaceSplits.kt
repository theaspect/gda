package me.blzr.gda.structure

/**
 * Splitting an interface by its clients (Q64, the interface segregation principle): its methods joined when one
 * client class uses both; groups no client shares become role interfaces, each client depending on its own. The
 * clients are the build's classes referring to the interface's methods (callers over HTTP or reflection are not
 * seen, so an interface with no client in the build is left alone).
 */
object InterfaceSplits {
    fun find(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), minMethods: Int = 2): Map<String, List<Set<String>>> {
        val interfaces = bytecode.values.flatMap { read -> read.shapes.filterValues { "interface" in it }.keys }.toSet() - exclude
        val uses = bytecode.values.flatMap { it.references }
            .filter { it.toClass in interfaces && it.fromClass != it.toClass && it.toMember.isNotEmpty() && !it.toMember.startsWith("Intercepted") && '$' !in it.toMember }
            .groupBy { it.toClass }
        return uses.mapNotNull { (iface, refs) ->
            val clientsOf = refs.groupBy({ it.toMember }, { it.fromClass }).mapValues { it.value.toSet() }
            val methods = clientsOf.keys.toList()
            val parent = methods.associateWith { it }.toMutableMap()
            fun root(m: String): String { var r = m; while (parent[r] != r) r = parent.getValue(r); return r }
            // Two methods one client uses belong to one role.
            for ((_, members) in refs.groupBy({ it.fromClass }, { it.toMember })) {
                members.distinct().zipWithNext().forEach { (a, b) -> val ra = root(a); val rb = root(b); if (ra != rb) parent[ra] = rb }
            }
            val groups = methods.groupBy(::root).values.map { it.toSet() }.filter { it.size >= minMethods }.sortedByDescending { it.size }
            if (groups.size < 2) null else iface to groups
        }.toMap()
    }
}
