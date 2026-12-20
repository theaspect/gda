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
 *
 * PY20: the part is closed over the module-level statements building its names (the reader counts them under the name
 * they bind), and two more rules (R123's assessment): a member left behind that reads a private (`_`) member of the
 * part joins it (a table rebuilt from a private merge), and the names (tables, not functions) an outside function
 * reads together with the part join it (a command reading the catalog, its sections and when a change applies).
 */
object UserSplits {
    /** The file's members in two groups, the rest first; [users] the lower modules using the part. */
    data class Split(val groups: List<Set<String>>, val users: Set<String>)

    fun find(bytecode: Map<String, Bytecode>, layers: List<List<String>>): Map<String, Split> {
        if (layers.isEmpty()) return emptyMap()
        val layerOf = layers.flatMapIndexed { i, layer -> layer.map { it to i } }.toMap()
        val moduleOf = bytecode.flatMap { (module, read) -> read.classes.map { it to module } }.toMap()
        val references = bytecode.values.flatMap { it.references }
        // A command line kept as data (PY22) starts a process: no reason to move a command down to it.
        val outside = references.filter { it.fromClass != it.toClass && it.toMember.isNotEmpty() && it.kind != ReferenceKind.COMMAND }
        // Who outside the file uses each of its members: member -> the modules using it.
        val usedBy = outside.groupBy({ it.toClass to it.toMember }, { moduleOf[it.fromClass] })
        // What each outside function reads of a file: file -> the member sets read together.
        val readTogether = outside.groupBy({ it.toClass }, { (it.fromClass to it.fromMember) to it.toMember })
            .mapValues { (_, pairs) -> pairs.groupBy({ it.first }, { it.second }).values.map { it.toSet() } }
        val result = HashMap<String, Split>()
        for ((module, read) in bytecode) {
            val own = layerOf[module] ?: continue
            for ((file, refs) in read.references.groupBy { it.fromClass }) {
                val inner = refs.filter { it.toClass == file && it.toMember.isNotEmpty() }
                val defs = inner.filter { it.fromMember.isNotEmpty() && it.fromMember == it.toMember }.map { it.fromMember }.toSet()
                if (defs.size < 2) continue
                val uses = inner.filter { it.fromMember != it.toMember }.groupBy({ it.fromMember }, { it.toMember })
                // Its functions, classes and names: those declared, used inside, building something, or used from outside.
                val members = defs + inner.map { it.toMember } + inner.map { it.fromMember }.filter { it.isNotEmpty() } +
                    readTogether[file].orEmpty().flatten()
                val lower = HashSet<String>()
                val down = members.filter { member ->
                    val below = usedBy[file to member].orEmpty().filterNotNull().filter { it != module && (layerOf[it] ?: Int.MAX_VALUE) < own }
                    lower += below
                    below.isNotEmpty()
                }
                if (down.isEmpty()) continue
                val part = closure(down, uses).toMutableSet()
                do {
                    val readers = (members - part).filter { m -> uses[m].orEmpty().any { it in part && it.startsWith("_") } }
                    // Only tables (names, no functions): R124 took the page's drawing functions its handlers read with the catalog.
                    val together = readTogether[file].orEmpty().filter { read -> read.any { it in part } }.flatten().filter { it !in defs }
                    val more = (readers + together).filter { it !in part && it in members }
                    part += closure(more, uses)
                } while (more.isNotEmpty())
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
