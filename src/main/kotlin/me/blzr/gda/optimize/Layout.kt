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

    /**
     * Atoms by number, each edge's ends as numbers, and each atom's chain in an array (D133): counting an edge read two
     * maps per end, keyed by long class names, and that was the largest part of a step.
     */
    private val atomNames: Array<String> = atomGroup.keys.toTypedArray()
    private val atomIndex: Map<String, Int> = atomNames.withIndex().associate { it.value to it.index }
    private val edgeFrom = IntArray(edges.size) { atomIndex.getValue(edges[it].from.atom) }
    private val edgeTo = IntArray(edges.size) { atomIndex.getValue(edges[it].to.atom) }
    private val atomChains = arrayOfNulls<List<String>>(atomNames.size)

    private fun atomChain(atom: Int): List<String> = atomChains[atom] ?: chain(atomGroup.getValue(atomNames[atom])).also { atomChains[atom] = it }

    /** Per acyclic constraint level: the edges between each pair of groups there, kept as edges move (no scan per check). */
    private val edgeArcs: Map<Int, HashMap<Pair<String, String>, Int>> =
        problem.constraints.filterIsInstance<Constraint.AcyclicAt>().associate { it.level to HashMap() }

    private val size = mutableMapOf<String, Int>()

    /** External uses (tests) of each atom, by index into the problem's list. */
    private val usesOf: Map<String, List<Int>> = problem.externalUses.indices.groupBy { problem.externalUses[it].atom }

    /**
     * Per group above level 1, with SizeMeasure.JOINED only: the weight of the edges whose LCA it is, by the pair of its
     * children holding the two ends; they give the joined size.
     */
    private val weight = mutableMapOf<String, MutableMap<Pair<String, String>, Long>>()

    /** Per group: `W`, the sum of [weight]'s pairs, kept so a contribution needs no pass over the pairs. */
    private val weightSum = mutableMapOf<String, Long>()

    /** Levels whose dependencies cost something, and per level and arc (from group, to group) its weight. */
    private val arcLevels = (1 until problem.topLevel).filter {
        cost.dependency(it) != 0.0 ||
            (closureWeighed() && problem.applications?.level == it) ||
            (cost.rebuild() != 0.0 && problem.changes?.level == it)
    }.toSet()
    private val arcWeight = HashMap<Triple<Int, String, String>, Long>()
    private val arcCount = IntArray(problem.topLevel + 1)

    /** The part of each arc's weight that comes from tests' uses: no runtime dependency for the applications' reach. */
    private val testArcWeight = HashMap<Triple<Int, String, String>, Long>()

    /**
     * The runtime arcs at the applications' level (weight above its tests' part), kept in step with [arcWeight]: every
     * closure walks them, and rebuilding them from all arcs of all levels on each trial was most of a step's time.
     */
    private val runtimeNext = HashMap<String, HashSet<String>>()

    private fun refreshRuntimeArc(key: Triple<Int, String, String>) {
        if (key.first != problem.applications?.level) return
        val changed = if (arcWeight.getOrDefault(key, 0L) > testArcWeight.getOrDefault(key, 0L)) runtimeNext.getOrPut(key.second) { HashSet() }.add(key.third)
        else runtimeNext[key.second]?.let { arcs -> arcs.remove(key.third).also { if (arcs.isEmpty()) runtimeNext.remove(key.second) } } ?: false
        if (changed) dirty += key.second
    }

    /** The dependency term: the price of every distinct arc at every level that has one. */
    private fun dependencyCost() = arcLevels.sumOf { cost.dependency(it) * arcCount[it] }

    private val labels = problem.labels?.takeIf {
        cost.misplaced() != 0.0 || cost.crossing() != 0.0 || cost.crossingArc() != 0.0 || cost.foreignVendor() != 0.0
    }

    /** Labels of groups created by moves: those their atoms shared. */
    private val createdLabels = mutableMapOf<String, Set<String>>()
    private var misplacedAtoms = 0
    private var foreignVendorAtoms = 0

    private val repositories = problem.repositories?.takeIf { cost.repositoryMove() != 0.0 }

    /** The repositories whatever the weight: vendor bounds are the target's alone (D087). */
    private val repositoryModel = problem.repositories

    /** Modules moves created, by their repository: that of the atoms moved in first (D087). */
    private val createdRepository = HashMap<String, String>()
    private var foreignRepositoryAtoms = 0

    private fun repositoryOf(group: String): String =
        repositoryModel?.groupRepository?.get(group) ?: createdRepository[group].orEmpty()

    /** Whether [atom] sits in a module of another repository than its own; a copy leaving is a deletion (Q29). */
    private fun isForeignRepository(atom: String): Boolean {
        val repositories = repositories ?: return false
        val home = repositories.home[atom].orEmpty()
        val module = chain(atomGroup.getValue(atom))[repositories.level - 1]
        // A copy joining its original in a module its repository imports is a deletion, free; anywhere else it is a
        // move (R044: copy and original ended in two different published modules).
        val original = repositories.copyOf[atom]
        if (original != null && original in atomGroup && module == chain(atomGroup.getValue(original))[repositories.level - 1] &&
            module in repositories.published[home].orEmpty()
        ) return false
        return home != repositoryOf(module)
    }

    /** Per original: the repositories keeping a copy of it (D093). */
    private val tiesOf: Map<String, List<String>> =
        if (cost.copyTie() == 0.0) emptyMap() else repositoryModel?.ties.orEmpty().groupBy({ it.second }, { it.first })
    private var unsatisfiedTies = 0

    /** The copies of [atom] whose repository can't take it where it sits: not in a module it imports, nor a new one. */
    private fun unsatisfiedTies(atom: String): Int {
        val repositories = tiesOf[atom] ?: return 0
        val model = repositoryModel ?: return 0
        val module = chain(atomGroup.getValue(atom))[model.level - 1]
        if (module !in originalGroups) return 0
        return repositories.count { module !in model.published[it].orEmpty() }
    }

    /** New modules belong to the repository of the first atom moved in. */
    private fun repositoryCreated(created: List<String>, move: Relocate) {
        val repositories = repositoryModel ?: return
        if (created.isEmpty()) return
        val first = move.nodes.firstNotNullOfOrNull { atomsUnder(it, move.level).firstOrNull() } ?: return
        val home = repositories.home[first].orEmpty()
        created.filter { level[it] == repositories.level }.forEach { createdRepository[it] = home }
    }
    private var badWeight = 0L

    private val layers = problem.layers?.takeIf { cost.upward() != 0.0 || cost.lifted() != 0.0 }

    /** Layers of groups created by moves: the layer of the group their first atom left (D153). */
    private val createdLayer = HashMap<String, Int>()

    /** The weight of the references going up the layer order (DM6). */
    private var upwardRefs = 0L

    /** The level of the unit files move between, the modules' unless the problem says (M12). */
    private val unitLevel = problem.unitLevel ?: (problem.topLevel - 1)

    /** Each atom's module (its unit) at the start, for the displacement term (D155); empty when its weight is 0. */
    private val startModule: Map<String, String> = if (cost.displaced() == 0.0) emptyMap() else
        problem.atoms.mapValues { (_, group) -> startChain(group)[unitLevel - 1] }

    /** The atoms outside their start module: each one a file a move's pull request touches (D155). */
    private var displacedAtoms = 0

    private fun isDisplaced(atom: String): Boolean {
        val start = startModule[atom] ?: return false
        return chain(atomGroup.getValue(atom))[unitLevel - 1] != start
    }

    /** Each atom's listed layer at the start, for the lift term (D160); empty when its weight is 0. */
    private val startLayer: Map<String, Int> = if (cost.lifted() == 0.0) emptyMap() else problem.layers?.let { l ->
        problem.atoms.mapNotNull { (atom, group) -> l.groupLayer[startChain(group)[l.level - 1]]?.let { atom to it } }.toMap()
    }.orEmpty()

    /** The atoms in a higher listed layer than their start's (D160). */
    private var liftedAtoms = 0

    private fun isLifted(atom: String): Boolean {
        val start = startLayer[atom] ?: return false
        val layers = layers ?: return false
        val now = layerOf(chain(atomGroup.getValue(atom))[layers.level - 1])
        return now != Int.MAX_VALUE && now > start
    }

    /** [group]'s chain in the problem as given, before any move: the layout's own chains aren't built yet here. */
    private fun startChain(group: String): List<String> {
        val parents = problem.groups.associate { it.id to it.parent }
        return generateSequence(group) { parents[it] }.toList()
    }

    /** A module in no layer sits above them all (D153): nothing below may use it, and moving into it escapes nothing. */
    private fun layerOf(group: String): Int = layers?.groupLayer?.get(group) ?: createdLayer[group] ?: Int.MAX_VALUE

    /** Whether a reference from [source] to [target] (their chains) goes up the layer order. */
    private fun isUpward(source: List<String>, target: List<String>): Boolean {
        val layers = layers ?: return false
        return layerOf(target[layers.level - 1]) > layerOf(source[layers.level - 1])
    }

    /** New groups at the layered level take the layer of the group the move's first atom leaves. */
    private fun layerCreated(created: List<String>, move: Relocate) {
        val layers = layers ?: return
        if (created.isEmpty()) return
        val first = move.nodes.firstNotNullOfOrNull { atomsUnder(it, move.level).firstOrNull() } ?: return
        val layer = layerOf(chain(atomGroup.getValue(first))[layers.level - 1])
        created.filter { level[it] == layers.level }.forEach { createdLayer[it] = layer }
    }

    /**
     * Bad dependencies between labeled groups, by (from group, a vendor label of the target): a group depending on a
     * vendor counts once however many of the vendor's groups it reaches (R014: dropping one of three arcs to the same
     * vendor earned a full arc price while nothing was decoupled).
     */
    private val badArcWeight = HashMap<Pair<String, String>, Long>()

    /** Whether any term over the applications' closures costs something. */
    private fun closureWeighed() = cost.foreignEntry() != 0.0 || cost.dragged() != 0.0 || cost.consumerApplication() != 0.0 ||
        cost.consumerOutside() != 0.0 || cost.consumerForbidden() != 0.0 || cost.draggedBean() != 0.0 || cost.libraryMB() != 0.0

    /** Per group at the applications' level: its beans (D085). */
    private val beanCount = HashMap<String, HashMap<String, Int>>()

    /**
     * Per application: the atoms its own code reaches through class references, from its entry points (or, for a
     * planned consumer, the classes it takes). References don't change with moves and entry points don't move, so this
     * is computed once. A bean in it is one the application uses; only the others cost (D085, Q9).
     */
    private val usedBy: Map<String, Set<String>> by lazy {
        val apps = applications ?: return@lazy emptyMap()
        val next = edges.groupBy({ it.from.atom }, { it.to.atom })
        apps.groups.associateWith { app ->
            val own = apps.own(app)
            val roots = if (app in apps.consumers) problem.externalUses.filter { it.group == app }.map { it.atom }
            else apps.entryPoints.filter { it in atomGroup && chain(atomGroup.getValue(it))[apps.level - 1] in own }
            val seen = roots.toHashSet()
            val queue = ArrayDeque(roots)
            while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (seen.add(to)) queue += to
            seen
        }
    }

    /** Per group at the applications' level: the libraries its atoms need (transitively), with how many atoms (L2). */
    private val libraryNeed = HashMap<String, HashMap<String, Int>>()

    /** The weighed libraries by number, and their bytes: [libraryBits] holds a group's needed libraries as bits. */
    private val libraryIds: Map<String, Int> = problem.applications?.libraryBytes.orEmpty().keys.sorted().withIndex().associate { it.value to it.index }
    private val libraryBytesById = LongArray(libraryIds.size).also { bytes ->
        for ((lib, id) in libraryIds) bytes[id] = problem.applications!!.libraryBytes.getValue(lib)
    }

    /** Per group, the libraries [libraryNeed] counts above zero: a closure ORs them instead of merging name sets. */
    private val libraryBits = HashMap<String, java.util.BitSet>()

    /** An atom's libraries that weigh something: its own and their dependencies, with bytes known. */
    private val atomLibraries = HashMap<String, Set<String>>()

    private fun librariesOf(atom: String): Set<String> = atomLibraries.getOrPut(atom) {
        val apps = applications ?: return@getOrPut emptySet()
        val libs = problem.libraries ?: return@getOrPut emptySet()
        libs.atomArtifacts[atom].orEmpty().flatMapTo(HashSet()) { libs.closure(it) }.filterTo(HashSet()) { it in apps.libraryBytes }
    }

    private fun countLibraryNeed(atom: String, sign: Int) {
        val apps = applications ?: return
        if (cost.libraryMB() == 0.0 || apps.libraryBytes.isEmpty()) return
        val needed = librariesOf(atom)
        if (needed.isEmpty()) return
        val group = chain(atomGroup.getValue(atom))[apps.level - 1]
        val counts = libraryNeed.getOrPut(group) { HashMap() }
        for (lib in needed) {
            val now = counts.merge(lib, sign) { a, b -> (a + b).takeIf { it != 0 } }
            val id = libraryIds[lib] ?: continue
            if (now == null) libraryBits[group]?.clear(id) else if (now == sign && sign > 0) libraryBits.getOrPut(group) { java.util.BitSet(libraryIds.size) }.set(id)
        }
    }

    private fun countBeans(atom: String, sign: Int) {
        val apps = applications ?: return
        if (atom !in apps.beans) return
        val group = chain(atomGroup.getValue(atom))[apps.level - 1]
        for (app in apps.groups) if (atom !in usedBy[app].orEmpty()) beanCount.getOrPut(app) { HashMap() }.merge(group, sign, Int::plus)
    }

    private val applications = problem.applications?.takeIf { cost.applicationArc() != 0.0 || closureWeighed() }

    /** The groups the problem starts with: a consumer may always take a group a move created. */
    private val originalGroups = problem.groups.map { it.id }.toHashSet()

    /** Per consumer and group at the applications' level: the atoms the consumer can't load. */
    private val forbiddenSum = HashMap<String, HashMap<String, Int>>()

    private fun countForbidden(atom: String, sign: Int) {
        val apps = applications ?: return
        for ((consumer, atoms) in apps.consumerForbidden) if (atom in atoms) {
            forbiddenSum.getOrPut(consumer) { HashMap() }.merge(chain(atomGroup.getValue(atom))[apps.level - 1], sign, Int::plus)
        }
    }

    /** Dependencies on application groups: (from, to) → weight. */
    private val applicationArcWeight = HashMap<Pair<String, String>, Long>()

    private fun applicationCost(): Double {
        val reach = closures()
        return cost.applicationArc() * applicationArcWeight.size + cost.foreignEntry() * reach.foreign +
            cost.dragged() * reach.dragged + cost.draggedBean() * reach.beans + cost.consumerApplication() * reach.applications +
            cost.consumerOutside() * reach.outside + cost.consumerForbidden() * reach.forbidden + cost.libraryMB() * reach.libraryBytes / 1e6
    }

    /** Entry points per group at the applications' level; they rarely move (pinned), so recounted only when they do. */
    private var entryCounts: Map<String, Int>? = null

    /**
     * Over every application's transitive dependencies other than its own groups: the entry points it gets, and the
     * atoms it drags onto its classpath; and the applications planned consumers reach.
     */
    private data class Reach(
        val foreign: Int, val dragged: Long, val applications: Int, val outside: Long, val forbidden: Long, val beans: Long = 0L,
        /** The extracted bytes of the external libraries the application's closure (its own groups too) needs (L2). */
        val libraryBytes: Long = 0L,
    )

    private fun closures(): Reach = closuresByApp().values.fold(Reach(0, 0L, 0, 0L, 0L)) { sum, r ->
        Reach(sum.foreign + r.foreign, sum.dragged + r.dragged, sum.applications + r.applications, sum.outside + r.outside,
            sum.forbidden + r.forbidden, sum.beans + r.beans, sum.libraryBytes + r.libraryBytes)
    }

    /** What deleting stale declarations would take off the applications (Q86): libraries' bytes, classes, which ones. */
    data class Saving(val libraryBytes: Long, val dragged: Long, val applications: Set<String>)

    /**
     * Per stale declaration of the problem, what deleting it alone (the others kept) saves on the current layout; under
     * the key null, deleting them all. Nothing without declarations or a closure term.
     */
    fun staleSavings(): Map<Pair<String, String>?, Saving> {
        val declared = applications?.declaredArcs.orEmpty()
        if (declared.isEmpty()) return emptyMap()
        val base = closuresByApp(declared)
        if (base.isEmpty()) return emptyMap()
        fun saving(without: Set<Pair<String, String>>): Saving {
            val after = closuresByApp(declared - without)
            val gained = base.filter { (app, r) -> after[app].let { it != null && (it.libraryBytes < r.libraryBytes || it.dragged < r.dragged) } }
            return Saving(gained.entries.sumOf { (app, r) -> r.libraryBytes - after.getValue(app).libraryBytes },
                gained.entries.sumOf { (app, r) -> r.dragged - after.getValue(app).dragged }, gained.keys)
        }
        val result = LinkedHashMap<Pair<String, String>?, Saving>()
        for (arc in declared) result[arc] = saving(setOf(arc))
        result[null] = saving(declared)
        return result
    }

    /**
     * The closures of the layout at [reachVersion], with what each application reached ([seenCache]); [dirty]: the
     * groups a trial changed since (their arcs out, size, libraries, beans, entry points). A trial then recomputes only
     * the applications reaching a dirty group: most moves touch two modules few applications reach (D133).
     */
    private var reachVersion = -1L
    private var reachCache: Map<String, Reach> = emptyMap()
    private var seenCache: Map<String, Set<String>> = emptyMap()
    private val dirty = HashSet<String>()
    private var dirtyBase = -1L

    /** The application-level group of [atom], marked as changed by the move under way. */
    private fun markDirty(atom: String) {
        val apps = applications ?: return
        dirty += chain(atomGroup.getValue(atom))[apps.level - 1]
        compatStart[atom]?.let { dirty += it }
    }

    /** Each atom's module at the start, when moves keep compatibility (SL5, D196); empty otherwise. */
    private val compatStart: Map<String, String> = problem.applications?.takeIf { it.compatible }?.let { apps ->
        val parents = problem.groups.associate { it.id to it.parent }
        problem.atoms.mapValues { (_, group) -> generateSequence(group) { parents[it] }.toList()[apps.level - 1] }
    }.orEmpty()

    /** (start module, module now) → the atoms that left the first for the second: the compatibility edges (SL5). */
    private val compatArcs = HashMap<Pair<String, String>, Int>()

    private fun countCompat(atom: String, sign: Int) {
        val start = compatStart[atom] ?: return
        val now = chain(atomGroup.getValue(atom))[applications!!.level - 1]
        if (now == start) return
        compatArcs.merge(start to now, sign) { a, b -> (a + b).takeIf { it != 0 } }
    }

    /** [closures] per application, for the breakdown; [declared]: the stale declarations counted (default: the problem's). */
    private fun closuresByApp(declared: Set<Pair<String, String>>? = null): Map<String, Reach> {
        val apps = applications ?: return emptyMap()
        if (!closureWeighed()) return emptyMap()
        if (declared != null) return computeClosures(declared, null).first
        if (reachVersion == version) return reachCache
        if (reachVersion >= 0 && dirtyBase == reachVersion) {
            val stale = apps.groups.filterTo(HashSet()) { app -> seenCache[app]?.any { it in dirty } ?: true }
            return reachCache + computeClosures(apps.declaredArcs, stale).first
        }
        val (reach, seen) = computeClosures(apps.declaredArcs, null)
        reachCache = reach
        seenCache = seen
        reachVersion = version
        return reach
    }

    /** Each application's reach and the groups it reached, for the applications in [only] (all when null). */
    private fun computeClosures(declared: Set<Pair<String, String>>, only: Set<String>?): Pair<Map<String, Reach>, Map<String, Set<String>>> {
        val apps = applications!!
        val counts = entryCounts ?: apps.entryPoints.filter { it in atomGroup }
            .groupingBy { chain(atomGroup.getValue(it))[apps.level - 1] }.eachCount().also { entryCounts = it }
        // Runtime arcs only ([runtimeNext]): an arc held by tests' uses alone puts nothing on an application's classpath.
        // Stale declarations put their module on the classpath though no code needs it (Q86). A module a move empties
        // is deleted, its declarations with it: skipped by size, as a delta sees it before the group goes (R079 drifted).
        // A declaration used through its `api` exports holds while the code uses one of them (R079).
        val extra = HashMap<String, MutableList<String>>()
        val held = apps.reexportArcs.filter { (arc, via) -> runtimeNext[arc.first].orEmpty().any { it in via } }.keys
        for ((from, to) in declared + held + compatArcs.keys) if (size.getOrDefault(from, 0) > 0 && size.getOrDefault(to, 0) > 0) extra.getOrPut(from) { mutableListOf() } += to
        val result = HashMap<String, Reach>()
        val reachedBy = HashMap<String, Set<String>>()
        for (app in apps.groups) {
            if (app !in level || (only != null && app !in only)) continue
            var foreign = 0
            var dragged = 0L
            var reached = 0
            var outside = 0L
            var forbidden = 0L
            var beans = 0L
            // A wrapper depends on what it wraps whatever its code refers to: the runtime brings it in whole.
            val own = apps.own(app).filter { it in level }
            val seen = own.toHashSet()
            val queue = ArrayDeque(own)
            val libs = java.util.BitSet(libraryIds.size)
            for (group in own) libraryBits[group]?.let(libs::or)
            val allowed = apps.consumerModules[app]
            val consumer = app in apps.consumers || allowed != null
            val appBeans = beanCount[app]
            val appForbidden = forbiddenSum[app]
            fun visit(to: String) {
                if (!seen.add(to)) return
                queue += to
                foreign += counts[to] ?: 0
                dragged += size.getOrDefault(to, 0)
                beans += appBeans?.get(to) ?: 0
                libraryBits[to]?.let(libs::or)
                // Another repository's application is a consumer of what it may take (D087).
                if (!consumer) return
                if (to in apps.groups && (allowed == null || to !in allowed)) reached++
                if (allowed != null && to !in allowed && to in originalGroups) outside += size.getOrDefault(to, 0)
                forbidden += appForbidden?.get(to) ?: 0
            }
            while (queue.isNotEmpty()) {
                val from = queue.removeFirst()
                runtimeNext[from]?.forEach(::visit)
                extra[from]?.forEach(::visit)
            }
            var bytes = 0L
            var bit = libs.nextSetBit(0)
            while (bit >= 0) { bytes += libraryBytesById[bit]; bit = libs.nextSetBit(bit + 1) }
            result[app] = Reach(foreign, dragged, reached, outside, forbidden, beans, bytes)
            reachedBy[app] = seen
        }
        return result to reachedBy
    }

    /**
     * [total] by term, each named after its weight; the applications' terms also per application (`dragged :app`).
     * The terms without an application sum to [total]. So a run says what its cost is made of without an
     * investigation (R043).
     */
    fun breakdown(): Map<String, Double> {
        val t = terms()
        val result = linkedMapOf(
            "node" to t.node, "exposure" to t.exposure, "modularity" to t.modularity, "edge" to t.edge, "library" to t.libraries,
            "dependency" to dependencyCost(),
            "misplaced" to cost.misplaced() * misplacedAtoms, "foreignVendor" to cost.foreignVendor() * foreignVendorAtoms,
            "crossing" to cost.crossing() * badWeight, "crossingArc" to cost.crossingArc() * badArcWeight.size,
            "contract" to cost.contract() * misplacedContracts,
            "applicationArc" to cost.applicationArc() * applicationArcWeight.size,
        )
        val byApp = closuresByApp()
        val reach = closures()
        result["foreignEntry"] = cost.foreignEntry() * reach.foreign
        result["dragged"] = cost.dragged() * reach.dragged
        result["draggedBean"] = cost.draggedBean() * reach.beans
        result["consumerApplication"] = cost.consumerApplication() * reach.applications
        result["consumerOutside"] = cost.consumerOutside() * reach.outside
        result["consumerForbidden"] = cost.consumerForbidden() * reach.forbidden
        result["libraryMB"] = cost.libraryMB() * reach.libraryBytes / 1e6
        result["rebuild"] = rebuildCost()
        result["team"] = teamCost()
        result["coChange"] = cost.coChange() * coChangeSplit
        result["subtreeTie"] = cost.subtreeTie() * subtreeSplit
        result["featureScatter"] = cost.featureScatter() * scatter
        result["newModule"] = cost.newModule() * newModules()
        result["repositoryMove"] = cost.repositoryMove() * foreignRepositoryAtoms
        result["copyTie"] = cost.copyTie() * unsatisfiedTies
        result["classSplit"] = cost.classSplit() * splitScatter
        result["splitScope"] = cost.splitScope() * splitScopeSum
        result["cycle"] = cycleCost()
        result["upward"] = cost.upward() * upwardRefs
        result["displaced"] = cost.displaced() * displacedAtoms
        result["lifted"] = cost.lifted() * liftedAtoms
        result["forbiddenImport"] = cost.forbiddenImport() * forbiddenAtoms
        result["effectRead"] = cost.effectRead() * crossingReads
        result["effectWrite"] = cost.effectWrite() * crossingWrites
        result["splitPackage"] = cost.splitPackage() * splitPackages
        for ((app, r) in byApp.toSortedMap()) {
            result["foreignEntry $app"] = cost.foreignEntry() * r.foreign
            result["dragged $app"] = cost.dragged() * r.dragged
            result["draggedBean $app"] = cost.draggedBean() * r.beans
            result["consumerApplication $app"] = cost.consumerApplication() * r.applications
            result["consumerOutside $app"] = cost.consumerOutside() * r.outside
            result["consumerForbidden $app"] = cost.consumerForbidden() * r.forbidden
            result["libraryMB $app"] = cost.libraryMB() * r.libraryBytes / 1e6
        }
        return result
    }

    private fun groupLabels(group: String) = labels?.groupLabels?.get(group) ?: createdLabels[group].orEmpty()

    private fun atomLabels(atom: String) = labels?.atomLabels?.get(atom).orEmpty()

    private fun isMisplaced(atom: String): Boolean {
        val labels = labels ?: return false
        return !labels.belongs(groupLabels(chain(atomGroup.getValue(atom))[labels.level - 1]), atomLabels(atom))
    }

    /** A vendor's atom in a group labelled with other vendors only: worse than in core (D086, R031). */
    private fun isForeignVendor(atom: String): Boolean {
        val labels = labels ?: return false
        if (cost.foreignVendor() == 0.0) return false
        val own = atomLabels(atom)
        if (own.isEmpty()) return false
        val group = groupLabels(chain(atomGroup.getValue(atom))[labels.level - 1])
        return group.isNotEmpty() && group.none { it in own }
    }

    /** Whether the edge's ends sit in labeled groups whose dependency isn't fine. */
    private fun isBad(source: List<String>, target: List<String>): Boolean {
        val labels = labels ?: return false
        val from = source[labels.level - 1]
        val to = target[labels.level - 1]
        // Another repository depends on the target's published vendor modules by design (R043).
        if (repositoryModel != null && repositoryOf(from).isNotEmpty()) return false
        return from != to && !labels.mayDepend(groupLabels(from), groupLabels(to))
    }

    /** The target's labels the source may not depend on; "core" stands for an unlabeled target. */
    private fun badVendors(from: String, to: String): List<String> {
        val labels = labels ?: return emptyList()
        val source = groupLabels(from)
        val target = groupLabels(to)
        return target.filter { !labels.mayDepend(source, setOf(it)) }.ifEmpty { listOf("core") }
    }

    private val changes = problem.changes?.takeIf { cost.rebuild() != 0.0 }

    /** Per group at the changes' level: the summed change frequency of its atoms. */
    private val changeSum = HashMap<String, Long>()

    private fun countChanges(atom: String, sign: Int) {
        val changes = changes ?: return
        val frequency = changes.frequency[atom] ?: return
        changeSum.merge(chain(atomGroup.getValue(atom))[changes.level - 1], sign.toLong() * frequency, Long::plus)
    }

    /** Σ over groups of their changes × the test suites a change to them reruns. */
    private fun rebuildCost(): Double {
        val changes = changes ?: return 0.0
        val dependents = HashMap<String, MutableList<String>>()
        for ((key, _) in arcWeight) if (key.first == changes.level) dependents.getOrPut(key.third) { mutableListOf() } += key.second
        return cost.rebuild() * rerunWeighted(changeSum, dependents, changes.testGroups)
    }

    private val teams = problem.teams?.takeIf { cost.team() != 0.0 }

    /** Per group at the teams' level: commits per team. */
    private val teamSum = HashMap<String, HashMap<String, Double>>()

    private val coChanges = problem.coChanges?.takeIf { cost.coChange() != 0.0 }

    /** Per atom: the atoms it changed with, and how often. */
    private val coChangedWith: Map<String, List<Pair<String, Double>>> = coChanges?.pairs.orEmpty().entries
        .flatMap { (pair, commits) -> listOf(pair.first to (pair.second to commits), pair.second to (pair.first to commits)) }
        .groupBy({ it.first }, { it.second })

    private val subtreeTies = problem.subtreeTies?.takeIf { cost.subtreeTie() != 0.0 }

    /** Per atom: the atoms it is tied to in its package subtree, either way. */
    private val tiedWith: Map<String, List<String>> = subtreeTies?.pairs.orEmpty()
        .flatMap { (a, b) -> listOf(a to b, b to a) }.groupBy({ it.first }, { it.second })

    private val splits = problem.splits?.takeIf { cost.classSplit() != 0.0 || cost.splitScope() != 0.0 }

    /** Σ of the scopes of the classes split now (parts in two groups or more). */
    private var splitScopeSum = 0L

    /** Per part: its class (M1). */
    private val classOfPart: Map<String, String> = splits?.parts.orEmpty().flatMap { (cls, parts) -> parts.map { it to cls } }.toMap()

    /** Per split class: its parts per group at the splits' level. */
    private val splitGroups = HashMap<String, HashMap<String, Int>>()

    /** Σ over split classes of the groups their parts sit in beyond the first. */
    private var splitScatter = 0L

    private fun countSplit(atom: String, sign: Int) {
        val splits = splits ?: return
        val cls = classOfPart[atom] ?: return
        val groups = splitGroups.getOrPut(cls) { HashMap() }
        val wasSplit = groups.size > 1
        splitScatter -= maxOf(0, groups.size - 1)
        val group = chain(atomGroup.getValue(atom))[splits.level - 1]
        val count = (groups[group] ?: 0) + sign
        if (count == 0) groups.remove(group) else groups[group] = count
        splitScatter += maxOf(0, groups.size - 1)
        val isSplit = groups.size > 1
        if (wasSplit != isSplit) splitScopeSum += (if (isSplit) 1 else -1) * (splits.scope[cls] ?: 0).toLong()
    }

    private val features = problem.features?.takeIf { cost.featureScatter() != 0.0 }

    /** Per atom: the tasks that changed it. */
    private val tasksOf: Map<String, List<String>> = features?.tasks.orEmpty().entries
        .flatMap { (task, atoms) -> atoms.map { it to task } }.groupBy({ it.first }, { it.second })

    /** Per task: its atoms per group at the features' level. */
    private val taskGroups = HashMap<String, HashMap<String, Int>>()

    /** Σ over tasks of the groups each touches beyond its first. */
    private var scatter = 0L

    private fun countFeatures(atom: String, sign: Int) {
        val features = features ?: return
        val group = chain(atomGroup.getValue(atom))[features.level - 1]
        for (task in tasksOf[atom].orEmpty()) {
            val groups = taskGroups.getOrPut(task) { HashMap() }
            scatter -= maxOf(0, groups.size - 1)
            val count = (groups[group] ?: 0) + sign
            if (count == 0) groups.remove(group) else groups[group] = count
            scatter += maxOf(0, groups.size - 1)
        }
    }

    /** Commits changing two atoms in different groups at the co-change level. */
    private var coChangeSplit = 0.0

    /** Adds or removes the split pairs touching [moved], each pair once. */
    private fun countCoChanges(moved: Collection<String>, sign: Int) {
        val coChanges = coChanges ?: return
        val inMove = moved as? Set<String> ?: moved.toHashSet()
        for (atom in moved) for ((other, commits) in coChangedWith[atom].orEmpty()) {
            if (other in inMove && other < atom) continue
            if (other !in atomGroup) continue
            val apart = chain(atomGroup.getValue(atom))[coChanges.level - 1] != chain(atomGroup.getValue(other))[coChanges.level - 1]
            if (apart) coChangeSplit += sign * commits
        }
    }

    /** Subtree ties split between groups at their level. */
    private var subtreeSplit = 0

    /** Adds or removes the split ties touching [moved], each pair once. */
    private fun countSubtreeTies(moved: Collection<String>, sign: Int) {
        val ties = subtreeTies ?: return
        val inMove = moved as? Set<String> ?: moved.toHashSet()
        for (atom in moved) for (other in tiedWith[atom].orEmpty()) {
            if (other in inMove && other < atom) continue
            if (other !in atomGroup) continue
            if (chain(atomGroup.getValue(atom))[ties.level - 1] != chain(atomGroup.getValue(other))[ties.level - 1]) subtreeSplit += sign
        }
    }

    private fun subtreeSplitFromScratch(ties: SubtreeTies): Int = ties.pairs.count { (a, b) ->
        a in atomGroup && b in atomGroup && chain(atomGroup.getValue(a))[ties.level - 1] != chain(atomGroup.getValue(b))[ties.level - 1]
    }

    /**
     * Commits to atoms outside the modules their vendor label puts them in: all foreign, whoever made them (Q72,
     * D136). Ownership isn't vendor: a neutral class the vendor's team edits most moved into the vendor's module on the
     * team term alone (R079), crediting its commits as the module's own.
     */
    private var misplacedTeamCommits = 0.0

    private fun countTeams(atom: String, sign: Int) {
        val teams = teams ?: return
        val owners = teams.atomTeams[atom] ?: return
        if (isMisplaced(atom)) {
            misplacedTeamCommits += sign * owners.values.sum()
            return
        }
        val sums = teamSum.getOrPut(chain(atomGroup.getValue(atom))[teams.level - 1]) { HashMap() }
        for ((team, commits) in owners) sums.merge(team, sign * commits, Double::plus)
    }

    /** Σ over groups of the commits by teams other than the group's main one, plus the misplaced atoms' commits. */
    private fun teamCost(): Double {
        if (teams == null) return 0.0
        return cost.team() * (teamSum.values.sumOf { sums -> sums.values.sum() - (sums.values.maxOrNull() ?: 0.0) } + misplacedTeamCommits)
    }

    private val resourceEffects = problem.resourceEffects?.takeIf { cost.effectRead() != 0.0 || cost.effectWrite() != 0.0 }

    /** Per table, the atoms touching it and whether each writes; per entity atom, its tables (ED1c). */
    private val effectsOnTable: Map<String, List<Pair<String, Boolean>>> = resourceEffects?.effects.orEmpty()
        .flatMap { (atom, tables) -> tables.map { (table, write) -> table to (atom to write) } }.groupBy({ it.first }, { it.second })
    private val tablesOfEntity: Map<String, List<String>> = resourceEffects?.entity.orEmpty().entries.groupBy({ it.value }, { it.key })

    /** The crossing reads and writes: effects from another group than their table's entity's (ED1c). */
    private var crossingReads = 0
    private var crossingWrites = 0

    private fun crosses(atom: String, table: String): Boolean {
        val effects = resourceEffects ?: return false
        val entity = effects.entity[table]?.takeIf { it in atomGroup } ?: return false
        return chain(atomGroup.getValue(atom))[effects.level - 1] != chain(atomGroup.getValue(entity))[effects.level - 1]
    }

    /** The effects a move of [moved] can change: their own, and every effect on a table whose entity moves. */
    private fun effectsTouching(moved: Collection<String>): Set<Triple<String, String, Boolean>> {
        if (resourceEffects == null) return emptySet()
        val own = moved.flatMap { atom -> resourceEffects.effects[atom].orEmpty().map { (table, write) -> Triple(atom, table, write) } }
        val homes = moved.flatMap { tablesOfEntity[it].orEmpty() }.flatMap { table -> effectsOnTable[table].orEmpty().map { (atom, write) -> Triple(atom, table, write) } }
        return (own + homes).toSet()
    }

    private fun countEffects(effects: Collection<Triple<String, String, Boolean>>, sign: Int) {
        for ((atom, table, write) in effects) if (crosses(atom, table)) if (write) crossingWrites += sign else crossingReads += sign
    }

    private val splitModel = problem.splitPackages?.takeIf { cost.splitPackage() != 0.0 }

    /** Per package, the atoms it has in each group at the split model's level (D185). */
    private val packageGroups = HashMap<String, HashMap<String, Int>>()

    /** Modules beyond the first holding a package's atoms, summed over the packages. */
    private var splitPackages = 0

    private fun countPackage(atom: String, sign: Int) {
        val model = splitModel ?: return
        val pkg = model.packageOf[atom] ?: return
        val groups = packageGroups.getOrPut(pkg) { HashMap() }
        val before = maxOf(groups.size - 1, 0)
        val group = chain(atomGroup.getValue(atom))[model.level - 1]
        val n = (groups[group] ?: 0) + sign
        if (n == 0) groups.remove(group) else groups[group] = n
        splitPackages += maxOf(groups.size - 1, 0) - before
    }

    private val forbiddenImports = problem.forbiddenImports?.takeIf { cost.forbiddenImport() != 0.0 }

    /** The atoms in a group forbidding one of their imports (M10). */
    private var forbiddenAtoms = 0

    private fun isForbiddenImport(atom: String): Boolean {
        val forbidden = forbiddenImports ?: return false
        return forbidden.misplaced(atom, chain(atomGroup.getValue(atom))[forbidden.level - 1])
    }

    private val contracts = problem.contracts?.takeIf { cost.contract() != 0.0 }
    private var misplacedContracts = 0

    private fun isMisplacedContract(atom: String): Boolean {
        val contracts = contracts ?: return false
        return contracts.misplaced(atom, chain(atomGroup.getValue(atom))[contracts.level - 1])
    }

    private fun labelCost() =
        cost.misplaced() * misplacedAtoms + cost.foreignVendor() * foreignVendorAtoms + cost.crossing() * badWeight +
            cost.crossingArc() * badArcWeight.size

    private val libraries = problem.libraries?.takeIf { cost.library() != 0.0 || cost.processor() != 0.0 || cost.missingLibrary() != 0.0 }

    /** Per group at the library level: each library or processor → how many of its atoms need it. */
    private val libraryRefs = HashMap<String, HashMap<String, Int>>()
    private val processorRefs = HashMap<String, HashMap<String, Int>>()

    /** The missing closure size per group, cached until its set of libraries changes. */
    private val librarySize = HashMap<String, Long>()

    /** Per group, the libraries it lacks in any version (D099), cached like [librarySize]: a fifth of a step otherwise. */
    private val libraryMissing = HashMap<String, Int>()

    /** Per group, what it provides as `g:a` names: fixed for a group's life. */
    private val providedModules = HashMap<String, Set<String>>()

    /** The classpath of groups created by moves: what their first atoms' groups provided. */
    private val createdProvides = HashMap<String, Set<String>>()

    private fun provides(group: String): Set<String> =
        libraries?.groupProvides?.get(group) ?: createdProvides[group].orEmpty()

    private fun libraryGroup(atom: String) = chain(atomGroup.getValue(atom))[libraries!!.level - 1]

    /** Adds ([sign] = +1) or removes (-1) [atom]'s libraries and processors from the group holding it. */
    private fun countLibraries(atom: String, sign: Int) {
        val libraries = libraries ?: return
        val group = libraryGroup(atom)
        fun count(refs: HashMap<String, HashMap<String, Int>>, items: Set<String>, onChange: () -> Unit) {
            if (items.isEmpty()) return
            val counts = refs.getOrPut(group) { HashMap() }
            for (item in items) {
                val old = counts.getOrDefault(item, 0)
                val new = old + sign
                if (new == 0) counts.remove(item) else counts[item] = new
                if ((old == 0) != (new == 0)) onChange()
            }
        }
        count(libraryRefs, libraries.atomArtifacts[atom].orEmpty()) { librarySize.remove(group); libraryMissing.remove(group) }
        count(processorRefs, libraries.atomProcessors[atom].orEmpty()) {}
    }

    /** The library term of [group]: the size of its libraries' closure, and the processors it lacks. */
    private fun libraryCost(group: String): Double {
        val libraries = libraries ?: return 0.0
        if (level[group] != libraries.level) return 0.0
        val size = librarySize.getOrPut(group) { libraries.missingSize(libraryRefs[group]?.keys.orEmpty(), provides(group)) }
        val direct = libraryRefs[group]?.keys.orEmpty()
        val missing = if (cost.missingLibrary() == 0.0) 0 else libraryMissing.getOrPut(group) {
            libraries.missingCountOf(direct, providedModules.getOrPut(group) { libraries.modulesOf(provides(group)) })
        }
        return cost.library() * size + cost.processor() * libraries.missing(group, processorRefs[group]?.keys.orEmpty()) +
            cost.missingLibrary() * missing
    }

    /** Modules (groups one level under the root) that moves created (D078). */
    private fun newModules(): Int =
        // Non-empty only: a move creates its target before it moves anything in, and a delta spans the move alone.
        if (cost.newModule() == 0.0) 0 else level.count { (group, groupLevel) ->
            groupLevel == problem.topLevel - 1 && group !in originalGroups && size.getOrDefault(group, 0) > 0
        }

    /**
     * The level the cycle term counts dependencies at: a unit the problem names (M12: packages of a one-module build,
     * whose module level the acyclic constraint holds anyway), else the acyclic constraint's, else the modules'.
     */
    private val cycleLevel = problem.unitLevel
        ?: problem.constraints.filterIsInstance<Constraint.AcyclicAt>().firstOrNull()?.level ?: unitLevel

    /** The cycle term (D148, PY8): its weight per module dependency on a cycle. */
    private fun cycleCost(): Double = if (cost.cycle() == 0.0) 0.0 else cost.cycle() * cyclicArcs(cycleLevel)

    /** The global terms: those not owned by one group. */
    private fun globalCost() =
        dependencyCost() + labelCost() + applicationCost() + cost.contract() * misplacedContracts + rebuildCost() + teamCost() +
        cost.coChange() * coChangeSplit + cost.subtreeTie() * subtreeSplit + cost.featureScatter() * scatter + cost.newModule() * newModules() +
        cost.repositoryMove() * foreignRepositoryAtoms + cost.copyTie() * unsatisfiedTies + cost.classSplit() * splitScatter + cost.splitScope() * splitScopeSum +
        cycleCost() + cost.upward() * upwardRefs + cost.displaced() * displacedAtoms + cost.lifted() * liftedAtoms +
        cost.forbiddenImport() * forbiddenAtoms + cost.effectRead() * crossingReads + cost.effectWrite() * crossingWrites +
        cost.splitPackage() * splitPackages

    /** [chain] per group; cleared whenever a group's parent changes, a group is created or one is removed. */
    private val chains = HashMap<String, List<String>>()

    /** For the modularity term, in pulls (SL6): the total, each atom's out- and in-pull, and per group their sums and
     * the pull of every edge inside it. A pull is an edge's weight unless it points at a utility, so integer sums. */
    private val totalWeight = edges.sumOf { it.pull }
    private val outWeight = edges.groupBy { it.from.atom }.mapValues { (_, e) -> e.sumOf { it.pull } }
    private val inWeight = edges.groupBy { it.to.atom }.mapValues { (_, e) -> e.sumOf { it.pull } }
    private val groupOut = mutableMapOf<String, Double>()
    private val groupIn = mutableMapOf<String, Double>()
    private val inside = mutableMapOf<String, Double>()

    /** Per group: each element inside it → the number of edges reaching it from outside the group. */
    private val inbound = mutableMapOf<String, MutableMap<Any, Int>>()

    /** The atoms' own terms (node cost and interface): they depend on no group, so no move changes them. */
    private val atomCost = atoms.size * cost.node(0) + edges.filter { !it.compileOnly }
        .groupBy { it.to.atom }
        .values.sumOf { atomEdges -> cost.exposure(0, atomEdges.map { key(0, it.to) }.toSet().size) }

    var total: Double
        private set

    init {
        for ((atom, group) in atomGroup) {
            chain(group).forEach { size.merge(it, 1, Int::plus) }
            addDegrees(atom, 0, group, +1)
        }
        edges.indices.forEach { count(it, +1) }
        problem.externalUses.indices.forEach { countUse(it, +1) }
        misplacedAtoms = atomGroup.keys.count(::isMisplaced)
        foreignVendorAtoms = atomGroup.keys.count(::isForeignVendor)
        foreignRepositoryAtoms = atomGroup.keys.count(::isForeignRepository)
        unsatisfiedTies = tiesOf.keys.filter { it in atomGroup }.sumOf(::unsatisfiedTies)
        misplacedContracts = atomGroup.keys.count(::isMisplacedContract)
        forbiddenAtoms = atomGroup.keys.count(::isForbiddenImport)
        countEffects(effectsTouching(atomGroup.keys), +1)
        atomGroup.keys.forEach { countPackage(it, +1) }
        atomGroup.keys.forEach { countChanges(it, +1) }
        atomGroup.keys.forEach { countTeams(it, +1) }
        atomGroup.keys.forEach { countFeatures(it, +1) }
        atomGroup.keys.forEach { countSplit(it, +1) }
        if (coChanges != null) coChangeSplit = coChanges.pairs.entries.sumOf { (pair, commits) ->
            if (pair.first !in atomGroup || pair.second !in atomGroup) 0.0
            else if (chain(atomGroup.getValue(pair.first))[coChanges.level - 1] != chain(atomGroup.getValue(pair.second))[coChanges.level - 1]) commits
            else 0.0
        }
        if (subtreeTies != null) subtreeSplit = subtreeSplitFromScratch(subtreeTies)
        atomGroup.keys.forEach { countForbidden(it, +1) }
        atomGroup.keys.forEach { countBeans(it, +1) }
        atomGroup.keys.forEach { countLibraryNeed(it, +1) }
        if (libraries != null) atomGroup.keys.forEach { countLibraries(it, +1) }
        total = atomCost + level.keys.sumOf(::contribution) + globalCost()
    }

    fun parentOf(node: String, nodeLevel: Int): String =
        if (nodeLevel == 0) atomGroup.getValue(node) else checkNotNull(parent.getValue(node)) { "$node is the root" }

    fun parentOfGroup(group: String): String? = parent.getValue(group)

    fun groupsAt(groupLevel: Int): List<String> = level.filterValues { it == groupLevel }.keys.toList()

    fun assignment(): Map<String, String> = atomGroup.toMap()

    /** The group at [groupLevel] ≥ 1 holding [atom]. */
    fun ancestorOf(atom: String, groupLevel: Int): String = chain(atomGroup.getValue(atom))[groupLevel - 1]

    /** The atoms inside [node] at [nodeLevel]: the atom itself at level 0. */
    fun atomsIn(node: String, nodeLevel: Int): List<String> = atomsUnder(node, nodeLevel)

    /** [total] split by term; the parts sum to it. */
    data class Terms(
        val node: Double,
        val exposure: Double,
        val modularity: Double,
        val edge: Double,
        val dependency: Double = 0.0,
        val labels: Double = 0.0,
        val libraries: Double = 0.0,
        /** The parts of [dependency], by term, for the report (Q13): what drove a move. */
        val parts: Map<String, Double> = emptyMap(),
    )

    fun terms(): Terms {
        val atomNodes = atoms.size * cost.node(0)
        var node = atomNodes
        var exposure = atomCost - atomNodes
        var modularity = 0.0
        var edge = 0.0
        var library = 0.0
        for ((group, groupLevel) in level) {
            val groupSize = size.getOrDefault(group, 0)
            if (groupSize == 0) continue
            library += libraryCost(group)
            node += cost.node(groupLevel)
            exposure += cost.exposure(groupLevel, inbound[group]?.size ?: 0)
            modularity -= modularityGain(groupLevel, inside.getOrDefault(group, 0.0), groupOut.getOrDefault(group, 0.0),
                groupIn.getOrDefault(group, 0.0))
            val sum = weightSum.getOrDefault(group, 0L)
            if (sum != 0L) edge += contribution(group) - cost.node(groupLevel) - libraryCost(group) -
                cost.exposure(groupLevel, inbound[group]?.size ?: 0) +
                modularityGain(groupLevel, inside.getOrDefault(group, 0.0), groupOut.getOrDefault(group, 0.0),
                    groupIn.getOrDefault(group, 0.0))
        }
        val parts = linkedMapOf(
            "module dependencies" to dependencyCost(),
            "applications" to applicationCost(),
            "rebuild" to rebuildCost(),
            "teams" to teamCost(),
            "co-change" to cost.coChange() * coChangeSplit,
            "subtree ties" to cost.subtreeTie() * subtreeSplit,
            "tasks" to cost.featureScatter() * scatter,
            "new modules" to cost.newModule() * newModules(),
            "repositories" to cost.repositoryMove() * foreignRepositoryAtoms,
            "copy ties" to cost.copyTie() * unsatisfiedTies,
            "class splits" to cost.classSplit() * splitScatter + cost.splitScope() * splitScopeSum,
            "module cycles" to cycleCost(),
            "upward references" to cost.upward() * upwardRefs,
            "displaced files" to cost.displaced() * displacedAtoms,
            "lifted files" to cost.lifted() * liftedAtoms,
            "forbidden imports" to cost.forbiddenImport() * forbiddenAtoms,
            "table effects" to cost.effectRead() * crossingReads + cost.effectWrite() * crossingWrites,
            "split packages" to cost.splitPackage() * splitPackages,
        )
        return Terms(node, exposure, modularity, edge, parts.values.sum(), labelCost() + cost.contract() * misplacedContracts, library, parts)
    }

    fun groups(): List<Group> = level.map { (id, groupLevel) -> Group(id, groupLevel, parent.getValue(id)) }

    /** Makes [move]; groups it empties are removed. */
    fun apply(move: Relocate): ScoredMove {
        validate(move)
        val from = move.nodes.associateWith { parentOf(it, move.level) }
        val (to, created) = resolve(move.target, move.level + 1)
        labelCreated(created, move)
        layerCreated(created, move)
        provideCreated(created, move)
        repositoryCreated(created, move)
        val delta = rehang(move.nodes.associateWith { to }, move.level)
        val removed = removeEmptied(from.values.toSet())
        version = ++versions
        return ScoredMove(move, move.nodes, move.level, from, to, created, removed, delta)
    }

    /** The change in each [breakdown] term that [move] would make; the layout is left as it was. */
    fun breakdownDelta(move: Relocate): Map<String, Double> {
        val before = breakdown()
        val after = trial(move) { breakdown() }
        return (before.keys + after.keys).associateWith { (after[it] ?: 0.0) - (before[it] ?: 0.0) }.filterValues { kotlin.math.abs(it) >= 0.5 }
    }

    /** The change in [total] that [move] would make; the layout is left as it was. */
    fun delta(move: Relocate): Double = trial(move) { it }

    private val frozen = problem.constraints.filterIsInstance<Constraint.Frozen>().flatMap { it.groups }.toSet()
    private val pinned = problem.constraints.filterIsInstance<Constraint.Pinned>()

    /** Whether [node] may move at all: not pinned, not holding a pinned node, not inside or holding frozen code. */
    fun isMovable(node: String, nodeLevel: Int): Boolean {
        if (pinned.any { movesPinned(node, nodeLevel, it) }) return false
        if (frozen.isEmpty()) return true
        if (chain(parentOf(node, nodeLevel)).any { it in frozen }) return false
        return nodeLevel == 0 || (node !in frozen && level.keys.none { it in frozen && node in chain(it) })
    }

    /** Whether nodes may move into [group]: it is not frozen nor inside frozen code. */
    fun isOpen(group: String): Boolean = frozen.isEmpty() || chain(group).none { it in frozen }

    /** Whether [move] keeps every constraint of the problem. */
    fun allows(move: Relocate): Boolean = problem.constraints.all { constraint ->
        when (constraint) {
            is Constraint.Frozen -> move.nodes.all { isMovable(it, move.level) } && targetIsOpen(move.target)
            is Constraint.Pinned -> move.nodes.none { movesPinned(it, move.level, constraint) }
            // The graph between groups of a level changes only when nodes below that level change parents.
            is Constraint.AcyclicAt -> move.level >= constraint.level || when {
                constraint.tolerateExisting -> trial(move) { cyclicArcs(constraint.level) } <= cyclicArcs(constraint.level)
                else -> trial(move) { isAcyclicAt(constraint.level) }
            }
        }
    }

    /** New groups at the library level start with the classpath of the groups the moved atoms came from. */
    private fun provideCreated(created: List<String>, move: Relocate) {
        val libraries = libraries ?: return
        if (created.isEmpty()) return
        val sources = move.nodes.flatMap { atomsUnder(it, move.level) }.map(::libraryGroup).toSet()
        val inherited = sources.flatMapTo(HashSet()) { provides(it) }
        created.filter { level[it] == libraries.level }.forEach { createdProvides[it] = inherited }
    }

    /** New groups take the labels the moved atoms share, or none when they differ. */
    private fun labelCreated(created: List<String>, move: Relocate) {
        if (labels == null || created.isEmpty()) return
        val shared = move.nodes.flatMap { atomsUnder(it, move.level) }.map(::atomLabels).distinct().singleOrNull().orEmpty()
        if (shared.isNotEmpty()) created.forEach { createdLabels[it] = shared }
    }

    private fun targetIsOpen(target: Target): Boolean = when (target) {
        is Target.Existing -> isOpen(target.id)
        is Target.New -> targetIsOpen(target.under)
    }

    /** The cycle the current layout already has, as `a → b → a` with the class edge closing each arc, or null. */
    fun cycle(): String? {
        for (constraint in problem.constraints.filterIsInstance<Constraint.AcyclicAt>()) {
            val path = cycleAt(constraint.level) ?: continue
            val arcs = path.zipWithNext().joinToString("; ") { (from, to) ->
                val edge = edges.first { chain(atomGroup.getValue(it.from.atom))[constraint.level - 1] == from && chain(atomGroup.getValue(it.to.atom))[constraint.level - 1] == to }
                "$from → $to (${edge.from.atom} → ${edge.to.atom})"
            }
            return arcs
        }
        return null
    }

    /** Whether the current layout keeps every constraint; pinned and frozen nodes trivially do. */
    fun satisfiesConstraints(): Boolean = problem.constraints
        .filterIsInstance<Constraint.AcyclicAt>()
        .all { it.tolerateExisting || isAcyclicAt(it.level) }

    /** The groups of [arcLevel] on a cycle, each strongly connected set sorted, the largest first (D148). */
    fun cyclicGroups(arcLevel: Int): List<List<String>> =
        PackageCycles.components(arcsAt(arcLevel)).filter { it.size > 1 }.map { it.sorted() }.sortedBy { -it.size }

    /** [total] computed from nothing but the problem and the current hierarchy; for checking the counters. */
    fun costFromScratch(): Double {
        val inside = level.keys.associateWith { mutableSetOf<String>() }
        for ((atom, group) in atomGroup) chain(group).forEach { inside.getValue(it) += atom }

        /** The atoms of the group at [groupLevel] holding [atom], or 1 for the atom itself. */
        fun sizeAround(atom: String, groupLevel: Int): Int {
            if (groupLevel == 0) return 1
            return inside.entries.single { (group, atoms) -> level[group] == groupLevel && atom in atoms }.value.size
        }

        var result = atomCost + cost.contract() * atomGroup.keys.count(::isMisplacedContract) + cost.newModule() * newModules() +
            cost.repositoryMove() * atomGroup.keys.count(::isForeignRepository) +
            cost.copyTie() * tiesOf.keys.filter { it in atomGroup }.sumOf(::unsatisfiedTies)
        /** Every arc at [arcLevel], from edges and from external uses (tests' uses unless [runtime]). */
        fun arcsAt(arcLevel: Int, runtime: Boolean = false): Set<Pair<String, String>> {
            val fromEdges = edges.map { chain(atomGroup.getValue(it.from.atom))[arcLevel - 1] to chain(atomGroup.getValue(it.to.atom))[arcLevel - 1] }
            val fromUses = problem.externalUses.filter { !(runtime && it.test) }.mapNotNull { use ->
                val groupLevel = level[use.group] ?: return@mapNotNull null
                if (arcLevel < groupLevel) return@mapNotNull null
                chain(use.group)[arcLevel - groupLevel] to chain(atomGroup.getValue(use.atom))[arcLevel - 1]
            }
            return (fromEdges + fromUses).filter { (from, to) -> from != to }.toSet()
        }
        for (arcLevel in arcLevels) result += cost.dependency(arcLevel) * arcsAt(arcLevel).size
        // The cycle term from the edges alone (tests' uses don't make modules import each other), D148.
        if (cost.cycle() != 0.0) {
            val arcs = edges.map { chain(atomGroup.getValue(it.from.atom))[cycleLevel - 1] to chain(atomGroup.getValue(it.to.atom))[cycleLevel - 1] }
                .filter { (from, to) -> from != to }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
            result += cost.cycle() * cyclicCount(arcs)
        }
        // The atoms outside their start module (D155).
        result += cost.displaced() * atomGroup.keys.count(::isDisplaced)
        // The atoms lifted up the layer order (D160).
        result += cost.lifted() * atomGroup.keys.count(::isLifted)
        // The atoms in a group forbidding one of their imports (M10).
        result += cost.forbiddenImport() * atomGroup.keys.count(::isForbiddenImport)
        // The table effects crossing their entity's group (ED1c).
        resourceEffects?.effects?.forEach { (atom, tables) ->
            if (atom in atomGroup) for ((table, write) in tables) if (crosses(atom, table)) result += if (write) cost.effectWrite() else cost.effectRead()
        }
        // The packages split over modules (D185).
        splitModel?.let { model ->
            result += cost.splitPackage() * atomGroup.keys.filter { it in model.packageOf }
                .groupBy({ model.packageOf.getValue(it) }, { chain(atomGroup.getValue(it))[model.level - 1] })
                .values.sumOf { groups -> groups.toSet().size - 1 }
        }
        // The references going up the layer order, each edge by its ends' layers (DM6).
        if (layers != null) result += cost.upward() * edges
            .filter { !it.compileOnly && isUpward(chain(atomGroup.getValue(it.from.atom)), chain(atomGroup.getValue(it.to.atom))) }
            .sumOf { it.weight.toLong() }
        splits?.let { sp ->
            for ((cls, parts) in sp.parts) {
                val groups = parts.filter { it in atomGroup }.map { chain(atomGroup.getValue(it))[sp.level - 1] }.toSet().size
                result += cost.classSplit() * maxOf(0, groups - 1)
                if (groups > 1) result += cost.splitScope() * (sp.scope[cls] ?: 0)
            }
        }
        features?.let { f ->
            result += cost.featureScatter() * f.tasks.values.sumOf { atoms ->
                maxOf(0, atoms.filter { it in atomGroup }.map { chain(atomGroup.getValue(it))[f.level - 1] }.toSet().size - 1).toLong()
            }
        }
        coChanges?.let { c ->
            result += cost.coChange() * c.pairs.entries.sumOf { (pair, commits) ->
                if (pair.first !in atomGroup || pair.second !in atomGroup) 0.0
                else if (chain(atomGroup.getValue(pair.first))[c.level - 1] != chain(atomGroup.getValue(pair.second))[c.level - 1]) commits
                else 0.0
            }
        }
        subtreeTies?.let { result += cost.subtreeTie() * subtreeSplitFromScratch(it) }
        teams?.let { t ->
            val sums = HashMap<String, HashMap<String, Double>>()
            var misplaced = 0.0
            for ((atom, owners) in t.atomTeams) {
                if (atom !in atomGroup) continue
                if (isMisplaced(atom)) { misplaced += owners.values.sum(); continue }
                val group = sums.getOrPut(chain(atomGroup.getValue(atom))[t.level - 1]) { HashMap() }
                for ((team, commits) in owners) group.merge(team, commits, Double::plus)
            }
            result += cost.team() * (sums.values.sumOf { it.values.sum() - (it.values.maxOrNull() ?: 0.0) } + misplaced)
        }
        changes?.let { ch ->
            val sums = HashMap<String, Long>()
            for ((atom, frequency) in ch.frequency) {
                if (atom in atomGroup) sums.merge(chain(atomGroup.getValue(atom))[ch.level - 1], frequency.toLong(), Long::plus)
            }
            val dependents = arcsAt(ch.level).groupBy({ it.second }, { it.first }).mapValues { it.value.toMutableList() }
            result += cost.rebuild() * rerunWeighted(sums, HashMap(dependents), ch.testGroups)
        }
        applications?.let { apps ->
            val moduleArcs = edges.map { chain(atomGroup.getValue(it.from.atom))[apps.level - 1] to chain(atomGroup.getValue(it.to.atom))[apps.level - 1] }
                .filter { (from, to) -> from != to }.toSet()
            val allModuleArcs = if (apps.level in arcLevels) arcsAt(apps.level, runtime = true) else moduleArcs
            result += cost.applicationArc() * moduleArcs.count { arc -> arc.second in apps.groups && arc !in apps.wraps }
            val counts = apps.entryPoints.filter { it in atomGroup }.groupingBy { chain(atomGroup.getValue(it))[apps.level - 1] }.eachCount()
            // Stale declarations between non-empty modules (Q86), as in closuresByApp.
            val references = allModuleArcs.groupBy({ it.first }, { it.second })
            val held = apps.reexportArcs.filter { (arc, via) -> references[arc.first].orEmpty().any { it in via } }.keys
            val compat = compatStart.mapNotNull { (atom, start) -> (start to chain(atomGroup.getValue(atom))[apps.level - 1]).takeIf { it.first != it.second } }
            val declared = (apps.declaredArcs + held + compat).filter { (from, to) -> inside[from].orEmpty().isNotEmpty() && inside[to].orEmpty().isNotEmpty() }
            val next = (allModuleArcs + declared).groupBy({ it.first }, { it.second })
            var foreign = 0
            var dragged = 0L
            var reached = 0
            var outside = 0L
            var forbidden = 0L
            var beans = 0L
            var libraryBytes = 0L
            for (app in apps.groups.filter { it in level }) {
                val own = apps.own(app).filter { it in level }
                val seen = own.toMutableSet()
                val queue = ArrayDeque(own)
                while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (seen.add(to)) {
                    queue += to
                    foreign += counts[to] ?: 0
                    dragged += inside.getValue(to).size
                    beans += inside.getValue(to).count { it in apps.beans && it !in usedBy[app].orEmpty() }
                    val allowed = apps.consumerModules[app]
                    if (app !in apps.consumers && allowed == null) continue
                    if (to in apps.groups && (allowed == null || to !in allowed)) reached++
                    if (allowed != null && to !in allowed && to in problem.groups.map { it.id }) outside += inside.getValue(to).size
                    val cannot = apps.consumerForbidden[app].orEmpty()
                    forbidden += inside.getValue(to).count { it in cannot }
                }
            }
            if (cost.libraryMB() != 0.0) for (app in apps.groups.filter { it in level }) {
                val own = apps.own(app).filter { it in level }
                val reach = own.toMutableSet()
                val queue = ArrayDeque(own)
                while (queue.isNotEmpty()) for (to in next[queue.removeFirst()].orEmpty()) if (reach.add(to)) queue += to
                libraryBytes += reach.flatMap { inside[it].orEmpty() }.flatMapTo(HashSet()) { librariesOf(it) }.sumOf { apps.libraryBytes[it] ?: 0L }
            }
            result += cost.foreignEntry() * foreign + cost.dragged() * dragged + cost.draggedBean() * beans + cost.consumerApplication() * reached +
                cost.consumerOutside() * outside + cost.consumerForbidden() * forbidden + cost.libraryMB() * libraryBytes / 1e6
        }
        if (labels != null) {
            result += cost.misplaced() * atomGroup.keys.count(::isMisplaced) + cost.foreignVendor() * atomGroup.keys.count(::isForeignVendor)
            val bad = edges.filter { isBad(chain(atomGroup.getValue(it.from.atom)), chain(atomGroup.getValue(it.to.atom))) }
            result += cost.crossing() * bad.filter { !it.compileOnly }.sumOf { it.weight.toLong() }
            result += cost.crossingArc() * bad.flatMap {
                val from = chain(atomGroup.getValue(it.from.atom))[labels.level - 1]
                badVendors(from, chain(atomGroup.getValue(it.to.atom))[labels.level - 1]).map { vendor -> from to vendor }
            }.toSet().size
        }
        for (edge in edges) {
            if (edge.compileOnly) continue
            val (a, b) = edge.from.atom to edge.to.atom
            val (lca, atoms) = inside.entries.filter { a in it.value && b in it.value }.minBy { level.getValue(it.key) }
            val lcaLevel = level.getValue(lca)
            val edgeSize = when (cost.sizeMeasure) {
                SizeMeasure.LCA -> atoms.size
                SizeMeasure.JOINED -> sizeAround(a, lcaLevel - 1) + sizeAround(b, lcaLevel - 1)
            }
            result += edge.weight * cost.edge(lcaLevel, edgeSize)
        }
        for ((group, groupLevel) in level) {
            val atoms = inside.getValue(group)
            if (atoms.isEmpty()) continue
            val exposed = edges
                .filter { !it.compileOnly && it.to.atom in atoms && it.from.atom !in atoms }
                .map { key(groupLevel, it.to) }.toSet().size
            result += cost.exposure(groupLevel, exposed) + cost.node(groupLevel)
            val libraries = libraries
            if (libraries != null && groupLevel == libraries.level) {
                val direct = atoms.flatMapTo(HashSet()) { libraries.atomArtifacts[it].orEmpty() }
                val needed = atoms.flatMapTo(HashSet()) { libraries.atomProcessors[it].orEmpty() }
                result += cost.library() * libraries.missingSize(direct, provides(group)) +
                    cost.processor() * libraries.missing(group, needed) + cost.missingLibrary() * libraries.missingCount(direct, provides(group))
            }
            val insideWeight = edges.filter { it.from.atom in atoms && it.to.atom in atoms }.sumOf { it.pull }
            result -= modularityGain(groupLevel, insideWeight, atoms.sumOf { outWeight[it] ?: 0.0 },
                atoms.sumOf { inWeight[it] ?: 0.0 })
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
        val versionBefore = version
        val (to, created) = resolve(move.target, move.level + 1)
        labelCreated(created, move)
        layerCreated(created, move)
        provideCreated(created, move)
        repositoryCreated(created, move)
        // A new group may change the global terms before anything moves into it: not the cached version.
        if (created.isNotEmpty()) version = ++versions
        val delta = rehang(move.nodes.associateWith { to }, move.level)
        try {
            return inspect(delta)
        } finally {
            rehang(from, move.level, score = false)
            created.asReversed().forEach(::deleteGroup)
            total = totalBefore
            version = versionBefore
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
            clearChains()
            id to created + id
        }
    }

    /** Moves each node to its new parent in [placement]; returns the change in [total]. */
    /**
     * The layout's version, bumped by every change: [globalCost] is cached for the version it was computed on. A trial
     * restores the version with the layout, so the next trial's "before" comes from the cache (the global terms walk
     * every application's closure, and a trial used to compute them four times).
     */
    private var version = 0L
    /** The last version handed out: a restored version is an old one, a change always takes a new one. */
    private var versions = 0L
    private var globalVersion = -1L
    private var globalCached = 0.0

    private fun globalCostCached(): Double {
        if (globalVersion != version) {
            globalCached = globalCost()
            globalVersion = version
        }
        return globalCached
    }

    /**
     * Moves [placement]'s nodes and returns the change in cost; with [score] false (a trial undoing itself, which
     * restores the total and the version anyway) it only moves them.
     */
    private fun rehang(placement: Map<String, String>, nodeLevel: Int, score: Boolean = true): Double {
        val oldParents = placement.keys.map { parentOf(it, nodeLevel) }
        val affected = (oldParents + placement.values).flatMap(::chain).toSet()
        val before = if (score) affected.sumOf(::contribution) + globalCostCached() else 0.0
        if (version == reachVersion) dirtyBase = version else dirtyBase = -1L
        dirty.clear()
        version = ++versions
        val moved = placement.keys.flatMap { atomsUnder(it, nodeLevel) }.toSet()
        moved.forEach(::markDirty)
        val misplacedBefore = moved.count(::isMisplaced)
        val displacedBefore = moved.count(::isDisplaced)
        val liftedBefore = moved.count(::isLifted)
        val foreignBefore = moved.count(::isForeignVendor)
        val repositoryBefore = moved.count(::isForeignRepository)
        val tiesBefore = moved.sumOf(::unsatisfiedTies)
        val contractsBefore = moved.count(::isMisplacedContract)
        val forbiddenBefore = moved.count(::isForbiddenImport)
        val touchedEffects = effectsTouching(moved)
        countEffects(touchedEffects, -1)
        moved.forEach { countPackage(it, -1) }
        moved.forEach { countChanges(it, -1) }
        moved.forEach { countTeams(it, -1) }
        moved.forEach { countFeatures(it, -1) }
        moved.forEach { countSplit(it, -1) }
        countCoChanges(moved, -1)
        countSubtreeTies(moved, -1)
        moved.forEach { countForbidden(it, -1) }
        moved.forEach { countBeans(it, -1) }
        moved.forEach { countLibraryNeed(it, -1) }
        moved.forEach { countLibraries(it, -1) }
        moved.forEach { countCompat(it, -1) }
        val touched = moved.flatMap { incident[it].orEmpty() }.toSet()

        touched.forEach { count(it, -1) }
        val touchedUses = moved.flatMap { usesOf[it].orEmpty() }
        touchedUses.forEach { countUse(it, -1) }
        for ((node, to) in placement) {
            val atomCount = if (nodeLevel == 0) 1 else size.getOrDefault(node, 0)
            val from = parentOf(node, nodeLevel)
            chain(from).forEach { size.merge(it, -atomCount, Int::plus) }
            addDegrees(node, nodeLevel, from, -1)
            if (nodeLevel == 0) {
                atomGroup[node] = to
                atomIndex[node]?.let { atomChains[it] = null }
            } else {
                parent[node] = to
                clearChains()
            }
            chain(to).forEach { size.merge(it, atomCount, Int::plus) }
            addDegrees(node, nodeLevel, to, +1)
        }
        touched.forEach { count(it, +1) }
        touchedUses.forEach { countUse(it, +1) }
        moved.forEach(::markDirty)
        misplacedAtoms += moved.count(::isMisplaced) - misplacedBefore
        displacedAtoms += moved.count(::isDisplaced) - displacedBefore
        liftedAtoms += moved.count(::isLifted) - liftedBefore
        foreignVendorAtoms += moved.count(::isForeignVendor) - foreignBefore
        foreignRepositoryAtoms += moved.count(::isForeignRepository) - repositoryBefore
        unsatisfiedTies += moved.sumOf(::unsatisfiedTies) - tiesBefore
        misplacedContracts += moved.count(::isMisplacedContract) - contractsBefore
        forbiddenAtoms += moved.count(::isForbiddenImport) - forbiddenBefore
        countEffects(touchedEffects, +1)
        moved.forEach { countPackage(it, +1) }
        moved.forEach { countChanges(it, +1) }
        moved.forEach { countTeams(it, +1) }
        moved.forEach { countFeatures(it, +1) }
        moved.forEach { countSplit(it, +1) }
        countCoChanges(moved, +1)
        countSubtreeTies(moved, +1)
        moved.forEach { countForbidden(it, +1) }
        moved.forEach { countBeans(it, +1) }
        moved.forEach { countLibraryNeed(it, +1) }
        if (applications != null && moved.any { it in applications.entryPoints }) entryCounts = null
        moved.forEach { countLibraries(it, +1) }
        moved.forEach { countCompat(it, +1) }

        if (!score) return 0.0
        val delta = affected.sumOf(::contribution) + globalCostCached() - before
        total += delta
        return delta
    }

    /** Removes the empty groups among [candidates]' chains, with their (necessarily empty) descendants. */
    private fun removeEmptied(candidates: Set<String>): List<String> {
        // A group external code lives in (its tests) stays, even with no atom left.
        val inUse = problem.externalUses.flatMap { chain(it.group) }.toSet()
        val empty = candidates.flatMap(::chain).filter { size.getOrDefault(it, 0) == 0 && it !in inUse }.toSet()
        val removed = level.keys.filter { group -> chain(group).any { it in empty } }
        removed.forEach(::deleteGroup)
        return removed
    }

    /** Adds ([sign] = +1) or removes (-1) [node]'s out- and in-weight to [under] and every group above it. */
    private fun addDegrees(node: String, nodeLevel: Int, under: String, sign: Int) {
        val out = if (nodeLevel == 0) outWeight[node] ?: 0.0 else groupOut.getOrDefault(node, 0.0)
        val `in` = if (nodeLevel == 0) inWeight[node] ?: 0.0 else groupIn.getOrDefault(node, 0.0)
        for (group in chain(under)) {
            groupOut.merge(group, sign * out, Double::plus)
            groupIn.merge(group, sign * `in`, Double::plus)
        }
    }

    private fun deleteGroup(group: String) {
        groupOut.remove(group)
        groupIn.remove(group)
        inside.remove(group)
        createdLabels.remove(group)
        createdLayer.remove(group)
        libraryRefs.remove(group)
        processorRefs.remove(group)
        librarySize.remove(group)
        libraryMissing.remove(group)
        providedModules.remove(group)
        createdProvides.remove(group)
        weightSum.remove(group)
        clearChains()
        level.remove(group)
        parent.remove(group)
        size.remove(group)
        weight.remove(group)
        inbound.remove(group)
    }

    /** The group, its parent, and so on up to the root: index i holds the ancestor at level `level + i`. */
    /** Forgets every cached chain, the atoms' too: a group's parent changed, or a group came or went. */
    private fun clearChains() {
        chains.clear()
        atomChains.fill(null)
    }

    private fun chain(group: String): List<String> =
        chains.getOrPut(group) { generateSequence(group) { parent.getValue(it) }.toList() }

    private fun atomsUnder(node: String, nodeLevel: Int): List<String> =
        if (nodeLevel == 0) listOf(node) else atoms.filter { node in chain(atomGroup.getValue(it)) }

    private fun contribution(group: String): Double {
        val groupSize = size.getOrDefault(group, 0)
        if (groupSize == 0) return 0.0
        val groupLevel = level.getValue(group)
        val own = cost.node(groupLevel) + cost.exposure(groupLevel, inbound[group]?.size ?: 0) + libraryCost(group) -
            modularityGain(groupLevel, inside.getOrDefault(group, 0.0), groupOut.getOrDefault(group, 0.0),
                groupIn.getOrDefault(group, 0.0))
        // A zero weight is skipped, so an overflowed size factor never meets it (NaN).
        val sum = weightSum.getOrDefault(group, 0L)
        if (sum == 0L) return own
        return own + when {
            cost.sizeMeasure == SizeMeasure.LCA -> sum * cost.edge(groupLevel, groupSize)
            // Below a level-1 group the children are atoms: every pair joins two.
            groupLevel == 1 -> sum * cost.edge(groupLevel, 2)
            else -> weight.getValue(group).entries.sumOf { (children, pairWeight) ->
                pairWeight * cost.edge(groupLevel, size.getValue(children.first) + size.getValue(children.second))
            }
        }
    }

    /** Adds ([sign] = +1) or removes (-1) edge [index]'s share of `W` and of the inbound counters. */
    /** Adds ([sign] = +1) or removes (-1) external use [index] from the arcs between groups. */
    private fun countUse(index: Int, sign: Int) {
        val use = problem.externalUses[index]
        val groupLevel = level[use.group] ?: return
        val source = chain(use.group)
        val target = chain(atomGroup.getValue(use.atom))
        for (arcLevel in arcLevels) {
            if (arcLevel < groupLevel) continue
            val from = source[arcLevel - groupLevel]
            val to = target[arcLevel - 1]
            if (from == to) continue
            val key = Triple(arcLevel, from, to)
            val old = arcWeight.getOrDefault(key, 0L)
            val new = old + sign.toLong() * use.weight
            if (new == 0L) arcWeight.remove(key) else arcWeight[key] = new
            if (old == 0L && new != 0L) arcCount[arcLevel]++
            if (old != 0L && new == 0L) arcCount[arcLevel]--
            if (use.test) {
                val tests = testArcWeight.getOrDefault(key, 0L) + sign.toLong() * use.weight
                if (tests == 0L) testArcWeight.remove(key) else testArcWeight[key] = tests
            }
            refreshRuntimeArc(key)
        }
    }

    private fun count(index: Int, sign: Int) {
        val edge = edges[index]
        val source = atomChain(edgeFrom[index])
        val target = atomChain(edgeTo[index])
        val lca = target.indices.first { source[it] == target[it] }
        for ((arcLevel, arcs) in edgeArcs) {
            val from = source[arcLevel - 1]
            val to = target[arcLevel - 1]
            if (from != to) arcs.merge(from to to, sign) { a, b -> (a + b).takeIf { it != 0 } }
        }
        for (i in lca until target.size) inside.merge(target[i], sign * edge.pull, Double::plus)
        applications?.let { apps ->
            val from = source[apps.level - 1]
            val to = target[apps.level - 1]
            if (from != to && to in apps.groups && (from to to) !in apps.wraps) {
                val key = from to to
                val weight = applicationArcWeight.getOrDefault(key, 0L) + sign.toLong() * edge.weight
                if (weight == 0L) applicationArcWeight.remove(key) else applicationArcWeight[key] = weight
            }
        }
        if (!edge.compileOnly && isUpward(source, target)) upwardRefs += sign.toLong() * edge.weight
        if (isBad(source, target)) {
            if (!edge.compileOnly) badWeight += sign.toLong() * edge.weight
            val level = labels!!.level - 1
            for (vendor in badVendors(source[level], target[level])) {
                val key = source[level] to vendor
                val weight = badArcWeight.getOrDefault(key, 0L) + sign.toLong() * edge.weight
                if (weight == 0L) badArcWeight.remove(key) else badArcWeight[key] = weight
            }
        }
        for (i in 0 until lca) {
            val arcLevel = i + 1
            if (arcLevel !in arcLevels) continue
            val key = Triple(arcLevel, source[i], target[i])
            val old = arcWeight.getOrDefault(key, 0L)
            val new = old + sign.toLong() * edge.weight
            if (new == 0L) arcWeight.remove(key) else arcWeight[key] = new
            if (old == 0L && new != 0L) arcCount[arcLevel]++
            if (old != 0L && new == 0L) arcCount[arcLevel]--
            refreshRuntimeArc(key)
        }
        // A compiler's need (D199) is a dependency, not a reference: no edge term, no interface.
        if (edge.compileOnly) return
        weightSum.merge(target[lca], sign.toLong() * edge.weight, Long::plus)
        // The pairs are needed only for the joined size above level 1.
        if (lca > 0 && cost.sizeMeasure == SizeMeasure.JOINED) {
            val children = source[lca - 1] to target[lca - 1]
            val pairs = weight.getOrPut(target[lca]) { mutableMapOf() }
            val key = if (children.first <= children.second) children else children.second to children.first
            val pairWeight = pairs.getOrDefault(key, 0L) + sign.toLong() * edge.weight
            if (pairWeight == 0L) pairs.remove(key) else pairs[key] = pairWeight
        }
        // The groups below the LCA on the target's side hold the target but not the source.
        for (i in 0 until lca) {
            val counters = inbound.getOrPut(target[i]) { mutableMapOf() }
            val element = key(i + 1, edge.to)
            val count = counters.getOrDefault(element, 0) + sign
            if (count == 0) counters.remove(element) else counters[element] = count
        }
    }

    private fun modularityGain(groupLevel: Int, insideWeight: Double, out: Double, `in`: Double): Double {
        val weight = cost.modularity(groupLevel)
        if (weight == 0.0 || totalWeight == 0.0) return 0.0
        return weight * (insideWeight - cost.resolution(groupLevel) * out * `in` / totalWeight)
    }

    /** Σ over groups of [sums] × the test groups among the group and everything depending on it, transitively. */
    private fun rerunWeighted(sums: Map<String, Long>, dependents: Map<String, MutableList<String>>, testGroups: Set<String>): Double {
        var total = 0.0
        for ((group, sum) in sums) {
            if (sum == 0L) continue
            val seen = hashSetOf(group)
            val queue = ArrayDeque(listOf(group))
            var suites = if (group in testGroups) 1 else 0
            while (queue.isNotEmpty()) for (next in dependents[queue.removeFirst()].orEmpty()) if (seen.add(next)) {
                queue += next
                if (next in testGroups) suites++
            }
            total += sum.toDouble() * suites
        }
        return total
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

    private fun isAcyclicAt(arcLevel: Int): Boolean = cycleAt(arcLevel) == null

    /** The arcs between the groups at [arcLevel]: group → the groups it depends on. */
    private fun arcsAt(arcLevel: Int): Map<String, Set<String>> {
        val arcs = mutableMapOf<String, MutableSet<String>>()
        val kept = edgeArcs[arcLevel]
        if (kept != null) for ((from, to) in kept.keys) arcs.getOrPut(from) { mutableSetOf() } += to
        else for (index in edges.indices) {
            val source = atomChain(edgeFrom[index])[arcLevel - 1]
            val target = atomChain(edgeTo[index])[arcLevel - 1]
            if (source != target) arcs.getOrPut(source) { mutableSetOf() } += target
        }
        return arcs
    }

    /** How many arcs at [arcLevel] lie on a cycle (both ends in one strongly connected set), D148. */
    private fun cyclicArcs(arcLevel: Int): Int = cyclicCount(arcsAt(arcLevel))

    /** How many of [arcs] lie on a cycle. */
    private fun cyclicCount(arcs: Map<String, Set<String>>): Int {
        val componentOf = HashMap<String, Int>()
        PackageCycles.components(arcs).forEachIndexed { i, members -> members.forEach { componentOf[it] = i } }
        return arcs.entries.sumOf { (from, tos) -> tos.count { it != from && componentOf[it] == componentOf[from] } }
    }

    /** A cycle among the groups at [arcLevel], as its path (`a, b, a`), or null when there is none. */
    private fun cycleAt(arcLevel: Int): List<String>? {
        val arcs = arcsAt(arcLevel)
        val done = HashSet<String>()
        val path = ArrayList<String>()
        val onPath = HashSet<String>()

        fun cycleFrom(group: String): List<String>? {
            if (group in onPath) return path.subList(path.indexOf(group), path.size) + group
            if (!done.add(group)) return null
            path += group
            onPath += group
            for (next in arcs[group].orEmpty()) cycleFrom(next)?.let { return it }
            path.removeAt(path.lastIndex)
            onPath -= group
            return null
        }
        for (group in arcs.keys) cycleFrom(group)?.let { return it }
        return null
    }

    /**
     * Why [move] breaks a constraint (Q19), or null when it keeps them all: a pinned class, a frozen module, or the
     * cycle it would close (`a → b → a`).
     */
    fun violation(move: Relocate): String? {
        if (pinned.any { constraint -> move.nodes.any { movesPinned(it, move.level, constraint) } }) return "a pinned class"
        if (!(move.nodes.all { isMovable(it, move.level) } && targetIsOpen(move.target))) return "a frozen module"
        for (constraint in problem.constraints.filterIsInstance<Constraint.AcyclicAt>()) {
            if (move.level >= constraint.level) continue
            if (constraint.tolerateExisting) {
                val before = cyclicArcs(constraint.level)
                val after = trial(move) { cyclicArcs(constraint.level) }
                if (after > before) return "more dependencies on a cycle ($before → $after)"
                continue
            }
            val moved = move.nodes.flatMapTo(HashSet()) { atomsUnder(it, move.level) }
            val (cycle, witness) = trial(move) { cycleAt(constraint.level)?.let { it to witness(it, constraint.level, moved) } } ?: continue
            return "a cycle ${cycle.joinToString(" → ")}" + witness?.let { " ($it)" }.orEmpty()
        }
        return null
    }

    /**
     * The reference that closes [cycle], one of [moved]'s (`A → B`, simple names), so a blocked move says which class
     * holds it back (R079: judged moves "blocked by a cycle" whose classes' imports all resolved in the target).
     */
    private fun witness(cycle: List<String>, arcLevel: Int, moved: Set<String>): String? {
        val hops = cycle.zipWithNext().toSet()
        val onCycle = edges.filter { edge ->
            (edge.from.atom in moved || edge.to.atom in moved) &&
                (chain(atomGroup.getValue(edge.from.atom))[arcLevel - 1] to chain(atomGroup.getValue(edge.to.atom))[arcLevel - 1]) in hops
        }
        // A moved class's own reference back to what stays is what closes it; a user's reference to it only follows it.
        val edge = onCycle.firstOrNull { it.from.atom in moved && it.to.atom !in moved } ?: onCycle.firstOrNull() ?: return null
        return "${edge.from.atom.substringAfterLast('.')} → ${edge.to.atom.substringAfterLast('.')}"
    }
}
