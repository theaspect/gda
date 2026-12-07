package me.blzr.gda.optimize

/**
 * The external libraries the atoms need, priced per group at [level] (D046): a group pays for the classes of the
 * libraries its atoms need, transitively, that are not already on its own classpath ([groupProvides]): what would
 * have to be added for it to compile. It pays too for each annotation processor its atoms need that it doesn't
 * declare. A library's [size] is its number of classes, so a small utility and half of Spring weigh apart. Pricing
 * only the missing part keeps merging modules from looking cheap (two modules needing Micronaut pay nothing today).
 *
 * A group created by a move provides what the groups its first atoms came from provided, and lacks no processor:
 * whoever creates it configures it.
 */
data class Libraries(
    val level: Int,
    val atomArtifacts: Map<String, Set<String>>,
    val size: Map<String, Int>,
    val dependsOn: Map<String, Set<String>>,
    val atomProcessors: Map<String, Set<String>> = emptyMap(),
    val groupProcessors: Map<String, Set<String>> = emptyMap(),
    /** Each existing group's own classpath (libraries, transitively resolved). */
    val groupProvides: Map<String, Set<String>> = emptyMap(),
) {
    // Concurrent: layouts on several threads share one problem, and so this cache.
    private val closures = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /** [artifact] and every library it depends on, transitively. */
    fun closure(artifact: String): Set<String> = closures.getOrPut(artifact) {
        val seen = mutableSetOf(artifact)
        val queue = ArrayDeque(listOf(artifact))
        while (queue.isNotEmpty()) {
            for (next in dependsOn[queue.removeFirst()].orEmpty()) if (seen.add(next)) queue += next
        }
        seen
    }

    /** The classes in the closure of [direct] libraries that [provided] lacks. */
    fun missingSize(direct: Collection<String>, provided: Set<String>): Long =
        direct.flatMapTo(HashSet()) { closure(it) }.filter { it !in provided }.sumOf { (size[it] ?: 0).toLong() }

    /**
     * The libraries in [direct] that [provided] has in no version (D099): each a dependency to add to the build file,
     * however small its jar (R048: four missing libraries weighed less than a modularity gain at 0.05 a class).
     */
    fun missingCount(direct: Collection<String>, provided: Set<String>): Int = missingCountOf(direct, modulesOf(provided))

    /** As [missingCount], against [have], the provided libraries as [moduleOf] names them (a caller's cache). */
    fun missingCountOf(direct: Collection<String>, have: Set<String>): Int = direct.mapTo(HashSet(), ::moduleOf).count { it !in have }

    fun modulesOf(provided: Set<String>): Set<String> = provided.mapTo(HashSet(), ::moduleOf)

    private val modules = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** `module:g:a:v` → `g:a`, remembered: a step asked it hundreds of thousands of times (D133). */
    fun moduleOf(id: String): String = modules.getOrPut(id) { id.removePrefix("module:").split(':').take(2).joinToString(":") }

    /** The processors [needed] that the group, if it is an existing one, doesn't declare. */
    fun missing(group: String, needed: Collection<String>): Int {
        val declared = groupProcessors[group] ?: return 0
        return needed.count { it !in declared }
    }
}
