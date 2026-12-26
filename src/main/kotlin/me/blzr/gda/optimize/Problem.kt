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

/**
 * A dependency: [from] references [to] [weight] times. [pull] is its weight in the modularity term, the force holding the
 * two ends together: [weight] unless [to] is a utility many packages use (SL6, D195), whose references pull less.
 */
data class Edge(
    val from: Member,
    val to: Member,
    val weight: Int = 1,
    val pull: Double = weight.toDouble(),
    /**
     * A need of the compiler, not a reference in the code (D199: a used class's supertype): it makes a dependency between
     * groups exist, and counts nowhere a reference's weight does (crossings, upward references, the interface, the edge
     * term), where its reference is counted already.
     */
    val compileOnly: Boolean = false,
)

/**
 * Code in [group] that is not part of the problem, such as its tests, uses [atom] [weight] times. It never moves and
 * counts only in the dependencies between groups: moving [atom] away from [group] makes the group depend on its new
 * place (a test in one module using a class moved to another).
 */
data class ExternalUse(
    val group: String,
    val atom: String,
    val weight: Int = 1,
    /**
     * A use by [group]'s tests: a dependency of the module's test classpath, so it counts for module dependencies and
     * reruns, but puts nothing on an application's runtime classpath (R048: a library's test made every application
     * "drag" a vendor module, +16 272 against the vendor's own module as a target).
     */
    val test: Boolean = false,
)

sealed interface Constraint {
    /** These atoms and groups stay where they are: neither they nor a group holding them moves. */
    data class Pinned(val atoms: Set<String>, val groups: Set<String> = emptySet()) : Constraint

    /**
     * The graph between the groups of [level] stays acyclic. With [tolerateExisting] (a Python project, D148: its
     * packages may import each other) the start may hold cycles, and a move may not add dependencies on a cycle; for
     * an acyclic start that is the same rule.
     */
    data class AcyclicAt(val level: Int, val tolerateExisting: Boolean = false) : Constraint

    /**
     * Nothing moves into, out of or within these groups, such as vendor or generated code; edges to their atoms still
     * count.
     */
    data class Frozen(val groups: Set<String>) : Constraint
}

/**
 * How often atoms change, for the rebuild cost (D044, D062): a change to an atom reruns the tests of every group at
 * [level] that depends on its group, transitively, and of its own group if that has tests ([testGroups]). Moving a
 * often-changed atom from the bottom of the graph towards a leaf cuts how many test suites a typical change reruns.
 */
data class Changes(val level: Int, val frequency: Map<String, Int>, val testGroups: Set<String>)

/**
 * Which teams change each atom, for Conway's law (D064): per atom, the commits each team made to it. A group at
 * [level] costs the changes made by teams other than its main one (the team with the most), so moving atoms into
 * their own team's groups pays: module boundaries follow team boundaries. A file's commits are shared among its
 * classes, so a file weighs its commits whatever it holds (R021's assessment).
 */
data class Teams(val level: Int, val atomTeams: Map<String, Map<String, Double>>)

/**
 * Atoms changed together (D071): per pair of atoms, the commits touching both. A pair split between groups at
 * [level] costs its commits: hidden coupling the references don't show, paid on every such change. A pair's weight is
 * its files' joint commits shared among their classes, so a file pair weighs its commits whatever the files hold (R021).
 */
data class CoChanges(val level: Int, val pairs: Map<Pair<String, String>, Double>)

/**
 * Package-subtree ties (Q67): class pairs (a, b), a referring to b, where b's package is a's or one above it: b serves
 * its own package or the packages under it. A pair split between groups at [level] costs one tie: a class leaving the
 * classes of its subtree that use it (R079's Partly verdicts: a helper moved away from its sub-packages' callers, a
 * pipeline step away from its orchestrator). A user in an unrelated package ties nothing: a data class's users rarely
 * share its package. Parts of one split class aren't pairs; the split term prices those.
 */
data class SubtreeTies(val level: Int, val pairs: Set<Pair<String, String>>)

/**
 * Tasks and the atoms their commits changed (D073): a task whose atoms sit in several groups at [level] costs each
 * group beyond its first. Module bounds that cut across features make every such task touch several modules.
 */
