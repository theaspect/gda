package me.blzr.gda.structure

import me.blzr.gda.optimize.Problem

/**
 * Package cycles inside each module (D080): packages that reference each other in a loop can't move out one at a
 * time. Each cycle is a strongly connected component of the package graph within one module.
 */
object PackageCycles {
    fun find(problem: Problem, moduleOf: (String) -> String): List<Pair<String, List<String>>> {
        fun pkg(atom: String) = atom.substringBefore('@').substringBeforeLast('.', "")
        val next = HashMap<String, HashMap<String, MutableSet<String>>>()
        for (edge in problem.edges) {
            val module = moduleOf(edge.from.atom)
            if (module != moduleOf(edge.to.atom)) continue
            val from = pkg(edge.from.atom)
            val to = pkg(edge.to.atom)
            if (from != to) next.getOrPut(module) { HashMap() }.getOrPut(from) { HashSet() } += to
        }
        return next.flatMap { (module, graph) -> components(graph).filter { it.size > 1 }.map { module to it.sorted() } }
            .sortedWith(compareBy({ -it.second.size }, { it.first }))
    }

    /** Tarjan's strongly connected components, iteratively; module cycles too (D148). */
    internal fun components(graph: Map<String, Set<String>>): List<List<String>> {
        val index = HashMap<String, Int>()
        val low = HashMap<String, Int>()
        val onStack = HashSet<String>()
        val stack = ArrayDeque<String>()
        val result = mutableListOf<List<String>>()
        var counter = 0
        val nodes = graph.keys + graph.values.flatten()
        for (start in nodes) {
            if (start in index) continue
            val work = ArrayDeque<Pair<String, Iterator<String>>>()
            index[start] = counter; low[start] = counter; counter++
            stack.addLast(start); onStack += start
            work.addLast(start to graph[start].orEmpty().iterator())
            while (work.isNotEmpty()) {
                val (node, children) = work.last()
                if (children.hasNext()) {
                    val child = children.next()
                    if (child !in index) {
                        index[child] = counter; low[child] = counter; counter++
                        stack.addLast(child); onStack += child
                        work.addLast(child to graph[child].orEmpty().iterator())
                    } else if (child in onStack) {
                        low[node] = minOf(low.getValue(node), index.getValue(child))
                    }
                } else {
                    work.removeLast()
                    work.lastOrNull()?.let { (parent, _) -> low[parent] = minOf(low.getValue(parent), low.getValue(node)) }
                    if (low[node] == index[node]) {
                        val component = mutableListOf<String>()
                        do {
                            val member = stack.removeLast()
                            onStack -= member
                            component += member
                        } while (member != node)
                        result += component
                    }
                }
            }
        }
        return result
    }

    fun section(cycles: List<Pair<String, List<String>>>): String = buildString {
        if (cycles.isEmpty()) return ""
        appendLine("## Package cycles inside modules")
        appendLine()
        appendLine("Packages of one module referencing each other in a loop (D080): they move out together, or not at all.")
        appendLine()
        appendLine("| Module | Packages in the cycle |")
        appendLine("| --- | --- |")
        for ((module, packages) in cycles) appendLine("| $module | ${packages.size}: ${packages.joinToString(", ")} |")
        appendLine()
    }
}
