package me.blzr.gda.structure

/**
 * Cohesion inside a class (D082, LCOM4): its methods, joined when one calls another or both touch the same field of
 * the class. More than one group of methods means the class does unrelated things: a candidate for a split, each group
 * with the outside classes it needs (plan K1, M1).
 */
object Cohesion {
    data class Group(val methods: List<String>, val uses: Set<String>)

    data class Split(val cls: String, val groups: List<Group>)

    /** Members that are boilerplate, not behaviour: constructors, initializers, Kotlin data-class and enum helpers. */
    private val BOILERPLATE = Regex("""^(<init>|<clinit>|equals|hashCode|toString|copy|copy\${'$'}default|component\d+|values|valueOf|access\${'$'}.*|get[A-Z].*|set[A-Z].*|is[A-Z].*)$""")

    /**
     * For each class with at least [minGroups] groups of at least [minMethods] methods each, its groups, largest first.
     * Reads the raw references, which keep the class's own: the optimizer's edges drop them.
     */
    fun find(bytecode: Map<String, Bytecode>, minGroups: Int = 2, minMethods: Int = 2, exclude: Set<String> = emptySet()): List<Split> {
        val byClass = bytecode.values.flatMap { it.references }.filter { !it.generated && it.fromMember.isNotEmpty() }
            .groupBy { it.fromClass }
        val buildClasses = bytecode.values.flatMap { it.classes }.toHashSet()
        return byClass.mapNotNull { (cls, references) ->
            if (cls in exclude) return@mapNotNull null
            // A method has a body: references to members. A field's declaration only names types (no member).
            // A Python file declares its functions and classes (a reference to itself); its top-level names are its
            // fields, their module-level statements no methods: a table of the file's functions joins no halves (PY20).
            val declared = references.filter { it.fromMember == it.toMember && it.toClass == cls }.map { it.fromMember }.toSet()
            val methods = references.filter { it.toMember.isNotEmpty() }.map { it.fromMember }
                .filter { !BOILERPLATE.matches(it.substringAfterLast('.')) && !isCompanionPlumbing(it) }
                .filter { declared.isEmpty() || it in declared }.toSet()
            if (methods.size < minGroups * minMethods) return@mapNotNull null
            val parent = methods.associateWith { it }.toMutableMap()
            fun root(m: String): String { var r = m; while (parent[r] != r) r = parent.getValue(r); return r }
            fun join(a: String, b: String) { val ra = root(a); val rb = root(b); if (ra != rb) parent[ra] = rb }
            // A method calling another of the class joins it; two methods touching one own member (a field) join too.
            val byOwnMember = HashMap<String, MutableList<String>>()
            for (r in references) {
                if (r.fromMember !in methods || r.toClass != cls) continue
                if (r.toMember in methods) join(r.fromMember, r.toMember)
                else if (r.toMember.isNotEmpty()) byOwnMember.getOrPut(r.toMember) { mutableListOf() } += r.fromMember
            }
            for (users in byOwnMember.values) users.zipWithNext().forEach { (a, b) -> join(a, b) }
            val groups = methods.groupBy(::root).values.filter { it.size >= minMethods }.map { group ->
                val uses = references.filter { it.fromMember in group && it.toClass != cls && it.toClass in buildClasses }
                    .map { it.toClass }.toSet()
                Group(group.sorted(), uses)
            }.sortedByDescending { it.methods.size }
            if (groups.size < minGroups) null else Split(cls, groups)
        // A real split has two sizeable halves: rank by the second-largest group, then the largest.
        }.sortedWith(compareBy({ -it.groups[1].methods.size }, { -it.groups[0].methods.size }))
    }

    /** A companion object's or object's own plumbing (`Companion`, `INSTANCE`): no behaviour (R052: a split took only it). */
    private fun isCompanionPlumbing(member: String) = member == "Companion" || member.endsWith("INSTANCE")

    fun section(splits: List<Split>, top: Int = 25): String = buildString {
        if (splits.isEmpty()) return ""
        appendLine("## Classes doing unrelated things")
        appendLine()
        appendLine(
            "Classes whose methods fall into separate groups that share no field and call each other not at all (D082, " +
                "LCOM4): each group could be a class of its own. Getters, setters and boilerplate aside.",
        )
        appendLine()
        appendLine("| Class | Groups | Methods per group | Outside classes per group |")
        appendLine("| --- | --- | --- | --- |")
        for (split in splits.take(top)) {
            appendLine(
                "| ${split.cls} | ${split.groups.size} | ${split.groups.joinToString(" / ") { it.methods.size.toString() }} | " +
                    "${split.groups.joinToString(" / ") { it.uses.size.toString() }} |",
            )
        }
        appendLine()
    }
}
