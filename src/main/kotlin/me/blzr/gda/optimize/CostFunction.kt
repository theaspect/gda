package me.blzr.gda.optimize

import kotlin.math.pow

/** Which size `edge(level, size)` gets for an edge. */
enum class SizeMeasure {
    /** The atoms in the edge's LCA. */
    LCA,

    /** The atoms in the two groups just below the LCA that hold the two ends (two atoms for an LCA at level 1). */
    JOINED,
}

/**
 * The cost of a non-empty group: `W × edge(level, size) + exposure(level, exposed) + node(level)`, summed over every
 * group and atom.
 */
interface CostFunction {
    /** f: the cost of one unit of edge weight whose LCA is a group at [level] holding [size] atoms. */
    fun edge(level: Int, size: Int): Double

    /** h: the cost of a group at [level] with [exposed] elements referenced from outside it. */
    fun exposure(level: Int, exposed: Int): Double

    /** The price of one non-empty group, or of one atom at level 0 (D031, D036). */
    fun node(level: Int): Double

    /**
     * The weight of a group's modularity at [level] ≥ 1: the group earns `weight × (L − Dout × Din / m)`, its inside
     * edges beyond those expected by chance (Newman's directed modularity, unnormalized). 0 turns it off.
     */
    fun modularity(level: Int): Double = 0.0

    /**
     * γ in `L − γ × Dout × Din / m` (Reichardt–Bornholdt): above 1 the expected edges weigh more, so smaller groups
     * pay; below 1 larger groups do.
     */
    fun resolution(level: Int): Double = 1.0

    /** The price of each distinct dependency between two groups at [level] ≥ 1 (an arc A → B, whatever its weight). */
    fun dependency(level: Int): Double = 0.0

    /** Per atom sitting in a group its labels don't belong to ([Labels]). */
    fun misplaced(): Double = 0.0

    /** Per unit of weight of the dependencies between labeled groups that aren't fine ([Labels]). */
    fun crossing(): Double = 0.0

    /** Per distinct dependency between labeled groups that isn't fine, whatever its weight ([Labels]). */
    fun crossingArc(): Double = 0.0

    /** Per distinct dependency on an application group ([Applications]). */
    fun applicationArc(): Double = 0.0

    /** Per entry point an application gets from another group it depends on, transitively ([Applications]). */
    fun foreignEntry(): Double = 0.0

    /** Per atom in the groups an application depends on, transitively, other than its own ([Applications]). */
    fun dragged(): Double = 0.0

    /** Per bean an application drags onto its classpath, on top of [dragged] ([Applications.beans]). */
    fun draggedBean(): Double = 0.0

    /** Per megabyte of external libraries on an application's classpath, each library once per application (L2). */
    fun libraryMB(): Double = 0.0

    /** Per vendor atom in a group labelled with another vendor, on top of [misplaced]. */
    fun foreignVendor(): Double = 0.0

    /** Per atom in a module of another repository than its own (D087). */
    fun repositoryMove(): Double = 0.0

    /** Per copy another repository keeps of an original not yet in a module it imports (D093). */
    fun copyTie(): Double = 0.0

    /** Per library a group's atoms need directly that its classpath lacks in any version (D099). */
    fun missingLibrary(): Double = 0.0

    /** Per extra group a split class's parts sit in (M1, D101). */
    fun classSplit(): Double = 0.0

    /** Per class a split makes change, callers and tests, once the class is split (D102). */
    fun splitScope(): Double = 0.0

    /** Per module (a group one level under the root) a move created. */
    fun newModule(): Double = 0.0

    /** Per module dependency on a cycle: an arc whose two modules reach each other (D148, PY8). */
    fun cycle(): Double = 0.0

    /** Per unit of weight of the references from a layer to a higher one ([Layers], DM6). */
    fun upward(): Double = 0.0

    /** Per atom outside the module it started in: the price of doing a move (D155). */
    fun displaced(): Double = 0.0

    /** Per atom in a higher layer than the one it started in ([Layers], D160): a file lifted up the owner's order. */
    fun lifted(): Double = 0.0

    /** Per atom in a group forbidding one of its imports ([ForbiddenImports], M10): a file with no place there. */
    fun forbiddenImport(): Double = 0.0

    /** Per module beyond the first holding a package's classes ([SplitPackages], D185): JPMS refuses split packages. */
    fun splitPackage(): Double = 0.0

    /** Per class reading a table whose entity is in another module ([ResourceEffects], ED1c). */
    fun effectRead(): Double = 0.0

    /** Per class writing a table whose entity is in another module ([ResourceEffects], ED1c). */
    fun effectWrite(): Double = 0.0

    /** Per application a planned consumer reaches, however indirectly ([Applications.consumers]). */
    fun consumerApplication(): Double = 0.0