data class Features(val level: Int, val tasks: Map<String, Set<String>>)

/**
 * API groups at [level] hold contracts only (Q43): interfaces and DTOs another application depends on instead of on
 * the implementation. The cost prices an atom in an API group that isn't contract-shaped ([shaped]: an interface, an
 * enum, a data class, a declarative client), and a contract that started in an API group ([contracts]) leaving it.
 * A group created by a move is no API group.
 */
data class Contracts(
    val level: Int,
    val apiGroups: Set<String>,
    val contracts: Set<String>,
    val shaped: Set<String>,
) {
    fun misplaced(atom: String, group: String) = if (group in apiGroups) atom !in shaped else atom in contracts
}

/**
 * The groups at [level] that are applications (deployables: a service, a CLI, a Lambda): leaves of the dependency
 * graph, which nothing else should depend on. The cost prices every dependency on one, so a library shared by two
 * applications doesn't fold into one of them (R006: `:lib-dump` into the `:admin-svc` app, though `:svc` uses it).
 *
 * [entryPoints] are the atoms called from outside (controllers, schedulers, listeners). Wherever they sit, every
 * application depending on their group, transitively, gets them scanned into its context: the cost prices each such
 * foreign entry point (the user: a backup endpoint would land in `:svc` with `:lib-dump` folded into `:admin-svc`).
 */
data class Applications(
    val level: Int,
    val groups: Set<String>,
    val entryPoints: Set<String> = emptySet(),
    /**
     * (A, B): application A packages application B (the same service in another runtime): A depending on B costs
     * nothing, and B's entry points are A's own.
     */
    val wraps: Set<Pair<String, String>> = emptySet(),
    /**
     * Planned consumers among [groups] (D065): another service taking classes as a library. Every application in a
     * consumer's reach, however indirect, lands on that service's classpath with its own model and services.
     */
    val consumers: Set<String> = emptySet(),
    /**
     * Per consumer: the existing groups it may take (its published modules, D068); absent: any. A group created by a
     * move may be published, so it is always allowed.
     */
    val consumerModules: Map<String, Set<String>> = emptyMap(),
    /** Per consumer: the atoms it can't load (they need a library or framework it lacks, D069). */
    val consumerForbidden: Map<String, Set<String>> = emptyMap(),
    /**
     * Beans (singletons, controllers, repositories): dragged onto an application that never calls them, each joins its
     * context for nothing (D085). One the application's own code reaches is its own business.
     */
    val beans: Set<String> = emptySet(),
    /**
     * Each external library's extracted bytes, by the library ids of [Problem.libraries] (L2): an application carries
     * every library some atom of its closure needs, and pays for its megabytes, so moving a library's one user out of a
     * shared module saves them on every application that didn't need it (R070).
     */
    val libraryBytes: Map<String, Long> = emptyMap(),
    /**
     * (A, B): module A's build file declares B for its runtime (`api`, `implementation`, `runtimeOnly`) and no class of
     * A refers to B at the start (Q33, Q86): B rides on A's classpath whatever moves, until someone deletes the line.
     * A declaration a move makes unneeded is not here: the move's pull request deletes it with the move. Without
     * these, the closures follow code alone and promise savings a stale declaration keeps (R075, F031).
     */
    val declaredArcs: Set<Pair<String, String>> = emptySet(),
    /**
     * (A, B) → M: A declares B for its runtime and no class of A refers to B, but A refers to a module of M, which B
     * exports through `api` (R079: an API module re-exporting the client A uses). The line holds while A uses any of
     * M; the move ending the last such use deletes it too. Kept apart from [declaredArcs], where it would hold forever.
     */
    val reexportArcs: Map<Pair<String, String>, Set<String>> = emptyMap(),
    /**
     * A published library's moves keep compatibility (SL5, D196): a class leaving module A for B leaves A depending on
     * B through `api` (`requires transitive`), so A's users still carry it until a major release drops the edge. The
     * closures follow these edges: a move's gain is what a minor release ships.
     */
    val compatible: Boolean = false,
) {
    /** The groups whose entry points [app] owns: itself and what it wraps. */
    fun own(app: String): Set<String> = setOf(app) + wraps.filter { it.first == app }.map { it.second }
}

