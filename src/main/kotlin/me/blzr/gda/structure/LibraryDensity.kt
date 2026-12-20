package me.blzr.gda.structure

/**
 * How densely each external library is used against what it weighs (Q95, D142, the owner's idea). A library the code
 * uses from many methods across modules is its vocabulary; a heavy one a single class calls through a handful of
 * methods is a candidate to replace by a concrete implementation of those methods (or to isolate with its one user).
 *
 * Per library: call sites, the methods, classes and modules calling it, the library's own members they call, the
 * concentration of its calls over classes (the effective number of users, 1 / Σ share², and the largest user's
 * share), and megabytes per calling method.
 */
object LibraryDensity {
    data class Use(
        val library: String,
        val bytes: Long,
        val callSites: Int,
        val methods: Int,
        val classes: Int,
        val modules: Set<String>,
        /** The library's members the code calls (`Class.member`). */
        val members: Set<String>,
        /** 1 / Σ share² of call sites over the calling classes: 1 for one class, n for n equal ones. */
        val effectiveUsers: Double,
        val topShare: Double,
    ) {
        val mbPerMethod get() = bytes / 1e6 / methods.coerceAtLeast(1)

        /** Only types are named (annotations, catch clauses, signatures), no member called: a compile-time need at most. */
        val typesOnly get() = members.all { it.endsWith(".") }

        /** Concentrated (one or two effective users) through a few members, and heavy enough to matter. */
        fun replaceable(minBytes: Long = 1_000_000, maxMembers: Int = 5) = effectiveUsers <= 2.0 && members.size <= maxMembers && bytes >= minBytes
    }

    /**
     * The use of every library some class refers to: [bytecode] per module, [classArtifact] (referenced external class
     * → library id), [bytes] (library key → extracted bytes; a library without them weighs 0).
     */
    fun uses(bytecode: Map<String, Bytecode>, classArtifact: Map<String, String>, bytes: Map<String, Long>): List<Use> {
        data class Call(val module: String, val fromClass: String, val fromMember: String, val member: String, val count: Int)
        val calls = HashMap<String, MutableList<Call>>()
        for ((module, read) in bytecode) for (r in read.references) {
            if (r.generated) continue
            val library = classArtifact[r.toClass]?.let(LibraryWeight::key) ?: continue
            calls.getOrPut(library) { ArrayList() } += Call(module, r.fromClass, r.fromMember, r.toClass.substringAfterLast('.') + "." + r.toMember, r.count)
        }
        return calls.map { (library, list) ->
            val sites = list.sumOf { it.count }
            val perClass = list.groupingBy { it.fromClass }.fold(0) { sum, c -> sum + c.count }
            val shares = perClass.values.map { it.toDouble() / sites }
            Use(
                library, bytes[library] ?: 0L, sites,
                list.mapTo(HashSet()) { it.fromClass + "#" + it.fromMember }.size, perClass.size,
                list.mapTo(sortedSetOf()) { it.module }, list.mapTo(sortedSetOf()) { it.member },
                1.0 / shares.sumOf { it * it }, shares.maxOrNull() ?: 0.0,
            )
        }.sortedByDescending { it.bytes }
    }

    private fun mb(bytes: Long) = "%.1f".format(java.util.Locale.ROOT, bytes / 1e6)
    private fun num(x: Double) = "%.1f".format(java.util.Locale.ROOT, x)

    /**
     * [keptBy]: another library the code uses that needs this one too (its bytecode names it, or it depends on it): the
     * library then stays whatever the code does (R091: a native runtime the SDK's client loads, its code calling only
     * its logger). Asked for the candidates only.
     */
    fun section(uses: List<Use>, keptBy: (String) -> String? = { null }, limit: Int = 25): String = buildString {
        val weighed = uses.filter { it.bytes > 0 }
        if (weighed.isEmpty()) return ""
        appendLine("## Library use density")
        appendLine()
        appendLine(
            "Each library's weight (its jar, extracted) against how the code uses it (Q95): *effective users* is 1 / Σ share² of " +
                "its call sites over the calling classes (1: one class makes all the calls). Concentrated and calling few of the " +
                "library's members: replace the library by those methods' concrete implementation, or isolate its one user in a " +
                "module only the applications needing it take. Spread over many methods and modules: the codebase's vocabulary.",
        )
        appendLine()
        val replace = weighed.filter { it.replaceable() }
        if (replace.isNotEmpty()) {
            appendLine("*Candidates to replace* (one or two effective users, five library members or fewer, 1 MB or more):")
            appendLine()
            appendLine("| Library | Jar (MB) | Users | Library members called | Calls | MB per method | Verdict |")
            appendLine("| --- | ---: | --- | --- | ---: | ---: | --- |")
            for (u in replace) {
                val kept = keptBy(u.library)
                val verdict = when {
                    kept != null -> "kept anyway: `$kept`, which the code uses, needs it"
                    u.typesOnly -> "types only (annotations, catch clauses): `compileOnly`, or drop with those references"
                    else -> "replace those members by their implementation, or isolate the user"
                }
                appendLine("| `${u.library}` | ${mb(u.bytes)} | ${u.classes} class${if (u.classes == 1) "" else "es"}, ${u.methods} method${if (u.methods == 1) "" else "s"} in ${u.modules.joinToString()} | " +
                    u.members.joinToString { "`$it`" } + " | ${u.callSites} | ${num(u.mbPerMethod)} | $verdict |")
            }
            appendLine()
        }
        appendLine("*All weighed libraries*, heaviest first:")
        appendLine()
        appendLine("| Library | Jar (MB) | Modules | Classes | Methods | Calls | Members called | Effective users | Largest user's share | MB per method |")
        appendLine("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |")
        // A library only named as a type (nullability annotations on every method, R128) has no calls to weigh.
        val called = weighed.filterNot { it.typesOnly }
        for (u in called.take(limit)) {
            appendLine("| `${u.library}` | ${mb(u.bytes)} | ${u.modules.size} | ${u.classes} | ${u.methods} | ${u.callSites} | ${u.members.size} | ${num(u.effectiveUsers)} | ${(u.topShare * 100).toInt()} % | ${num(u.mbPerMethod)} |")
        }
        if (called.size > limit) appendLine("| ${called.size - limit} more | | | | | | | | | |")
        appendLine()
        val types = weighed.filter { it.typesOnly }
        if (types.isNotEmpty()) {
            appendLine("Named only as types (annotations, signatures, catch clauses), no member called: " +
                types.joinToString { "`${it.library}` (${it.classes} class${if (it.classes == 1) "" else "es"})" } + ".")
            appendLine()
        }
    }
}
