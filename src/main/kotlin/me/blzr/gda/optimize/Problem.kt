package me.blzr.gda.optimize

/** What counts as one exposed element of a group at some level (D027). */
enum class ExposureUnit { MEMBER, ATOM }

/** A level of the hierarchy. Level 0 is the atom; the top level holds only the root group. */
data class Level(val name: String, val exposureUnit: ExposureUnit)

/** A group at [level] ≥ 1. Its [parent] sits exactly one level higher; only the root has none. */
data class Group(val id: String, val level: Int, val parent: String?)

/** A member of an atom, such as a method of a class. An empty [name] stands for the atom itself. */
data class Member(val atom: String, val name: String = "") {
    override fun toString() = if (name.isEmpty()) atom else "$atom.$name"
}

/** A dependency: [from] references [to] [weight] times. */
data class Edge(val from: Member, val to: Member, val weight: Int = 1)

sealed interface Constraint {
    /** These atoms and groups stay where they are: neither they nor a group holding them moves. */
    data class Pinned(val atoms: Set<String>, val groups: Set<String> = emptySet()) : Constraint

    /** The graph between the groups of [level] stays acyclic. */
    data class AcyclicAt(val level: Int) : Constraint

    /**
     * Nothing moves into, out of or within these groups, such as vendor or generated code; edges to their atoms still
     * count.
     */
    data class Frozen(val groups: Set<String>) : Constraint

    /**
     * Boundaries between labeled parts, such as vendors, at the groups of [level]. An atom with labels A may sit in a
     * group with labels G only when A ⊆ G or G is empty (an unlabeled atom only in an unlabeled group); a dependency
     * from a group labeled F to one labeled T is fine when T ⊆ F or every label of T is reachable from F through
     * [allowed]. A move must not seat an atom where it can't sit nor add weight to dependencies that aren't fine.
     * New groups are unlabeled.
     */
    data class Labels(
        val level: Int,
        val atomLabels: Map<String, Set<String>>,
        val groupLabels: Map<String, Set<String>>,
        val allowed: Set<Pair<String, String>> = emptySet(),
    ) : Constraint {
        fun mayHost(group: Set<String>, atom: Set<String>) = if (group.isEmpty()) true else atom.isNotEmpty() && group.containsAll(atom)

        fun mayDepend(from: Set<String>, to: Set<String>) =
            to.all { target -> target in from || from.any { (it to target) in allowed } }
    }
}

/**
 * A structure to optimize, independent of Gradle (spec: 20-STRUCTURE-COST).
 *
 * [atoms] maps each atom to its starting group, which must be at level 1.
 */
data class Problem(
    val levels: List<Level>,
    val groups: List<Group>,
    val atoms: Map<String, String>,
    val edges: List<Edge>,
    val constraints: List<Constraint> = emptyList(),
) {
    val topLevel: Int get() = levels.lastIndex

    init {
        require(levels.size >= 2) { "Need the atom level and the root's level, got ${levels.size} levels" }
        val byId = groups.associateBy { it.id }
        require(byId.size == groups.size) { "Group ids must be unique" }
        val roots = groups.filter { it.parent == null }
        require(roots.size == 1 && roots[0].level == topLevel) { "Need exactly one root group, at level $topLevel" }
        for (group in groups) {
            require(group.level in 1..topLevel) { "Group ${group.id} has level ${group.level}, outside 1..$topLevel" }
            val parentId = group.parent ?: continue
            val parent = requireNotNull(byId[parentId]) { "Group ${group.id} has an unknown parent $parentId" }
            require(parent.level == group.level + 1) { "Group ${group.id}'s parent $parentId must be one level up" }
        }
        for ((atom, group) in atoms) {
            require(byId[group]?.level == 1) { "Atom $atom must sit in a level-1 group, not $group" }
        }
        for (edge in edges) {
            require(edge.from.atom in atoms && edge.to.atom in atoms) { "Edge $edge references an unknown atom" }
            require(edge.weight > 0) { "Edge $edge must have a positive weight" }
        }
        for (constraint in constraints) {
            when (constraint) {
                is Constraint.Pinned -> {
                    require(atoms.keys.containsAll(constraint.atoms)) { "Unknown pinned atom" }
                    require(byId.keys.containsAll(constraint.groups)) { "Unknown pinned group" }
                }
                is Constraint.AcyclicAt -> require(constraint.level in 1..topLevel) { "No level ${constraint.level}" }
                is Constraint.Frozen -> require(byId.keys.containsAll(constraint.groups)) { "Unknown frozen group" }
                is Constraint.Labels -> require(constraint.level in 1 until topLevel) { "No level ${constraint.level} below the root" }
            }
        }
    }
}