/**
 * Labeled parts, such as vendors, at the groups of [level]; the cost prices crossing them (no ban, Q36). An atom with
 * labels A belongs in a group labeled G when A = G: an unlabeled (core) atom in an unlabeled (core) group, a vendor's
 * atom in that vendor's group. A dependency from a group labeled F to one labeled T is fine when every label of T is
 * in F or reachable from F through [allowed]: core depends on no vendor, a vendor on no other vendor. [groupLabels]
 * covers the existing groups at [level] (absent: core); a group created by a move takes the labels its atoms share.
 */
data class Labels(
    val level: Int,
    val atomLabels: Map<String, Set<String>>,
    val groupLabels: Map<String, Set<String>>,
    val allowed: Set<Pair<String, String>> = emptySet(),
) {
    fun belongs(group: Set<String>, atom: Set<String>) = group == atom

    fun mayDepend(from: Set<String>, to: Set<String>) =
        to.all { target -> target in from || from.any { (it to target) in allowed } }
}

/**
 * A layer order of [level]'s groups (DM6, D153): [groupLayer] gives each listed group its layer, the lowest 0. A
 * reference from a group to one of a higher layer goes up and costs `upwardWeight` per unit of weight; within a layer
 * or down it is free. A group in no layer sits above them all (plugins, applications: nothing below may use them),
 * so moving files into one escapes nothing (R101: the whole ground moved into an unlisted module). A group a move
 * creates takes the layer of the group its first atom left, so splitting a module off doesn't escape the order.
 */
data class Layers(val level: Int, val groupLayer: Map<String, Int>)

/**
 * Imports a group may not make (M10, DM7): [groupForbids] gives groups at [level] the rules they forbid (class-name
 * prefixes: `org.gradle`, `kotlin.text.Regex`), [atomUses] each atom the rules its references match. An atom in a group
 * forbidding one of its rules costs `forbiddenImportWeight`, once per atom: the file has no place there, whatever it
 * imports otherwise (R134: a renderer moved into the data model, text parsers into the cost model, because those were
 * all they imported of the project). A group a move creates forbids nothing.
 */
/**
 * Read and write effects on tables (ED1c, D177; Zhidkov's effect-based decomposition): [effects] gives each atom the
 * tables it touches, true for a write; [entity] each table's entity atom, whose group at [level] is the table's home and
 * moves with it. An effect from another group than the home crosses: `effectReadWeight` per crossing read,
 * `effectWriteWeight` per crossing write (the article: reads + 2 × writes). A table whose entity isn't an atom has no
 * home and costs nothing.
 */
data class ResourceEffects(
    val level: Int,
    val entity: Map<String, String>,
    val effects: Map<String, Map<String, Boolean>>,
    /** Each table's repository atoms: with the entity, what a move of the table takes (ED1d). */
    val repositories: Map<String, Set<String>> = emptyMap(),
)

/**
 * Each atom's package (D185): in a build of named modules (JPMS, a `module-info` per jar) a package may live in one
 * module only, so a class moving without the rest of its package splits it and the module path refuses the two jars.
 * Counted at [level] (the modules): each module beyond the first holding a package's atoms costs `splitPackageWeight`.
 */
data class SplitPackages(val level: Int, val packageOf: Map<String, String>)

data class ForbiddenImports(val level: Int, val groupForbids: Map<String, Set<String>>, val atomUses: Map<String, Set<String>>) {
    fun misplaced(atom: String, group: String): Boolean {
        val rules = groupForbids[group] ?: return false
        return atomUses[atom].orEmpty().any { it in rules }
    }
}

/**
 * A structure to optimize, independent of Gradle (spec: 20-STRUCTURE-COST).
 *
 * [atoms] maps each atom to its starting group, which must be at level 1.
 */
/**
 * A team's repositories read together (D087): the target's and others, one importing some of the target's modules as
 * published artifacts. [home] holds each atom's repository (absent: the target's, ""), [groupRepository] each
 * module's at [level] (absent: the target's). A module a move creates belongs to the repository of the atoms moved in
 * first. A class moved into another repository's module costs a release and a version bump.
 */
