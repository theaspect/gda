package me.blzr.gda.optimize

/**
 * The external libraries the atoms need, priced per group at [level] (D046): a group pays for the size of the
 * transitive closure of the libraries its atoms reference, and for each annotation processor its atoms need that it
 * doesn't declare. A library's [size] is its number of classes, so a small utility and half of Spring weigh apart.
 *
 * [groupProcessors] lists the processors each existing group at [level] declares; a group created by a move is
 * absent and lacks nothing, since whoever creates it configures it.
 */
data class Libraries(
    val level: Int,
    val atomArtifacts: Map<String, Set<String>>,
    val size: Map<String, Int>,
    val dependsOn: Map<String, Set<String>>,
    val atomProcessors: Map<String, Set<String>> = emptyMap(),
    val groupProcessors: Map<String, Set<String>> = emptyMap(),
) {
    private val closures = HashMap<String, Set<String>>()

    /** [artifact] and every library it depends on, transitively. */
    fun closure(artifact: String): Set<String> = closures.getOrPut(artifact) {
        val seen = mutableSetOf(artifact)
        val queue = ArrayDeque(listOf(artifact))
        while (queue.isNotEmpty()) {
            for (next in dependsOn[queue.removeFirst()].orEmpty()) if (seen.add(next)) queue += next
        }
        seen
    }

    /** The classes in the closure of [direct] libraries. */
    fun closureSize(direct: Collection<String>): Long =
        direct.flatMapTo(HashSet()) { closure(it) }.sumOf { (size[it] ?: 0).toLong() }

    /** The processors [needed] that the group, if it is an existing one, doesn't declare. */
    fun missing(group: String, needed: Collection<String>): Int {
        val declared = groupProcessors[group] ?: return 0
        return needed.count { it !in declared }
    }
}
