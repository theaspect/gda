package me.blzr.gda.structure

/**
 * PY16b: a Python file's top-level function that alone carries an import up the layer order (D153), with the helpers
 * only it uses, as a part of its own (M1's machinery, D101): the optimizer can then move that part where the import
 * goes down, which cuts the import from the file. R111: the data folder's `summary()` alone imported the model catalog,
 * a layer above the store; the whole file moved to the viewer (Disagree), where the right change moves the summary.
 *
 * [Split.to] is the module the part's import reaches: a vendor's (a plugin's), the part takes its label (M1b, D103),
 * so the label pulls it to its vendor's module (R113: a command's function for one plugin otherwise went to the only
 * module allowed to reach every plugin).
 *
 * Reads the references the Python reader gives per top-level function (`fromMember`), and each function's declaration
 * (a reference to itself). Module-level code (`""`) using a helper or the import keeps it in the file.
 */
object ImportSplits {
    /** The file's functions in groups, the rest first; [to] per split-off group, the module its import reaches. */
    data class Split(val groups: List<Set<String>>, val to: List<String>)

    fun find(bytecode: Map<String, Bytecode>, layers: List<List<String>>): Map<String, Split> {
        if (layers.isEmpty()) return emptyMap()
        val layerOf = layers.flatMapIndexed { i, layer -> layer.map { it to i } }.toMap()
        val moduleOf = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        val result = HashMap<String, Split>()
        for ((module, read) in bytecode) {
            val own = layerOf[module] ?: continue
            for ((file, refs) in read.references.groupBy { it.fromClass }) {
                val defs = refs.filter { it.toClass == file && it.fromMember.isNotEmpty() && it.fromMember == it.toMember }.map { it.fromMember }.toSet()
                if (defs.size < 2) continue
                // Who uses each of the file's own functions: another function, or module-level code ("").
                val callers = refs.filter { it.toClass == file && it.toMember in defs && it.fromMember != it.toMember }
                    .groupBy({ it.toMember }, { it.fromMember }).mapValues { it.value.toSet() }
                // Each module a layer up (or in no layer: the top), and the functions importing it.
                val upward = refs.filter { it.toClass != file }.mapNotNull { r ->
                    val to = moduleOf[r.toClass]?.takeIf { it != module } ?: return@mapNotNull null
                    if ((layerOf[to] ?: Int.MAX_VALUE) > own) to to r.fromMember else null
                }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
                // One part per such import, disjoint (R115: the twin command for a second plugin stayed behind).
                val parts = mutableListOf<Pair<String, Set<String>>>()
                for ((to, users) in upward.entries.sortedBy { it.key }) {
                    val def = users.singleOrNull()?.takeIf { it in defs } ?: continue
                    val taken = parts.flatMap { it.second }.toSet()
                    if (def in taken) continue
                    val part = exclusive(def, defs - taken, callers)
                    parts += to to part
                }
                val rest = defs - parts.flatMap { it.second }.toSet()
                if (parts.isEmpty() || rest.isEmpty()) continue
                result[file] = Split(listOf(rest) + parts.map { it.second }, parts.map { it.first })
            }
        }
        return result
    }

    /** [def] and the functions only it (and those already taken) call, transitively. */
    private fun exclusive(def: String, defs: Set<String>, callers: Map<String, Set<String>>): Set<String> {
        val part = mutableSetOf(def)
        do {
            val more = (defs - part).filter { h -> callers[h].orEmpty().let { it.isNotEmpty() && it.all { c -> c in part } } }
            part += more
        } while (more.isNotEmpty())
        return part
    }
}