data class Repositories(
    val level: Int,
    val home: Map<String, String>,
    val groupRepository: Map<String, String>,
    /**
     * (repository, original): that repository keeps an identical copy of the original (Q29). The copy should be
     * deleted and the original taken from a module the repository imports ([published]); until the original sits in
     * one, each tie costs `copyTieWeight`. A price per tie, not a use: a use dragged the original's whole module
     * closure onto each of the repository's applications (R043).
     */
    val ties: List<Pair<String, String>> = emptyList(),
    /** Per repository: the target's modules it imports. A module a move created may be published too. */
    val published: Map<String, Set<String>> = emptyMap(),
    /**
     * The copies themselves, each with its original: a copy joining its original in a module its repository imports is
     * a deletion (the original taken instead), so it pays no repository price.
     */
    val copyOf: Map<String, String> = emptyMap(),
)

/**
 * Classes split into parts (M1, D101): a class whose methods fall into groups sharing no field and calling each other
 * not at all is one atom per group (`a.B` keeps the largest group and everything else, `a.B#2`, `a.B#3` the others).
 * Parts in different groups at [level] cost `classSplitWeight` per extra group: a split is a refactoring, priced, not
 * banned. [members] lists each part's methods, for the report.
 */
data class ClassSplits(
    val level: Int,
    val parts: Map<String, List<String>>,
    val members: Map<String, List<String>> = emptyMap(),
    /**
     * Per class: the classes a split makes change (callers of the leaving methods, tests touching them), priced by
     * `splitScopeWeight` once the class is split; [scopeText] says what they are, for the report.
     */
    val scope: Map<String, Int> = emptyMap(),
    val scopeText: Map<String, String> = emptyMap(),
)

data class Problem(
    val levels: List<Level>,
    val groups: List<Group>,
    val atoms: Map<String, String>,
    val edges: List<Edge>,
    val constraints: List<Constraint> = emptyList(),
    val labels: Labels? = null,
    val libraries: Libraries? = null,
    val applications: Applications? = null,
    val externalUses: List<ExternalUse> = emptyList(),
    val contracts: Contracts? = null,
    val changes: Changes? = null,
    val teams: Teams? = null,
    val coChanges: CoChanges? = null,
    val features: Features? = null,
    val repositories: Repositories? = null,
    val splits: ClassSplits? = null,
    val subtreeTies: SubtreeTies? = null,
    val layers: Layers? = null,
    /**
     * The level of the unit a pull request moves files between, where the displacement and cycle terms count: null for
     * the modules (the level under the root). A one-module build read at package depth has nothing to count at the
     * module level, so its packages are the unit (M12, R129: no term held a package's files together).
     */
    val unitLevel: Int? = null,
    val forbiddenImports: ForbiddenImports? = null,
    val resourceEffects: ResourceEffects? = null,
    val splitPackages: SplitPackages? = null,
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
            require(edge.pull >= 0.0) { "Edge $edge must have a pull of 0 or more" }
        }
        labels?.let { require(it.level in 1 until topLevel) { "No labeled level ${it.level} below the root" } }
        libraries?.let { require(it.level in 1 until topLevel) { "No library level ${it.level} below the root" } }
        repositories?.let { require(it.level in 1 until topLevel) { "No repository level ${it.level} below the root" } }
        layers?.let { require(it.level in 1 until topLevel) { "No layered level ${it.level} below the root" } }
        for (constraint in constraints) {
            when (constraint) {
                is Constraint.Pinned -> {
                    require(atoms.keys.containsAll(constraint.atoms)) { "Unknown pinned atom" }
                    require(byId.keys.containsAll(constraint.groups)) { "Unknown pinned group" }
                }
                is Constraint.AcyclicAt -> require(constraint.level in 1..topLevel) { "No level ${constraint.level}" }
                is Constraint.Frozen -> require(byId.keys.containsAll(constraint.groups)) { "Unknown frozen group" }
            }
        }
    }
}
