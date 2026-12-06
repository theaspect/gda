package me.blzr.gda.structure

/**
 * Move-method candidates (Q35, [Move Function](https://refactoring.com/catalog/moveFunction.html), the Feature Envy
 * smell): a method only one other class calls, and that refers to that class more than to its own. Moving it into its
 * caller makes what it used there private and, across modules, may drop a dependency.
 */
object MoveMethods {
    /** [owner]'s [method], called only by [caller]; it refers [toCaller] times to the caller, [toOwner] times to its own class. */
    data class Candidate(val owner: String, val method: String, val caller: String, val calls: Int, val toCaller: Int, val toOwner: Int)

    /**
     * Two cases: the method refers to its caller more than to its own class (Feature Envy), or it lives in another
     * module than its one caller and doesn't touch its own class at all (a function used once, far away: R077 found one
     * candidate of the first kind only).
     */
    fun find(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Candidate> {
        val moduleOf = bytecode.flatMap { (p, read) -> read.classes.map { it to p } }.toMap()
        // The framework's generated code (a repository's query methods' bodies) and interfaces aside: their methods are
        // declarations, not code to move (R077: query methods filled the table).
        val interfaces = bytecode.values.flatMap { read -> read.shapes.filterValues { "interface" in it || "abstract" in it }.keys }.toSet()
        val refs = bytecode.values.flatMap { it.references }.filter { it.kind == ReferenceKind.CALL && !it.generated }
        // Calls into each method, by caller class, other classes only.
        val callers = HashMap<Pair<String, String>, MutableMap<String, Int>>()
        for (r in refs) if (r.fromClass != r.toClass && r.toMember.isNotEmpty()) callers.getOrPut(r.toClass to r.toMember) { HashMap() }.merge(r.fromClass, r.count, Int::plus)
        // What each method refers to, by class.
        val uses = HashMap<Pair<String, String>, MutableMap<String, Int>>()
        for (r in refs) uses.getOrPut(r.fromClass to r.fromMember) { HashMap() }.merge(r.toClass, r.count, Int::plus)
        return callers.mapNotNull { (key, byCaller) ->
            val (owner, method) = key
            if (owner in exclude || owner in interfaces || byCaller.size != 1) return@mapNotNull null
            // Accessors, constructors, generated and nested classes' members (`Outer.Inner`) aside.
            if (method.startsWith("<") || method.startsWith("get") || method.startsWith("set") || '$' in method || '.' in method) return@mapNotNull null
            val caller = byCaller.keys.single()
            if (caller in exclude) return@mapNotNull null
            val used = uses[owner to method].orEmpty()
            val toCaller = used[caller] ?: 0
            val toOwner = used[owner] ?: 0
            val envy = toCaller > toOwner && toCaller >= 2
            val farAway = toOwner == 0 && used.isNotEmpty() && moduleOf[owner] != null && moduleOf[owner] != moduleOf[caller]
            if (!envy && !farAway) return@mapNotNull null
            Candidate(owner, method, caller, byCaller.getValue(caller), toCaller, toOwner)
        }.sortedWith(compareByDescending<Candidate> { it.toCaller - it.toOwner }.thenBy { it.owner })
    }

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 25): String = buildString {
        val found = find(bytecode, exclude)
        if (found.isEmpty()) return ""
        val moduleOf = bytecode.flatMap { (p, read) -> read.classes.map { it to p } }.toMap()
        appendLine("## Methods to move")
        appendLine()
        appendLine(
            "Methods only one other class calls (Q35, [Move Function](https://refactoring.com/catalog/moveFunction.html)): " +
                "those referring to that class more than to their own (Feature Envy), and those in another module than their " +
                "caller that don't touch their own class. Moved into the caller, what they use there can become private; " +
                "across modules, a dependency may go. Accessors and generated methods aside.",
        )
        appendLine()
        appendLine("| Method | Its one caller | Calls | Refers to the caller / its own class | Modules |")
        appendLine("| --- | --- | ---: | --- | --- |")
        for (c in found.take(limit)) {
            val from = moduleOf[c.owner] ?: "?"
            val to = moduleOf[c.caller] ?: "?"
            appendLine("| `${c.owner.substringAfterLast('.')}.${c.method}` | `${c.caller.substringAfterLast('.')}` | ${c.calls} | ${c.toCaller} / ${c.toOwner} | ${if (from == to) from else "$from → $to"} |")
        }
        if (found.size > limit) appendLine("| ${found.size - limit} more | | | | |")
        appendLine()
    }
}