    /** Per class a planned consumer reaches in an existing module outside its published ones. */
    fun consumerOutside(): Double = 0.0

    /** Per class a planned consumer reaches that it can't load. */
    fun consumerForbidden(): Double = 0.0

    /** Per contract outside an API group, or non-contract inside one ([Contracts]). */
    fun contract(): Double = 0.0

    /** Per change of an atom times the test suites it reruns ([Changes]). */
    fun rebuild(): Double = 0.0

    /** Per change to a group by a team other than its main one ([Teams]). */
    fun team(): Double = 0.0

    /** Per commit changing two atoms in different groups ([CoChanges]). */
    fun coChange(): Double = 0.0

    /** Per class pair of one package subtree split between groups ([SubtreeTies]). */
    fun subtreeTie(): Double = 0.0

    /** Per group a task touches beyond its first ([Features]). */
    fun featureScatter(): Double = 0.0

    /** Per class in the closure of the external libraries a group needs ([Libraries]). */
    fun library(): Double = 0.0

    /** Per annotation processor a group needs but doesn't declare ([Libraries]). */
    fun processor(): Double = 0.0

    val sizeMeasure: SizeMeasure get() = SizeMeasure.LCA
}

/**
 * The structure cost. By default (D043, experiments E006, E007) modularity with a resolution falling per level
 * (γ 2 at level 1, 0.5 at level 2), a light interface term and a node cost; the level-and-size edge term (D023) is
 * off (`edgeWeight = 0`).
 *
 * - Edge term: `edgeWeight × levelBase^level × sizeBase^size`, exponential in both level and size (D023, D042).
 * - Interface term: `lambda × levelBase^level × exposed` (D027).
 * - Node cost: `nodeWeight × levelBase^level` (D031).
 * - Modularity: `modularityWeight × modularityBase^(level − 1)` per group, with γ =
 *   `resolution × resolutionBase^(level − 1)`.
 */
