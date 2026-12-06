package me.blzr.gda.structure

/**
 * Thin module dependencies (Q37): a module depending on another through references to one or two members of one
 * class only. Such an arc is cheap to cut: copy the member when it is small (a copy instead of a dependency), or move
 * the member next to its callers ([Move Function](https://refactoring.com/catalog/moveFunction.html)). The class's size
 * tells which: a small class may simply move.
 */
object ThinArcs {
    /** [from] depends on [to] only through [members] of [cls] (`Class.member`), [references] of them in [users] classes. */
    data class Arc(val from: String, val to: String, val cls: String, val members: Set<String>, val references: Int, val users: Set<String>, val clsInstructions: Int?)

    const val MAX_MEMBERS = 2

    fun find(bytecode: Map<String, Bytecode>, dependsOn: Map<String, Set<String>>, exclude: Set<String> = emptySet()): List<Arc> {
        val moduleOf = bytecode.flatMap { (p, read) -> read.classes.map { it to p } }.toMap()
        val sizes = bytecode.values.flatMap { it.sizes }.associate { it.cls to it.instructions }
        val byArc = HashMap<Pair<String, String>, MutableList<Reference>>()
        for ((project, read) in bytecode) for (r in read.references) {
            if (r.kind != ReferenceKind.CALL || r.fromClass in exclude || r.toClass in exclude) continue
            val to = moduleOf[r.toClass] ?: continue
            if (to == project) continue
            byArc.getOrPut(project to to) { mutableListOf() } += r
        }
        return byArc.mapNotNull { (arc, refs) ->
            // Only the arcs the build declares directly: a transitive one isn't the build file's to cut.
            if (arc.second !in dependsOn[arc.first].orEmpty()) return@mapNotNull null
            val classes = refs.map { it.toClass }.toSet()
            if (classes.size != 1) return@mapNotNull null
            val cls = classes.single()
            val members = refs.map { it.toMember }.filter { it.isNotEmpty() && it != "<init>" }.toSet()
            if (members.isEmpty() || members.size > MAX_MEMBERS) return@mapNotNull null
            Arc(arc.first, arc.second, cls, members.map { "${cls.substringAfterLast('.')}.$it" }.toSortedSet(), refs.sumOf { it.count }, refs.map { it.fromClass }.toSortedSet(), sizes[cls])
        }.sortedWith(compareBy<Arc> { it.members.size }.thenBy { it.clsInstructions ?: Int.MAX_VALUE }.thenBy { it.from })
    }

    fun section(arcs: List<Arc>, limit: Int = 25): String = buildString {
        if (arcs.isEmpty()) return ""
        appendLine("## Thin module dependencies")
        appendLine()
        appendLine(
            "Declared module dependencies held by calls to one or two members of one class (Q37): cheap to cut. A small " +
                "member can be copied (a copy instead of a dependency), or moved next to its callers " +
                "([Move Function](https://refactoring.com/catalog/moveFunction.html)); a small class may move whole. " +
                "Check that the build file names nothing else of that module (resources, runtime beans) before dropping it.",
        )
        appendLine()
        appendLine("| Module | Depends on | Only through | References | Callers | Class size (instructions) |")
        appendLine("| --- | --- | --- | ---: | --- | ---: |")
        for (a in arcs.take(limit)) {
            val users = a.users.take(3).joinToString { "`${it.substringAfterLast('.')}`" } + if (a.users.size > 3) ", ${a.users.size - 3} more" else ""
            appendLine("| ${a.from} | ${a.to} | ${a.members.joinToString { "`$it`" }} | ${a.references} | $users | ${a.clsInstructions ?: "—"} |")
        }
        if (arcs.size > limit) appendLine("| ${arcs.size - limit} more | | | | | |")
        appendLine()
    }
}
