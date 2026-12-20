package me.blzr.gda.optimize

/** Where a [Relocate] puts its nodes. */
sealed interface Target {
    data class Existing(val id: String) : Target

    /** A new group created under [under], one level below it; a chain of `New` creates several. */
    data class New(val under: Target) : Target
}

/**
 * Put [nodes], all of [level] (atoms at 0, groups above), under [target], which sits at `level + 1` (D030).
 */
data class Relocate(val nodes: Set<String>, val level: Int, val target: Target) {
    companion object {
        fun atom(atom: String, to: String) = Relocate(setOf(atom), 0, Target.Existing(to))
    }
}

/**
 * A move that was made. [from] maps each node to its old parent, [to] is the resolved target, [created] lists the new
 * groups top down, [removed] the groups the move emptied, [delta] the change in cost (negative: cheaper).
 */
data class ScoredMove(
    /** The move as asked, so it can be replayed. */
    val move: Relocate,
    val nodes: Set<String>,
    val level: Int,
    val from: Map<String, String>,
    val to: String,
    val created: List<String>,
    val removed: List<String>,
    val delta: Double,
)

/** Proposes candidate moves; every subset can't be tried. */
fun interface MoveGenerator {
    fun candidates(layout: Layout): List<Relocate>
}

/**
 * The existing groups labelled as [atoms]' one vendor (unlabelled atoms aside): its modules, as targets other than [current]
 * (Q10: R031 sent a vendor package to a new module because package moves offered only modules it was tied to).
 */
internal fun vendorHomes(layout: Layout, atoms: Collection<String>, current: String): List<Target> {
    val labels = layout.problem.labels ?: return emptyList()
    // One vendor among the labelled atoms; unlabelled helpers of a vendor package go with it (R034: a vendor package
    // with a few neutral classes was never offered its vendor's module).
    val shared = atoms.map { labels.atomLabels[it].orEmpty() }.filter { it.isNotEmpty() }.toSet().singleOrNull() ?: return emptyList()
    // A labelled group a move emptied is gone: only live groups (R034).
    val live = layout.groupsAt(labels.level).toHashSet()
    val homes = labels.groupLabels.filter { (group, groupLabels) -> group in live && groupLabels == shared && layout.isOpen(group) }.keys
    return homes.mapNotNull { home ->
        when (labels.level) {
            1 -> if (home == current) null else Target.Existing(home)
            2 -> if (layout.parentOfGroup(current) == home) null else Target.New(Target.Existing(home))
            else -> null
        }
    }
}

/**
 * Each movable atom into each other open level-1 group, and, where level 1 is packages (a level of modules above it),
 * into a new package beside its own (R133: the move report's right home was a package of its own, priced at -109
 * against -52 for the commands' package the search took; a new module per class stays unoffered).
 */
object AtomMoves : MoveGenerator {
    override fun candidates(layout: Layout): List<Relocate> {
        val targets = layout.groupsAt(1).filter(layout::isOpen)
        val packages = layout.topLevel >= 3
        return layout.atoms.filter { layout.isMovable(it, 0) }.flatMap { atom ->
            val current = layout.parentOf(atom, 0)
            val existing = targets.filter { it != current }.map { Relocate.atom(atom, it) }
            val parent = layout.parentOfGroup(current)
            val new = if (packages && parent != null && layout.isOpen(parent) && layout.atomsIn(current, 1).size > 1)
                listOf(Relocate(setOf(atom), 0, Target.New(Target.Existing(parent)))) else emptyList()
            existing + new
        }
    }
}

/** Each group under each other existing group one level up, and under a new one where a level above that exists. */
object GroupMoves : MoveGenerator {
    override fun candidates(layout: Layout) = (1 until layout.topLevel).flatMap { level ->
        layout.groupsAt(level).filter { layout.isMovable(it, level) }.flatMap { group ->
            val existing = layout.groupsAt(level + 1)
                .filter { it != layout.parentOf(group, level) && layout.isOpen(it) }
                .map { Target.Existing(it) }
            val new = if (level + 2 > layout.topLevel) emptyList()
            else layout.groupsAt(level + 2).filter(layout::isOpen).map { Target.New(Target.Existing(it)) }
            (existing + new).map { Relocate(setOf(group), level, it) }
        }
    }
}

