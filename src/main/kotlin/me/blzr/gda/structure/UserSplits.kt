package me.blzr.gda.structure

/**
 * PY16c: a Python file split by its users (Extract Class, https://refactoring.com/catalog/extractClass.html). The
 * top-level functions and names a module of a lower layer (D153) uses, with everything of the file they use in turn
 * (shared data and helpers go with them), become a part; the rest stays. The part can then move down to its users,
 * and the rest imports it from there: down the layer order. R111: a settings catalog used by three layers sat in the
 * page drawing it; the whole page moved (Disagree), where the change asked for moves the catalog and keeps the page.
 *
 * Reads the references per top-level function (`fromMember`) and each function's declaration (a reference to itself).
 * A module in no layer is the top: its use is never from below. A file used from below as a whole is no split: the
 * whole file moves.
 */
object UserSplits {
    /** The file's members in two groups, the rest first; [users] the lower modules using the part. */
    data class Split(val groups: List<Set<String>>, val users: Set<String>)

    fun find(bytecode: Map<String, Bytecode>, layers: List<List<String>>): Map<String, Split> {
        if (layers.isEmpty()) return emptyMap()
        val layerOf = layers.flatMapIndexed { i, layer -> layer.map { it to i } }.toMap()
        val moduleOf = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        val references = bytecode.values.flatMap { it.references }
        // Who outside the file uses each of its members: member -> the modules using it.
        val usedBy = references.filter { it.fromClass != it.toClass && it.toMember.isNotEmpty() }
            .groupBy({ it.toClass to it.toMember }, { moduleOf[it.fromClass] })
        val result = HashMap<String, Split>()
        for ((module, read) in bytecode) {
            val own = layerOf[module] ?: continue
            for ((file, refs) in read.references.groupBy { it.fromClass }) {
                val inner = refs.filter { it.toClass == file && it.toMember.isNotEmpty() }
                val defs = inner.filter { it.fromMember.isNotEmpty() && it.fromMember == it.toMember }.map { it.fromMember }.toSet()
                if (defs.size < 2) continue
                val uses = inner.filter { it.fromMember != it.toMember }.groupBy({ it.fromMember }, { it.toMember })
                val members = defs + inner.map { it.toMember }
                val lower = HashSet<String>()
                val down = members.filter { member ->
                    val below = usedBy[file to member].orEmpty().filterNotNull().filter { it != module && (layerOf[it] ?: Int.MAX_VALUE) < own }
                    lower += below
                    below.isNotEmpty()
                }
                if (down.isEmpty()) continue
                val part = closure(down, uses)
                val rest = defs - part
                if (rest.isEmpty()) continue
                result[file] = Split(listOf(rest, part), lower)
            }
        }
        return result
    }

    /** [start] and every member of the file they use, transitively. */
    private fun closure(start: Collection<String>, uses: Map<String, List<String>>): Set<String> {
        val part = start.toMutableSet()
        val queue = ArrayDeque(start)
        while (queue.isNotEmpty()) for (next in uses[queue.removeFirst()].orEmpty()) if (part.add(next)) queue += next
        return part
    }
}
