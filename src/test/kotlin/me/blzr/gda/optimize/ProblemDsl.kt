package me.blzr.gda.optimize

const val ROOT = "root"

/**
 * Builds a [Problem] for a test. The root group is implicit; each nested `group` sits one level lower, and atoms go
 * into level-1 groups. Level 0 counts exposed members, every level above counts exposed atoms (D027).
 */
fun problem(
    levels: List<String> = listOf("class", "package", "module", "project"),
    block: ProblemBuilder.() -> Unit,
): Problem = ProblemBuilder(levels).apply(block).build()

class ProblemBuilder(private val levelNames: List<String>) {
    private val groups = mutableListOf(Group(ROOT, levelNames.lastIndex, null))
    private val atoms = linkedMapOf<String, String>()
    private val edges = mutableListOf<Edge>()
    private val constraints = mutableListOf<Constraint>()
    private var current = groups.first()

    fun group(id: String, block: ProblemBuilder.() -> Unit) {
        val parent = current
        val group = Group(id, parent.level - 1, parent.id)
        require(group.level >= 1) { "Group $id would sit at the atom level" }
        groups += group
        current = group
        block()
        current = parent
    }

    fun atoms(vararg ids: String) {
        require(current.level == 1) { "Atoms go into level-1 groups, not ${current.id}" }
        ids.forEach { atoms[it] = current.id }
    }

    /** An edge between members written as `Atom.member`, or `Atom` for the atom itself. */
    fun edge(from: String, to: String, weight: Int = 1) {
        edges += Edge(member(from), member(to), weight)
    }

    fun pin(vararg ids: String) {
        constraints += Constraint.Pinned(ids.toSet())
    }

    fun pinGroup(vararg ids: String) {
        constraints += Constraint.Pinned(emptySet(), ids.toSet())
    }

    fun acyclicAt(levelName: String, tolerateExisting: Boolean = false) {
        constraints += Constraint.AcyclicAt(levelNames.indexOf(levelName), tolerateExisting)
    }

    fun build() = Problem(
        levels = levelNames.mapIndexed { i, name ->
            Level(name, if (i == 0) ExposureUnit.MEMBER else ExposureUnit.ATOM)
        },
        groups = groups,
        atoms = atoms,
        edges = edges,
        constraints = constraints,
    )

    private fun member(text: String) = Member(text.substringBefore('.'), text.substringAfter('.', ""))
}