/**
 * The atoms of one package inside a level-1 group, as one move: a cohesive package moves whole rather than a class
 * at a time (R006). Packages come from the atom names; targets are the level-1 groups the package is tied to, or a
 * new one next to its group when the package isn't nearly the whole group (a swap does that).
 */
object PackageMoves : MoveGenerator {
    override fun candidates(layout: Layout): List<Relocate> {
        val tied = mutableMapOf<String, MutableSet<String>>()
        for (edge in layout.edges) {
            tied.getOrPut(edge.from.atom) { mutableSetOf() } += layout.parentOf(edge.to.atom, 0)
            tied.getOrPut(edge.to.atom) { mutableSetOf() } += layout.parentOf(edge.from.atom, 0)
        }
        return layout.groupsAt(1).filter(layout::isOpen).flatMap { group ->
            val inside = layout.atoms.filter { layout.parentOf(it, 0) == group }
            val movable = inside.filter { layout.isMovable(it, 0) }
            movable.groupBy { it.substringBefore('@').substringBeforeLast('.', "") }.values
                .filter { it.size >= 2 && it.size < inside.size }
                .flatMap { pkg ->
                    val targets = pkg.flatMap { tied[it].orEmpty() }.toSet() - group
                    val existing = targets.filter(layout::isOpen).map { Target.Existing(it) }
                    val parent = layout.parentOfGroup(group)
                    val new = if (parent != null && layout.isOpen(parent) && pkg.size * 5 <= inside.size * 4)
                        listOf(Target.New(Target.Existing(parent))) else emptyList()
                    (existing + new + vendorHomes(layout, pkg, group)).distinct().map { Relocate(pkg.toSet(), 0, it) }
                }
        }
    }
}

/**
 * A planned consumer's classes outside its published modules, all at once, into each published module (D068): one
 * at a time, a class leaving a module the consumer still reaches through another of them gains nothing (R020: three
 * identical copies in two unpublished modules, one depending on the other).
 */
object ConsumerMoves : MoveGenerator {
    override fun candidates(layout: Layout): List<Relocate> {
        val apps = layout.problem.applications ?: return emptyList()
        if (apps.level > 2) return emptyList()
        return apps.consumerModules.filterKeys { it in apps.consumers }.flatMap { (consumer, published) ->
            val outside = layout.problem.externalUses.filter { it.group == consumer }.map { it.atom }
                .filter { layout.ancestorOf(it, apps.level) !in published && layout.isMovable(it, 0) }.toSet()
            // A single class is an atom move already.
            if (outside.size < 2) return@flatMap emptyList()
            published.filter { it in layout.groupsAt(apps.level) && layout.isOpen(it) }.map { module ->
                val target = if (apps.level == 1) Target.Existing(module) else Target.New(Target.Existing(module))
                Relocate(outside, 0, target)
            }
        } + repositoryCandidates(layout, apps)
    }

