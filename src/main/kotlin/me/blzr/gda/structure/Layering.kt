package me.blzr.gda.structure

/**
 * The module dependencies going up the configured layer order at the start (DM6, D153): a module of a lower layer
 * referring to one of a higher layer, a module in no layer sitting above them all. Each with its references by kind
 * (PY7) and the heaviest class pairs, so the reader sees what `cost.upwardWeight` prices and which imports to cut.
 */
object Layering {
    data class Upward(
        val from: String, val fromLayer: Int, val to: String, val toLayer: Int,
        val byKind: Map<ReferenceKind, Int>, val examples: List<String>,
    ) {
        val weight get() = byKind.values.sum()
    }

    fun find(bytecode: Map<String, Bytecode>, layers: List<List<String>>): List<Upward> {
        if (layers.isEmpty()) return emptyList()
        val layerOf = layers.flatMapIndexed { i, layer -> layer.map { it to i } }.toMap()
        val moduleOf = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        // Layers naming packages (no colon, M12) order packages: a class's group is its package (R132: the section
        // checked modules and found nothing going up while the term counted ten references).
        val packages = layers.flatten().none { it.startsWith(":") }
        fun groupOf(cls: String): String? = moduleOf[cls]?.let { if (packages) cls.substringBeforeLast('.', "") else it }
        val pairs = HashMap<Pair<String, String>, MutableList<Reference>>()
        for ((module, read) in bytecode) for (reference in read.references) {
            val fromGroup = (if (packages) groupOf(reference.fromClass) else module) ?: continue
            val from = layerOf[fromGroup] ?: continue // in no layer: the top, nothing above it
            val to = groupOf(reference.toClass) ?: continue
            val toLayer = layerOf[to] ?: Int.MAX_VALUE
            if (toLayer > from) pairs.getOrPut(fromGroup to to) { mutableListOf() } += reference
        }
        return pairs.map { (pair, refs) ->
            val examples = refs.groupBy { "${it.fromClass} → ${it.toClass}" }.mapValues { r -> r.value.sumOf { it.count } }
                .entries.sortedByDescending { it.value }.take(3).map { it.key }
            Upward(pair.first, layerOf.getValue(pair.first), pair.second, layerOf[pair.second] ?: Int.MAX_VALUE,
                refs.groupBy { it.kind }.mapValues { r -> r.value.sumOf { it.count } }, examples)
        }.sortedWith(compareByDescending<Upward> { it.weight }.thenBy { it.from }.thenBy { it.to })
    }

    fun section(upward: List<Upward>, layers: List<List<String>>): String = buildString {
        if (layers.isEmpty()) return ""
        appendLine("## Layers at the start")
        appendLine()
        appendLine("The configured order, lowest first (DM6, D153): ${layers.joinToString(" < ") { it.joinToString(", ") { m -> "`$m`" } }}.")
        appendLine("A reference from a module (or a package) to one of a higher layer goes up, one in no layer (none) sitting above them all;")
        appendLine("`cost.upwardWeight` prices each one.")
        appendLine()
        if (upward.isEmpty()) {
            appendLine("Nothing depends on a higher layer.")
            appendLine()
            return@buildString
        }
        appendLine("| From | To | Load | Deferred | Type | Heaviest |")
        appendLine("| --- | --- | --- | --- | --- | --- |")
        for (u in upward) {
            val load = u.byKind.filterKeys { it != ReferenceKind.DEFERRED && it != ReferenceKind.TYPE_ONLY && it != ReferenceKind.COMMAND }.values.sum()
            appendLine("| `${u.from}` (${u.fromLayer}) | `${u.to}` (${if (u.toLayer == Int.MAX_VALUE) "none" else u.toLayer}) | $load | ${(u.byKind[ReferenceKind.DEFERRED] ?: 0) + (u.byKind[ReferenceKind.COMMAND] ?: 0)} | " +
                "${u.byKind[ReferenceKind.TYPE_ONLY] ?: 0} | ${u.examples.joinToString("; ") { "`$it`" }} |")
        }
        appendLine()
        appendLine("${upward.size} upward dependencies, ${upward.sumOf { it.weight }} references.")
        appendLine()
    }
}
