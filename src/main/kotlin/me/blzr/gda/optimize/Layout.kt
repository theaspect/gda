package me.blzr.gda.optimize

/**
 * Where every atom sits now, with per-group counters that keep [total] up to date as atoms move.
 *
 * A move changes `size`, `W` and `exposed` only for the groups on the paths from the old and the new group up to
 * their LCA, so [apply] recomputes just those groups' contributions.
 */
class Layout(val problem: Problem, private val cost: CostFunction) {
    private val levelOf = problem.groups.associate { it.id to it.level }

    /** Each group, then its parent, and so on up to the root: index i holds the ancestor at level `level + i`. */
    private val chains: Map<String, List<String>> = run {
        val parentOf = problem.groups.associate { it.id to it.parent }
        problem.groups.associate { group ->
            group.id to generateSequence(group.id) { parentOf.getValue(it) }.toList()
        }
    }

    private val levelOneGroups = problem.groups.filter { it.level == 1 }.map { it.id }.toSet()
    private val atomGroup = problem.atoms.toMutableMap()

    /** Edges between two different atoms; an edge inside one atom costs nothing and never changes. */
    private val crossEdges = problem.edges.filter { it.from.atom != it.to.atom }
    private val incident: Map<String, List<Edge>> = crossEdges
        .flatMap { listOf(it.from.atom to it, it.to.atom to it) }
        .groupBy({ it.first }, { it.second })

    private val size = problem.groups.associate { it.id to 0 }.toMutableMap()
    private val weight = problem.groups.associate { it.id to 0L }.toMutableMap()

    /** Per group: each element inside it → the number of edges reaching it from outside the group. */
    private val inbound = problem.groups.associate { it.id to mutableMapOf<Any, Int>() }

    /** The atoms' own interface term: it depends on no group, so no move changes it. */
    private val atomExposureCost = crossEdges
        .groupBy { it.to.atom }
        .values.sumOf { edges -> cost.exposure(0, edges.map { key(0, it.to) }.toSet().size) }

    var total: Double
        private set

    init {
        for (group in atomGroup.values) chains.getValue(group).forEach { size.merge(it, 1, Int::plus) }
        crossEdges.forEach { count(it, +1) }
        total = atomExposureCost + problem.groups.sumOf { contribution(it.id) }
    }

    fun groupOf(atom: String): String = atomGroup.getValue(atom)

    fun assignment(): Map<String, String> = atomGroup.toMap()

    /** Moves [move]'s atom and returns the change in [total]. */
    fun apply(move: Move): Double {
        require(move.to in levelOneGroups) { "Atoms move only into level-1 groups, not ${move.to}" }
        val from = groupOf(move.atom)
        if (from == move.to) return 0.0

        val affected = affected(from, move.to)
        val before = affected.sumOf(::contribution)
        val edges = incident[move.atom].orEmpty()
        edges.forEach { count(it, -1) }
        chains.getValue(from).forEach { size.merge(it, -1, Int::plus) }
        atomGroup[move.atom] = move.to
        chains.getValue(move.to).forEach { size.merge(it, 1, Int::plus) }
        edges.forEach { count(it, +1) }
        val delta = affected.sumOf(::contribution) - before
        total += delta
        return delta
    }

    /** The change in [total] that [move] would make; the layout is left as it was. */
    fun delta(move: Move): Double {
        val from = groupOf(move.atom)
        val totalBefore = total
        val delta = apply(move)
        apply(Move(move.atom, from))
        total = totalBefore
        return delta
    }

    /** Whether [move] keeps every constraint of the problem. */
    fun allows(move: Move): Boolean {
        val from = groupOf(move.atom)
        return problem.constraints.all { constraint ->
            when (constraint) {
                is Constraint.Pinned -> move.atom !in constraint.atoms
                is Constraint.AcyclicAt -> staysAcyclic(move, from, constraint.level)
            }
        }
    }

    /** Whether the current layout keeps every constraint; pinned atoms trivially do. */
    fun satisfiesConstraints(): Boolean = problem.constraints
        .filterIsInstance<Constraint.AcyclicAt>()
        .all { isAcyclicAt(it.level) }