    /**
     * Another repository's copy-tied originals (Q28, R043): each, and all of one repository's together, into each module
     * it imports. Atom moves only target a class's users' modules, so "publish the original" never came up.
     */
    private fun repositoryCandidates(layout: Layout, apps: Applications): List<Relocate> {
        val repositories = layout.problem.repositories ?: return emptyList()
        if (apps.level > 2 || repositories.level != apps.level) return emptyList()
        return repositories.ties.groupBy({ it.first }, { it.second }).flatMap { (repository, originals) ->
            val allowed = repositories.published[repository].orEmpty()
            val published = allowed.filter { it in layout.groupsAt(apps.level) && layout.isOpen(it) }
            // A copy whose original is published already: join it there (the copy deleted).
            val follow = repositories.copyOf.filter { (copy, original) ->
                repositories.home[copy] == repository && copy in layout.atoms && original in layout.atoms && layout.isMovable(copy, 0) &&
                    layout.ancestorOf(original, apps.level) in allowed && layout.ancestorOf(copy, apps.level) != layout.ancestorOf(original, apps.level)
            }.map { (copy, original) -> Relocate(setOf(copy), 0, if (apps.level == 1) Target.Existing(layout.ancestorOf(original, 1)) else Target.New(Target.Existing(layout.ancestorOf(original, apps.level)))) }
            val tied = originals.filter { it in layout.atoms && layout.ancestorOf(it, apps.level) !in allowed && layout.isMovable(it, 0) }.toSet()
            if (tied.isEmpty()) return@flatMap follow
            val groups = (tied.map { setOf(it) } + listOf(tied).filter { it.size > 1 }).distinct()
            follow + groups.flatMap { atoms ->
                published.map { module -> Relocate(atoms, 0, if (apps.level == 1) Target.Existing(module) else Target.New(Target.Existing(module))) }
            }
        }
    }
}

/**
 * ED1d (D178): a table's entity with its repositories, as one move, into a new module beside the entity's or into each
 * module writing the table; and the tables written by exactly the same classes, joined. A resource moves with its
 * access in one step, where atom moves take one class at a time, each paying the effects of the rest. Only where the
 * level-1 groups are the effects' unit (module depth, or a one-module build's packages).
 */
object EffectMoves : MoveGenerator {
    override fun candidates(layout: Layout): List<Relocate> {
        val effects = layout.problem.resourceEffects ?: return emptyList()
        if (effects.level != 1) return emptyList()
        val cores = effects.entity.mapNotNull { (table, entity) ->
            val core = (setOf(entity) + effects.repositories[table].orEmpty()).filter { it in layout.atoms && layout.isMovable(it, 0) }.toSet()
            if (entity !in core) null else table to core
        }.toMap()
        val writers = effects.effects.flatMap { (atom, tables) -> tables.filterValues { it }.keys.map { it to atom } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        // Tables written by exactly the same classes: one resource in two tables.
        val joined = cores.keys.filter { !writers[it].isNullOrEmpty() }.groupBy { writers.getValue(it) }.values
            .filter { it.size > 1 }.map { tables -> tables.flatMap { cores.getValue(it) }.toSet() to tables }
        // A class leaves its module without a cycle only with a closure there (R144: an entity alone left its value types
        // behind, which refer to it): down, everything of its module it uses, so the module may go on using it from below;
        // up, everything of its module using it, so nothing left refers to it, the repositories above it with it.
        val out = HashMap<String, MutableSet<String>>()
        val inn = HashMap<String, MutableSet<String>>()
        for (edge in layout.edges) {
            out.getOrPut(edge.from.atom) { HashSet() } += edge.to.atom
            inn.getOrPut(edge.to.atom) { HashSet() } += edge.from.atom
        }
        fun closure(start: Set<String>, next: Map<String, Set<String>>): Set<String>? {
            val home = layout.parentOf(start.first(), 0)
            val inside = layout.atoms.count { layout.parentOf(it, 0) == home }
            val seen = start.toMutableSet()
            val queue = ArrayDeque(start)
            while (queue.isNotEmpty()) for (n in next[queue.removeFirst()].orEmpty()) {
                if (n in seen || layout.parentOf(n, 0) != home) continue
                seen += n
                queue += n
            }
            // Half its module or more is the module itself; a pinned class holds the closure.
            return seen.takeIf { (it - start).isNotEmpty() && it.size * 2 <= inside && it.all { a -> layout.isMovable(a, 0) } }
        }
        val closures = cores.flatMap { (table, core) ->
            val entity = effects.entity.getValue(table)
            listOfNotNull(closure(setOf(entity), out), closure(setOf(entity), inn)?.plus(core)).map { it to listOf(table) }
        }
        val clusters = cores.map { (table, core) -> core to listOf(table) } + joined + closures
        return clusters.flatMap { (atoms, tables) ->
            val homes = atoms.map { layout.parentOf(it, 0) }.toSet()
            val writing = tables.flatMap { writers[it].orEmpty() }.filter { it in layout.atoms }.map { layout.parentOf(it, 0) }.toSet()
            // A writer's module, unless the whole cluster is there already.
            val existing = writing.filter { !(homes.size == 1 && it in homes) && layout.isOpen(it) }.map { Target.Existing(it) }
            val parent = layout.parentOfGroup(layout.parentOf(atoms.first(), 0))
            val new = if (parent != null && layout.isOpen(parent)) listOf(Target.New(Target.Existing(parent))) else emptyList()
            // One atom alone is an atom move already, except into a new module.
            (existing.takeIf { atoms.size > 1 }.orEmpty() + new).map { Relocate(atoms, 0, it) }
        }.distinct()
    }
}

/**
 * The connected components of each level-1 group's inside edges, of two atoms or more (D032). Each goes into the
 * groups of its outside users, or a new group next to them; one that isn't the whole group may also split off into a
 * new sibling group.
 */
object ClusterMoves : MoveGenerator {
    override fun candidates(layout: Layout) = layout.groupsAt(1).filter(layout::isOpen).flatMap { group ->
        val inside = layout.atoms.filter { layout.parentOf(it, 0) == group && layout.isMovable(it, 0) }.toSet()
        components(layout, inside).filter { it.size >= 2 }.flatMap { cluster ->
            val nearlyAll = cluster.size * 5 > inside.size * 4
            val moves = targets(layout, group, cluster, wholeGroup = cluster.size == inside.size)
                // Nearly all of a group moving to a new one is a rename: the rest moves out instead (a swap).
                .filterNot { it is Target.New && nearlyAll }
                .map { Relocate(cluster, 0, it) }
            val rest = inside - cluster
            val parent = layout.parentOfGroup(group)
            val swap = if (nearlyAll && rest.isNotEmpty() && parent != null && layout.isOpen(parent))
                listOf(Relocate(rest, 0, Target.New(Target.Existing(parent)))) else emptyList()
            moves + swap
        }
    }

