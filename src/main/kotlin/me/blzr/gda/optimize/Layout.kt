package me.blzr.gda.optimize

/**
 * The current hierarchy and where every atom sits, with per-group counters that keep [total] up to date as nodes
 * move. Groups can be created and are removed once a move empties them.
 *
 * A move changes `size`, `W` and `exposed` only for the groups on the paths from the nodes' old parents and from the
 * target up to the root, so [apply] recomputes just those groups' contributions.
 */
class Layout(val problem: Problem, private val cost: CostFunction) {
    private val parent: MutableMap<String, String?> = problem.groups.associate { it.id to it.parent }.toMutableMap()
    private val level: MutableMap<String, Int> = problem.groups.associate { it.id to it.level }.toMutableMap()
    private val atomGroup = problem.atoms.toMutableMap()

    val topLevel: Int get() = problem.topLevel
    val atoms: List<String> = problem.atoms.keys.toList()

    /** Edges between two different atoms; an edge inside one atom costs nothing and never changes. */
    val edges: List<Edge> = problem.edges.filter { it.from.atom != it.to.atom }
    private val incident: Map<String, List<Int>> = edges.indices
        .flatMap { listOf(edges[it].from.atom to it, edges[it].to.atom to it) }
        .groupBy({ it.first }, { it.second })

    private val size = mutableMapOf<String, Int>()
    private val weight = mutableMapOf<String, Long>()

    /** Per group: each element inside it → the number of edges reaching it from outside the group. */
    private val inbound = mutableMapOf<String, MutableMap<Any, Int>>()

    /** The atoms' own terms (node cost and interface): they depend on no group, so no move changes them. */
    private val atomCost = atoms.size * cost.node(0) + edges
        .groupBy { it.to.atom }
        .values.sumOf { atomEdges -> cost.exposure(0, atomEdges.map { key(0, it.to) }.toSet().size) }

    var total: Double
        private set

    init {
        for (group in atomGroup.values) chain(group).forEach { size.merge(it, 1, Int::plus) }
        edges.indices.forEach { count(it, +1) }
        total = atomCost + level.keys.sumOf(::contribution)
    }

    fun parentOf(node: String, nodeLevel: Int): String =
        if (nodeLevel == 0) atomGroup.getValue(node) else checkNotNull(parent.getValue(node)) { "$node is the root" }

    fun parentOfGroup(group: String): String? = parent.getValue(group)

    fun groupsAt(groupLevel: Int): List<String> = level.filterValues { it == groupLevel }.keys.toList()

    fun assignment(): Map<String, String> = atomGroup.toMap()

    fun groups(): List<Group> = level.map { (id, groupLevel) -> Group(id, groupLevel, parent.getValue(id)) }

    /** Makes [move]; groups it empties are removed. */
    fun apply(move: Relocate): ScoredMove {
        validate(move)
        val from = move.nodes.associateWith { parentOf(it, move.level) }
        val (to, created) = resolve(move.target, move.level + 1)
        val delta = rehang(move.nodes.associateWith { to }, move.level)
        val removed = removeEmptied(from.values.toSet())
        return ScoredMove(move.nodes, move.level, from, to, created, removed, delta)
    }

    /** The change in [total] that [move] would make; the layout is left as it was. */
    fun delta(move: Relocate): Double = trial(move) { it }

    /** Whether [move] keeps every constraint of the problem. */
    fun allows(move: Relocate): Boolean = problem.constraints.all { constraint ->
        when (constraint) {
            is Constraint.Pinned -> move.nodes.none { movesPinned(it, move.level, constraint) }
            // The graph between groups of a level changes only when nodes below that level change parents.
            is Constraint.AcyclicAt -> move.level >= constraint.level || trial(move) { isAcyclicAt(constraint.level) }
        }
    }

    /** Whether the current layout keeps every constraint; pinned nodes trivially do. */
    fun satisfiesConstraints(): Boolean = problem.constraints
        .filterIsInstance<Constraint.AcyclicAt>()
        .all { isAcyclicAt(it.level) }

    /** [total] computed from nothing but the problem and the current hierarchy; for checking the counters. */
    fun costFromScratch(): Double {
        val inside = level.keys.associateWith { mutableSetOf<String>() }
        for ((atom, group) in atomGroup) chain(group).forEach { inside.getValue(it) += atom }

        fun weightInside(group: String) = edges
            .filter { it.from.atom in inside.getValue(group) && it.to.atom in inside.getValue(group) }
            .sumOf { it.weight.toLong() }

        var result = atomCost
        for ((group, groupLevel) in level) {
            val atoms = inside.getValue(group)
            if (atoms.isEmpty()) continue
            val children = parent.filterValues { it == group }.keys
            val ownWeight = weightInside(group) - children.sumOf(::weightInside)
            val exposed = edges
                .filter { it.to.atom in atoms && it.from.atom !in atoms }
                .map { key(groupLevel, it.to) }.toSet().size
            if (ownWeight > 0) result += ownWeight * cost.edge(groupLevel, atoms.size)
            result += cost.exposure(groupLevel, exposed) + cost.node(groupLevel)
        }
        return result
    }

    private fun validate(move: Relocate) {
        require(move.nodes.isNotEmpty()) { "A move needs at least one node" }
        for (node in move.nodes) {
            if (move.level == 0) {
                require(node in atomGroup) { "Unknown atom $node" }
                continue
            }
            require(level[node] == move.level) { "$node is not a group at level ${move.level}" }
            require(parent.getValue(node) != null) { "The root can't move" }
        }
    }