    /** [total] computed from nothing but the problem and the current assignment; for checking the counters. */
    fun costFromScratch(): Double {
        val inside = problem.groups.associate { it.id to mutableSetOf<String>() }
        for ((atom, group) in atomGroup) chains.getValue(group).forEach { inside.getValue(it) += atom }

        fun weightInside(group: String) = crossEdges
            .filter { it.from.atom in inside.getValue(group) && it.to.atom in inside.getValue(group) }
            .sumOf { it.weight.toLong() }

        val children = problem.groups.filter { it.parent != null }.groupBy({ it.parent!! }, { it.id })
        var result = atomExposureCost
        for (group in problem.groups) {
            val level = group.level
            val atoms = inside.getValue(group.id)
            val ownWeight = weightInside(group.id) - children[group.id].orEmpty().sumOf(::weightInside)
            val exposed = crossEdges
                .filter { it.to.atom in atoms && it.from.atom !in atoms }
                .map { key(level, it.to) }.toSet().size
            if (ownWeight > 0) result += ownWeight * cost.edge(level, atoms.size)
            result += cost.exposure(level, exposed)
        }
        return result
    }

    private fun contribution(group: String): Double {
        val level = levelOf.getValue(group)
        val exposure = cost.exposure(level, inbound.getValue(group).size)
        val weight = weight.getValue(group)
        // Skipped when zero: an overflowed size factor times zero would be NaN.
        if (weight == 0L) return exposure
        return weight * cost.edge(level, size.getValue(group)) + exposure
    }

    /** Adds ([sign] = +1) or removes (-1) [edge]'s share of `W` and of the inbound counters. */
    private fun count(edge: Edge, sign: Int) {
        val source = chains.getValue(groupOf(edge.from.atom))
        val target = chains.getValue(groupOf(edge.to.atom))
        val lca = target.indices.first { source[it] == target[it] }
        weight.merge(target[lca], sign.toLong() * edge.weight, Long::plus)
        // The groups below the LCA on the target's side hold the target but not the source.
        for (i in 0 until lca) {
            val counters = inbound.getValue(target[i])
            val element = key(i + 1, edge.to)
            val count = counters.getOrDefault(element, 0) + sign
            if (count == 0) counters.remove(element) else counters[element] = count
        }
    }

    private fun key(level: Int, member: Member): Any = when (problem.levels[level].exposureUnit) {
        ExposureUnit.MEMBER -> member
        ExposureUnit.ATOM -> member.atom
    }

    private fun affected(from: String, to: String): Set<String> {
        val a = chains.getValue(from)
        val b = chains.getValue(to)
        val lca = a.indices.first { a[it] == b[it] }
        return (a.subList(0, lca + 1) + b.subList(0, lca + 1)).toSet()
    }

    private fun ancestorAt(group: String, level: Int) = chains.getValue(group)[level - 1]

    private fun staysAcyclic(move: Move, from: String, level: Int): Boolean {
        // The graph between groups of this level changes only if the atom changes its group at this level.
        if (ancestorAt(from, level) == ancestorAt(move.to, level)) return true
        val totalBefore = total
        apply(move)
        val acyclic = isAcyclicAt(level)
        apply(Move(move.atom, from))
        total = totalBefore
        return acyclic
    }

    private fun isAcyclicAt(level: Int): Boolean {
        val arcs = mutableMapOf<String, MutableSet<String>>()
        for (edge in crossEdges) {
            val source = ancestorAt(groupOf(edge.from.atom), level)
            val target = ancestorAt(groupOf(edge.to.atom), level)
            if (source != target) arcs.getOrPut(source) { mutableSetOf() } += target
        }
        val done = mutableSetOf<String>()
        val onPath = mutableSetOf<String>()

        fun hasCycleFrom(group: String): Boolean {
            if (group in onPath) return true
            if (!done.add(group)) return false
            onPath += group
            val cycle = arcs[group].orEmpty().any(::hasCycleFrom)
            onPath -= group
            return cycle
        }
        return arcs.keys.none(::hasCycleFrom)
    }
}
