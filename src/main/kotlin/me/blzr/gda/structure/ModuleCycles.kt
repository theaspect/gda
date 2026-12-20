package me.blzr.gda.structure

import me.blzr.gda.optimize.PackageCycles

/**
 * Module cycles at the start (D148, PY8): sets of modules that reach each other through their references. A Gradle
 * build has none; a Python project's packages may import each other. Each dependency on a cycle is shown with its
 * imports by kind (PY7): at load time, deferred into a function, or for the type checker only; a cycle held only by
 * deferred imports is a design-level cycle the code already works around.
 */
object ModuleCycles {
    /** The dependency [from] → [to] on a cycle: its references by kind, and the heaviest atom pairs. */
    data class Arc(val from: String, val to: String, val byKind: Map<ReferenceKind, Int>, val examples: List<String>)

    data class Cycle(val modules: List<String>, val arcs: List<Arc>)

    fun find(bytecode: Map<String, Bytecode>): List<Cycle> {
        val moduleOf = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        val pairs = HashMap<Pair<String, String>, MutableList<Reference>>()
        for ((module, read) in bytecode) for (reference in read.references) {
            val to = moduleOf[reference.toClass] ?: continue
            if (to != module) pairs.getOrPut(module to to) { mutableListOf() } += reference
        }
        val graph = pairs.keys.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        return PackageCycles.components(graph).filter { it.size > 1 }.map { members ->
            val inside = members.toSet()
            val arcs = pairs.filterKeys { (from, to) -> from in inside && to in inside }.map { (pair, refs) ->
                val examples = refs.groupBy { "${it.fromClass} → ${it.toClass}" }.mapValues { r -> r.value.sumOf { it.count } }
                    .entries.sortedByDescending { it.value }.take(3).map { it.key }
                Arc(pair.first, pair.second, refs.groupBy { it.kind }.mapValues { r -> r.value.sumOf { it.count } }, examples)
            }.sortedWith(compareBy({ it.from }, { it.to }))
            Cycle(members.sorted(), arcs)
        }.sortedByDescending { it.modules.size }
    }

    fun section(cycles: List<Cycle>): String = buildString {
        if (cycles.isEmpty()) return ""
        appendLine("## Module cycles at the start")
        appendLine()
        appendLine("Modules that reach each other (D148): no move may add a dependency on a cycle; `cost.cycleWeight` rewards breaking one.")
        appendLine("Imports per dependency by kind (PY7): **load** at import time, **deferred** inside a function (the usual way")
        appendLine("around a circular import), **type** for the type checker only. A dependency held by deferred or type-only imports")
        appendLine("alone is a cycle the code already works around: the design still has it.")
        for (cycle in cycles) {
            appendLine()
            appendLine("### ${cycle.modules.size} modules: ${cycle.modules.joinToString(", ") { "`$it`" }}")
            appendLine()
            appendLine("| From | To | Load | Deferred | Type | Heaviest |")
            appendLine("| --- | --- | --- | --- | --- | --- |")
            for (arc in cycle.arcs) {
                val load = arc.byKind.filterKeys { it != ReferenceKind.DEFERRED && it != ReferenceKind.TYPE_ONLY && it != ReferenceKind.COMMAND }.values.sum()
                appendLine("| `${arc.from}` | `${arc.to}` | $load | ${(arc.byKind[ReferenceKind.DEFERRED] ?: 0) + (arc.byKind[ReferenceKind.COMMAND] ?: 0)} | " +
                    "${arc.byKind[ReferenceKind.TYPE_ONLY] ?: 0} | ${arc.examples.joinToString("; ") { "`$it`" }} |")
            }
            val deferredOnly = cycle.arcs.count { arc -> arc.byKind.keys.all { it == ReferenceKind.DEFERRED || it == ReferenceKind.COMMAND || it == ReferenceKind.TYPE_ONLY } }
            appendLine()
            appendLine("${cycle.arcs.size} dependencies; $deferredOnly held by deferred or type-only imports alone.")
        }
        appendLine()
    }
}