    private fun targets(layout: Layout, group: String, cluster: Set<String>, wholeGroup: Boolean): List<Target> {
        val users = layout.edges
            .flatMap { listOf(it.from.atom to it.to.atom, it.to.atom to it.from.atom) }
            .filter { (inCluster, other) -> inCluster in cluster && layout.parentOf(other, 0) != group }
            .map { (_, other) -> layout.parentOf(other, 0) }
            .distinct()
        val nextToUsers = users.filter(layout::isOpen).flatMap { user ->
            val parent = layout.parentOfGroup(user)
            if (parent == null || !layout.isOpen(parent)) return@flatMap listOf(Target.Existing(user))
            listOf(Target.Existing(user), Target.New(Target.Existing(parent)))
        }
        val parent = layout.parentOfGroup(group)
        val split = if (wholeGroup || parent == null) emptyList() else listOf(Target.New(Target.Existing(parent)))
        return (nextToUsers + split + vendorHomes(layout, cluster, group)).distinct()
    }

    private fun components(layout: Layout, atoms: Set<String>): List<Set<String>> {
        val neighbors = mutableMapOf<String, MutableSet<String>>()
        for (edge in layout.edges) {
            val (a, b) = edge.from.atom to edge.to.atom
            if (a !in atoms || b !in atoms) continue
            neighbors.getOrPut(a) { mutableSetOf() } += b
            neighbors.getOrPut(b) { mutableSetOf() } += a
        }
        val seen = mutableSetOf<String>()
        val components = mutableListOf<Set<String>>()
        for (start in atoms) {
            if (!seen.add(start)) continue
            val component = mutableSetOf(start)
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) {
                for (next in neighbors[queue.removeFirst()].orEmpty()) {
                    if (seen.add(next)) {
                        component += next
                        queue += next
                    }
                }
            }
            components += component
        }
        return components
    }
}