data class StructureCost(
    val levelBase: Double = 2.0,
    val sizeBase: Double = 1.05,
    val lambda: Double = 0.1,
    val nodeWeight: Double = 1.0,
    override val sizeMeasure: SizeMeasure = SizeMeasure.LCA,
    val edgeWeight: Double = 0.0,
    val modularityWeight: Double = 1.0,
    val modularityBase: Double = 1.0,
    val resolution: Double = 2.0,
    val resolutionBase: Double = 0.25,
    /** Per distinct dependency between two groups: `dependencyWeight × levelBase^(level − 1)`; 0 turns it off. */
    val dependencyWeight: Double = 0.0,
    /** Per misplaced atom (a core class in a vendor module, a vendor's class in core or another vendor's). */
    val misplacedWeight: Double = 0.0,
    /** Per unit of reference weight from core to a vendor, or from a vendor to another. */
    val crossingWeight: Double = 0.0,
    /** Per distinct module dependency from core to a vendor, or between vendors (R006: a tiny vendor module core
     * depended on came out cheaper than leaving its classes in place). */
    val crossingArcWeight: Double = 0.0,
    /** Per distinct module dependency on an application, which nothing should depend on. */
    val applicationArcWeight: Double = 0.0,
    /** Per foreign entry point (a controller, a scheduler) an application drags into its context. */
    val foreignEntryWeight: Double = 0.0,
    /** Per class an application drags onto its classpath from the modules it depends on, transitively. */
    val draggedWeight: Double = 0.0,
    /** Per module a move creates: a new build module's own cost (build file, CI, publishing) (D078). */
    val newModuleWeight: Double = 0.0,
    /** Per vendor class in another vendor's module, on top of `misplacedWeight` (D086). */
    val foreignVendorWeight: Double = 0.0,
    /** Per class moved into another repository's module: a release and a version bump (D087). */
    val repositoryMoveWeight: Double = 0.0,
    /** Per copy another repository keeps of a class not in a module it imports (D093). */
    val copyTieWeight: Double = 0.0,
    /** Per library a group needs directly and lacks: a dependency to add to its build file (D099). */
    val missingLibraryWeight: Double = 0.0,
    /** Per extra module a split class's parts sit in: the refactoring a split is (M1, D101). */
    val classSplitWeight: Double = 0.0,
    /** Per class (caller or test) a split makes change, once the class is split (D102). */
    val splitScopeWeight: Double = 0.0,
    /** Per bean an application drags in, on top of `draggedWeight`: it joins the application's context (D085). */
    val draggedBeanWeight: Double = 0.0,
    /** Per megabyte (extracted) of external libraries an application's closure needs, each library once (L2). */
    val libraryMBWeight: Double = 0.0,
    /** Per application on a planned consumer's classpath, transitively (D067): another service's model and beans. */
    val consumerApplicationWeight: Double = 0.0,
    /** Per class a planned consumer reaches in an existing module it doesn't take (D068). */
    val consumerOutsideWeight: Double = 0.0,
    /** Per class a planned consumer reaches that needs a library or framework it lacks (D069). */
    val consumerForbiddenWeight: Double = 0.0,
    /** Per contract that left its API module, or class in an API module that isn't an interface or a DTO (Q43). */
    val contractWeight: Double = 0.0,
    /** Per change (a commit touching a class's file) times the test suites it reruns (D062). */
    val rebuildWeight: Double = 0.0,
    /** Per change to a module by a team other than its main one: Conway's law (D064). */
    val teamWeight: Double = 0.0,
    /** Per commit that changed two classes now in different modules: hidden coupling (D071). */
    val coChangeWeight: Double = 0.0,
    /** Per class referring to a class of its own package or one above it, the two in different modules (Q67). */
    val subtreeTieWeight: Double = 0.0,
    /** Per module a task's commits touch beyond the first: features cut by module bounds (D073). */
    val featureScatterWeight: Double = 0.0,
    /** Per class of the external libraries a module needs, transitively (D046). */
    val libraryWeight: Double = 0.0,
    /** Per annotation processor a module needs but doesn't declare (D046). */
    val processorWeight: Double = 0.0,
    /** Per module dependency on a cycle (D148, PY8): moves breaking a cycle win. */
    val cycleWeight: Double = 0.0,
    /** Per unit of weight of a reference going up the layer order (DM6, D153): each one, not each pair (M6). */
    val upwardWeight: Double = 0.0,
    /** Per file outside its start module (D155): a move must gain more than the review of the files it moves. */
    val displacedWeight: Double = 0.0,
    /**
     * Per file in a higher listed layer than it started in (D160): the owner's layer order says where a file stands;
     * a move up it was judged wrong 17 times of 21 on R095-R117. A plugin (no layer) is not a lift.
     */
    val liftedWeight: Double = 0.0,
    /** Per file in a module or package that forbids one of its imports (M10): the owner's roles, priced like a misplaced file. */
    val forbiddenImportWeight: Double = 0.0,
    /** Per class reading a table from outside its entity's module (ED1c, D177): coupling through the database. */
    val effectReadWeight: Double = 0.0,
    /** Per class writing a table from outside its entity's module (ED1c, D177): the article weighs a write twice a read. */
    val effectWriteWeight: Double = 0.0,
    /** Per module beyond the first holding one package's classes (D185): named modules (JPMS) refuse a split package. */
    val splitPackageWeight: Double = 0.0,
) : CostFunction {
    override fun edge(level: Int, size: Int): Double {
        if (level == 0 || edgeWeight == 0.0) return 0.0
        return edgeWeight * levelBase.pow(level) * sizeBase.pow(size)
    }

    override fun modularity(level: Int) = modularityWeight * modularityBase.pow(level - 1)

    /** `resolution × resolutionBase^(level − 1)`: a base below 1 gives higher levels a coarser scale. */
    override fun resolution(level: Int) = resolution * resolutionBase.pow(level - 1)

    override fun dependency(level: Int) = dependencyWeight * levelBase.pow(level - 1)

    override fun misplaced() = misplacedWeight

    override fun crossing() = crossingWeight

    override fun crossingArc() = crossingArcWeight

    override fun applicationArc() = applicationArcWeight

    override fun foreignEntry() = foreignEntryWeight

    override fun dragged() = draggedWeight

    override fun newModule() = newModuleWeight

    override fun foreignVendor() = foreignVendorWeight

    override fun repositoryMove() = repositoryMoveWeight

    override fun copyTie() = copyTieWeight

    override fun missingLibrary() = missingLibraryWeight

    override fun classSplit() = classSplitWeight

    override fun splitScope() = splitScopeWeight

    override fun draggedBean() = draggedBeanWeight

    override fun libraryMB() = libraryMBWeight

    override fun consumerApplication() = consumerApplicationWeight

    override fun consumerOutside() = consumerOutsideWeight

    override fun consumerForbidden() = consumerForbiddenWeight

    override fun contract() = contractWeight

    override fun rebuild() = rebuildWeight

    override fun team() = teamWeight

    override fun coChange() = coChangeWeight

    override fun subtreeTie() = subtreeTieWeight

    override fun featureScatter() = featureScatterWeight

    override fun library() = libraryWeight

    override fun processor() = processorWeight

    override fun cycle() = cycleWeight
    override fun upward() = upwardWeight
    override fun displaced() = displacedWeight
    override fun lifted() = liftedWeight
    override fun forbiddenImport() = forbiddenImportWeight
    override fun effectRead() = effectReadWeight
    override fun effectWrite() = effectWriteWeight
    override fun splitPackage() = splitPackageWeight

    override fun exposure(level: Int, exposed: Int) = lambda * levelBase.pow(level) * exposed

    override fun node(level: Int) = nodeWeight * levelBase.pow(level)
}