    /** Applies [move], hands its delta to [inspect], then puts everything back. */
    private fun <T> trial(move: Relocate, inspect: (Double) -> T): T {
        validate(move)
        val from = move.nodes.associateWith { parentOf(it, move.level) }
        val totalBefore = total
        val (to, created) = resolve(move.target, move.level + 1)
        val delta = rehang(move.nodes.associateWith { to }, move.level)
        try {
            return inspect(delta)
        } finally {
            rehang(from, move.level)
            created.asReversed().forEach(::deleteGroup)
            total = totalBefore
        }
    }

    /** The id of [target] at [targetLevel], creating its new groups; returns them top down. */
    private fun resolve(target: Target, targetLevel: Int): Pair<String, List<String>> = when (target) {
        is Target.Existing -> {
            require(level[target.id] == targetLevel) { "${target.id} is not a group at level $targetLevel" }
            target.id to emptyList()
        }
        is Target.New -> {
            require(targetLevel >= 1) { "A new group can't sit at the atom level" }
            val (under, created) = resolve(target.under, targetLevel + 1)
            val id = generateSequence(1) { it + 1 }.map { "new-$it" }.first { it !in level }
            level[id] = targetLevel
            parent[id] = under
            id to created + id
        }
    }

    /** Moves each node to its new parent in [placement]; returns the change in [total]. */
    private fun rehang(placement: Map<String, String>, nodeLevel: Int): Double {
        val oldParents = placement.keys.map { parentOf(it, nodeLevel) }
        val affected = (oldParents + placement.values).flatMap(::chain).toSet()
        val before = affected.sumOf(::contribution)
        val moved = placement.keys.flatMap { atomsUnder(it, nodeLevel) }.toSet()
        val touched = moved.flatMap { incident[it].orEmpty() }.toSet()

        touched.forEach { count(it, -1) }
        for ((node, to) in placement) {
            val atomCount = if (nodeLevel == 0) 1 else size.getOrDefault(node, 0)
            chain(parentOf(node, nodeLevel)).forEach { size.merge(it, -atomCount, Int::plus) }
            if (nodeLevel == 0) atomGroup[node] = to else parent[node] = to
            chain(to).forEach { size.merge(it, atomCount, Int::plus) }
        }
        touched.forEach { count(it, +1) }

        val delta = affected.sumOf(::contribution) - before
        total += delta
        return delta
    }

    /** Removes the empty groups among [candidates]' chains, with their (necessarily empty) descendants. */
    private fun removeEmptied(candidates: Set<String>): List<String> {
        val empty = candidates.flatMap(::chain).filter { size.getOrDefault(it, 0) == 0 }.toSet()
        val removed = level.keys.filter { group -> chain(group).any { it in empty } }
        removed.forEach(::deleteGroup)
        return removed
    }

    private fun deleteGroup(group: String) {
        level.remove(group)
        parent.remove(group)
        size.remove(group)
        weight.remove(group)
        inbound.remove(group)
    }

    /** The group, its parent, and so on up to the root: index i holds the ancestor at level `level + i`. */
    private fun chain(group: String): List<String> = generateSequence(group) { parent.getValue(it) }.toList()

    private fun atomsUnder(node: String, nodeLevel: Int): List<String> =
        if (nodeLevel == 0) listOf(node) else atoms.filter { node in chain(atomGroup.getValue(it)) }

    private fun contribution(group: String): Double {
        val groupSize = size.getOrDefault(group, 0)
        if (groupSize == 0) return 0.0
        val groupLevel = level.getValue(group)
        val own = cost.node(groupLevel) + cost.exposure(groupLevel, inbound[group]?.size ?: 0)
        val groupWeight = weight.getOrDefault(group, 0L)
        // Skipped when zero: an overflowed size factor times zero would be NaN.
        if (groupWeight == 0L) return own
        return own + groupWeight * cost.edge(groupLevel, groupSize)
    }

    /** Adds ([sign] = +1) or removes (-1) edge [index]'s share of `W` and of the inbound counters. */
    private fun count(index: Int, sign: Int) {
        val edge = edges[index]
        val source = chain(atomGroup.getValue(edge.from.atom))
        val target = chain(atomGroup.getValue(edge.to.atom))
        val lca = target.indices.first { source[it] == target[it] }
        weight.merge(target[lca], sign.toLong() * edge.weight, Long::plus)
        // The groups below the LCA on the target's side hold the target but not the source.
        for (i in 0 until lca) {
            val counters = inbound.getOrPut(target[i]) { mutableMapOf() }
            val element = key(i + 1, edge.to)
            val count = counters.getOrDefault(element, 0) + sign
            if (count == 0) counters.remove(element) else counters[element] = count
        }
    }

    private fun key(keyLevel: Int, member: Member): Any = when (problem.levels[keyLevel].exposureUnit) {
        ExposureUnit.MEMBER -> member
        ExposureUnit.ATOM -> member.atom
    }

    /** Whether moving [node] would move something [pinned] holds in place: the node itself or one inside it. */
    private fun movesPinned(node: String, nodeLevel: Int, pinned: Constraint.Pinned): Boolean {
        if (nodeLevel == 0) return node in pinned.atoms
        if (node in pinned.groups) return true
        val groupsInside = level.keys.filter { group -> node in chain(group) }
        return groupsInside.any { it in pinned.groups } || atomsUnder(node, nodeLevel).any { it in pinned.atoms }
    }

    private fun isAcyclicAt(arcLevel: Int): Boolean {
        val arcs = mutableMapOf<String, MutableSet<String>>()
        for (edge in edges) {
            val source = chain(atomGroup.getValue(edge.from.atom))[arcLevel - 1]
            val target = chain(atomGroup.getValue(edge.to.atom))[arcLevel - 1]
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
