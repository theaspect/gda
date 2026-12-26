package me.blzr.gda.structure

import me.blzr.gda.model.BuildModel
import me.blzr.gda.model.Component
import me.blzr.gda.model.ProjectInfo
import me.blzr.gda.optimize.Applications
import me.blzr.gda.optimize.Changes
import me.blzr.gda.optimize.ClassSplits
import me.blzr.gda.optimize.Constraint
import me.blzr.gda.optimize.Contracts
import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.ExternalUse
import me.blzr.gda.optimize.ExposureUnit
import me.blzr.gda.optimize.Group
import me.blzr.gda.optimize.Labels
import me.blzr.gda.optimize.Libraries
import me.blzr.gda.optimize.Level
import me.blzr.gda.optimize.Member
import me.blzr.gda.optimize.Problem
import me.blzr.gda.optimize.Repositories
import me.blzr.gda.optimize.CoChanges
import me.blzr.gda.optimize.Features
import me.blzr.gda.optimize.Teams

/** How deep the optimizer looks (D037): modules only, or packages inside modules too. Atoms are classes either way. */
enum class Depth { MODULE, PACKAGE }

/** A [problem] built from a real build, with the facts needed to report on it. */
data class Structure(
    val problem: Problem,
    val modules: List<String>,
    val references: Int,
    /** Classes whose vendor label content set against their names (Q71, D135), with the label: for the report. */
    val relabelled: Map<String, Set<String>> = emptyMap(),
    /** Per planned consumer, the service providers it takes through a loader it reaches (SL1, D186): for the report. */
    val serviceProviders: Map<String, Set<String>> = emptyMap(),
)

/**
 * Turns a Gradle build and its bytecode into an optimizer [Problem] (R014). Atoms are the top-level classes of the
 * selected projects; groups are packages (at [Depth.PACKAGE]), modules (Gradle projects) and the root; edges are the
 * references between those classes, weighted by their count. References to classes outside the selected projects are
 * dropped for now (Q24). The module graph must stay acyclic, as Gradle requires.
 */
object StructureAdapter {
    const val ROOT = "<root>"

    /**
     * [include] keeps one project and the projects it depends on through `compileClasspath`; null keeps every project.
     * [frozen] projects (vendor or generated code) keep their classes in place, and nothing moves into them.
     */
    /**
     * The projects whose classes may move: [include] and the projects it depends on. The others are still read, so
     * their uses of moved classes count, but frozen ([outOfScope]).
     */
    fun outOfScope(build: BuildModel, include: String?): Set<String> {
        if (include == null) return emptySet()
        val inScope = selectProjects(build, include).map { it.path }.toSet()
        return build.projects.map { it.path }.toSet() - inScope
    }

    fun selectProjects(build: BuildModel, include: String?): List<ProjectInfo> {
        if (include == null) return build.projects
        val root = requireNotNull(build.projects.find { it.path == include }) { "No project $include" }
        val graph = root.configurations.find { it.name == "compileClasspath" }
        val reached = graph?.all.orEmpty().filterIsInstance<Component.Project>().map { it.path }.toSet()
        return build.projects.filter { it.path == include || it.path in reached }
    }

    /** [skipGenerated] drops the references of classes generated for others (Micronaut's wrappers), not lambdas. */
    /**
     * Each library id of [libraries] mapped to its extracted bytes on the deployables' runtime classpaths (L2), the
     * versions apart compared by group and name; a library no deployable carries weighs nothing.
     */
    fun libraryBytes(projects: List<ProjectInfo>, libraries: StructureCache.LibraryData): Map<String, Long> {
        val runtime = HashMap<String, Long>()
        for (p in projects) for ((id, file) in p.runtimeArtifacts) runtime.putIfAbsent(LibraryWeight.key(id), LibraryWeight.extracted(file))
        if (runtime.isEmpty()) return emptyMap()
        val ids = libraries.size.keys + libraries.classArtifact.values + libraries.dependsOn.keys + libraries.dependsOn.values.flatten()
        val everywhere = conventionLibraries(projects)
        return ids.filter { LibraryWeight.key(it) !in everywhere }.mapNotNull { id -> runtime[LibraryWeight.key(id)]?.let { id to it } }.toMap()
    }

    /**
     * The libraries (`g:a`) on every code module's runtime classpath by declaration (D140): direct dependencies of at
     * least nine in ten modules with classes, as a convention plugin gives them, and what they bring. No move takes one
     * off an application, so they weigh nothing (F045's check: a move credited a library every module declares).
     */
    fun conventionLibraries(projects: List<ProjectInfo>): Set<String> {
        val code = projects.filter { it.classesDirs.isNotEmpty() }
        if (code.size < 2) return emptySet()
        val graphs = code.mapNotNull { p -> p.configurations.firstOrNull { it.name == "runtimeClasspath" } ?: p.configurations.firstOrNull { it.name == "compileClasspath" } }
        val direct = graphs.flatMap { g -> g.direct.filterIsInstance<me.blzr.gda.model.Component.External>().map { it.group + ":" + it.name }.distinct() }
            .groupingBy { it }.eachCount().filterValues { it * 10 >= code.size * 9 }.keys
        if (direct.isEmpty()) return emptySet()
        val result = HashSet<String>()
        for (g in graphs) {
            val queue = ArrayDeque(g.direct.filter { it is me.blzr.gda.model.Component.External && (it.group + ":" + it.name) in direct })
            val seen = HashSet(queue)
            while (queue.isNotEmpty()) {
                val c = queue.removeFirst()
                if (c is me.blzr.gda.model.Component.External) result += c.group + ":" + c.name
                for (next in g.edges[c].orEmpty()) if (seen.add(next)) queue += next
            }
        }
        return result
    }

    fun problem(
        projects: List<ProjectInfo>,
        bytecode: Map<String, Bytecode>,
        depth: Depth,
        frozen: Set<String>,
        skipGenerated: Boolean = true,
        pinned: Set<String> = emptySet(),
        vendors: Vendors = Vendors(emptyMap()),
        dependsOn: Map<String, Set<String>> = emptyMap(),
        libraries: StructureCache.LibraryData = StructureCache.LibraryData(),
        /** When given, classes called from outside (controllers, `main`, Lambda handlers) stay in their modules. */
        entryPoints: EntryPoints? = null,
        /** Modules that are applications; null: the deployable projects (application or war plugin, Grails). */
        applications: Set<String>? = null,
        /** (A, B): application A packages application B. */
        wraps: Set<Pair<String, String>> = emptySet(),
        /** Per project: the classes its tests use, and how often. */
        testUses: Map<String, Map<String, Int>> = emptyMap(),
        /**
         * Pin classes bytecode can't place: those holding only constants (their uses are inlined) and beans nothing
         * refers to directly (injected by interface): R014 moved both where no user would find them.
         */
        pinUnplaceable: Boolean = false,
        /** API modules (Q43); null: those whose path ends with `-api`. */
        apiModules: Set<String>? = null,
        /** How often each source file changed (`com/x/Foo.kt` → commits); empty: no rebuild cost. */
        history: Map<String, Int> = emptyMap(),
        /** Projects with tests, whose suites a change reruns. */
        testProjects: Set<String> = emptySet(),
        /** Per source file, the commits each team made to it; empty: no team term. */
        ownership: Map<String, Map<String, Int>> = emptyMap(),
        /** Per pair of source files, the commits changing both (D071); empty: no co-change term. */
        coChange: Map<Pair<String, String>, Int> = emptyMap(),
        /** Per task id, the source files its commits changed (D073); empty: no feature-scatter term. */
        tasks: Map<String, Set<String>> = emptyMap(),
        /** Uses of inlined constants read from the sources, per (user class, holder class) (D075). */
        constantUses: Map<Pair<String, String>, Int> = emptyMap(),
        /** Planned consumers (D065): another service's name → the classes it will take as a library (`a.B`, `a.b.*`). */
        consumers: Map<String, List<String>> = emptyMap(),
        /** Per consumer: the modules it takes (published); absent: any (D068). */
        consumerModules: Map<String, List<String>> = emptyMap(),
        /**
         * Per consumer: what it can't load (D069), as prefixes of library coordinates (`io.micronaut`) or of annotation
         * names (`jakarta.inject.Singleton`): a class referring to such a library, or annotated so, is forbidden.
         */
        consumerForbid: Map<String, List<String>> = emptyMap(),
        /** Per project of another repository read with the target (D087): that repository's name; absent: the target's. */
        repositoryOf: Map<String, String> = emptyMap(),
        /** Per other repository: the target's modules it imports as published artifacts. */
        repositoryImports: Map<String, Set<String>> = emptyMap(),
        /** Per other repository: library or annotation prefixes it can't load from the target's classes (D069). */
        repositoryForbid: Map<String, List<String>> = emptyMap(),
        /** (another repository's module, a target class it keeps an identical copy of): the copy ties the original to it. */
        copyUses: List<Pair<String, String>> = emptyList(),
        /** Classes carrying one of these annotations stay put (Q31). */
        pinAnnotations: Set<String> = emptySet(),
        /** Classes to split (M1, D101): each with its method groups, the largest first; one atom per group. */
        splits: Map<String, List<Set<String>>> = emptyMap(),
        /** Per split class: what a split makes change (D102). */
        splitScopes: Map<String, SplitScope.Scope> = emptyMap(),
        /** Per class split by vendor (M1b): each group's vendor, the core's null; a vendor's part carries its label. */
        splitVendors: Map<String, List<String?>> = emptyMap(),
        /** Extract contracts (M2, D106): the core's calls to a vendor part or a vendor class go to a contract part. */
        contracts: Boolean = false,
        /** Module cycles at the start are tolerated, no move adding to them (a Python project, D148). */
        tolerateCycles: Boolean = false,
        /** A deferred import's weight against a load-time one (PY7); 0 drops it. */
        deferredWeight: Double = 1.0,
        /** A type-only import's weight against a load-time one (PY7); 0 drops it. */
        typeOnlyWeight: Double = 1.0,
        /** The modules' layer order, lowest first (DM6, D153); a module in none is unconstrained. */
        layers: List<List<String>> = emptyList(),
        forbid: Map<String, List<String>> = emptyMap(),
        /** Read and write effects on tables (ED1a) and the tables they name, for the effects term (ED1c). */
        effects: List<Effects.Effect> = emptyList(),
        tables: List<TableOwnership.Table> = emptyList(),
        /** Repositories by simple name → the table of their entity (ED1d). */
        repositoryTables: Map<String, String> = emptyMap(),
        /**
         * Modules nothing moves into or out of whose uses, unlike [frozen]'s, pin nothing: a library's examples,
         * benchmarks and fuzzers, whose build files can follow a moved class (D184).
         */
        closed: Set<String> = emptySet(),
        /**
         * Split classes whose extracted parts a pin doesn't hold (PY16c): a pin keeps the file, its name and the rest; a
         * part split off by its users or an import is a new file. R119: a settings page, pinned where the architecture puts it, holds
         * the catalog the runner uses, which should move down.
         */
        extractable: Set<String> = emptySet(),
        /**
         * Service registrations (SL1, D186): a planned consumer reaching a class that loads a service takes its
         * providers, which no reference shows.
         */
        services: List<Services.Provider> = emptyList(),
        /**
         * Per consumer: the services it needs implementations of. A provider is optional (a factory works with the
         * ones present: R163 gave a binary-format user the other format's provider), so a consumer takes only the
         * providers of the services it names, through a loader it reaches.
         */
        consumerServices: Map<String, Set<String>> = emptyMap(),
        /** A class referred to from more than this many other packages is a utility whose references pull less (SL6); 0: off. */
        utilityFanIn: Int = 0,
        /** A class pair's pull saturates at this many references (SL6, D195); 0: off. */
        pairPullCap: Double = DEFAULT_PAIR_PULL_CAP,
        /** A published library: a moved class keeps its old module depending on its new one until a major release (SL5). */
        compatibleMoves: Boolean = false,
    ): Structure {
        val unknown = frozen - projects.map { it.path }.toSet()
        require(unknown.isEmpty()) { "Frozen projects not among the selected ones: $unknown" }
        val known = bytecode.values.flatMap { it.classes }.toSet()
        val missing = pinned.filter { p -> if (p.endsWith(".*")) known.none { matches(it, p) } else p !in known }
        require(missing.isEmpty()) { "Pinned classes not found: $missing" }

        val atoms = linkedMapOf<String, String>()
        val groups = mutableListOf<Group>()
        val levels = mutableListOf(Level("class", ExposureUnit.MEMBER))
        if (depth == Depth.PACKAGE) levels += Level("package", ExposureUnit.ATOM)
        levels += Level("module", ExposureUnit.ATOM)
        levels += Level("project", ExposureUnit.ATOM)
        val moduleLevel = levels.indexOfFirst { it.name == "module" }
        groups += Group(ROOT, levels.lastIndex, null)

        // A source file moves whole: its classes are one atom, its main class (Q22, R041: a class declared in its
        // user's file moved alone and lost access to an `internal` member). A Kotlin file facade (`FooKt`) folds into
        // the class named `Foo`, or into its file's main class (Q17). The main class: the one named like the file,
        // else the file's first class that isn't a facade.
        val facadeOf = projects.flatMap { p ->
            val read = bytecode[p.path] ?: return@flatMap emptyList()
            val byFile = read.sources.entries.filter { it.key in read.classes }.groupBy({ it.value }, { it.key })
            val fromFiles = byFile.flatMap { (file, classes) ->
                if (classes.size < 2) return@flatMap emptyList()
                val fileName = file.substringAfterLast('/').substringBeforeLast('.')
                val main = classes.firstOrNull { it.substringAfterLast('.') == fileName }
                    ?: classes.filter { !it.endsWith("Kt") }.minOrNull() ?: return@flatMap emptyList()
                classes.filter { it != main }.map { (p.path to it) to main }
            }
            // A facade whose file the read doesn't name still folds into its namesake.
            val byName = read.classes.filter { it.endsWith("Kt") && it.removeSuffix("Kt") in read.classes }.map { (p.path to it) to it.removeSuffix("Kt") }
            byName + fromFiles
        }.toMap()
        fun unfacade(cls: String, project: String) = facadeOf[project to cls] ?: cls

        // A class name in two projects (two Grails apps' web.BootStrap) is two atoms, each named after its project.
        val definedIn = projects.flatMap { p -> bytecode[p.path]?.classes.orEmpty().filter { (p.path to it) !in facadeOf }.map { it to p.path } }
            .groupBy({ it.first }, { it.second })
        fun atomOf(cls: String, project: String) = if (definedIn[cls].orEmpty().size > 1) "$cls@$project" else cls

        /** The copy of [cls] a class in [project] means: its own, else one in a project it depends on, else the first. */
        fun resolve(name: String, project: String): String? {
            // A facade in the referring project, or in any owner of its class, folds into that class.
            val cls = unfacade(name, project).takeIf { it != name }
                ?: projects.firstNotNullOfOrNull { p -> facadeOf[p.path to name] }
                ?: name
            val owners = definedIn[cls] ?: return null
            if (owners.size == 1) return cls
            // A copy in the referring project's own repository wins over the other repository's original (D087).
            val near = dependsOn[project].orEmpty()
            // Another repository's copy only through the project's dependencies (its imports): R043 resolved a sibling's
            // class to the target's copy in a module the sibling doesn't import.
            val owner = owners.firstOrNull { it == project }
                ?: owners.firstOrNull { it in near && repositoryOf[it] == repositoryOf[project] }
                ?: owners.firstOrNull { it in near }
                ?: owners.firstOrNull { repositoryOf[it] == repositoryOf[project] } ?: owners.first()
            return "$cls@$owner"
        }

        for (project in projects) {
            groups += Group(project.path, moduleLevel, ROOT)
            for (name in bytecode[project.path]?.classes.orEmpty().sorted()) {
                if ((project.path to name) in facadeOf) continue
                val cls = atomOf(name, project.path)
                atoms[cls] = when (depth) {
                    Depth.MODULE -> project.path
                    Depth.PACKAGE -> packageGroup(project.path, name).also { id ->
                        if (groups.none { it.id == id }) groups += Group(id, 1, project.path)
                    }
                }
            }
        }

        // A planned consumer is a frozen module with no classes of its own that uses the classes it will take.
        val consumerGroups = consumers.keys.associateWith { "$CONSUMER$it" }
        for (id in consumerGroups.values) groups += Group(id, moduleLevel, ROOT)

        // A class split into parts (M1, D101): one atom per method group; its own fields go with the group using them.
        val partOf = HashMap<Pair<String, String>, String>()
        val splitParts = HashMap<String, List<String>>()
        val partMembers = HashMap<String, List<String>>()
        val partVendor = HashMap<String, String>()
        for ((cls, methodGroups) in splits) {
            if (cls !in atoms || methodGroups.size < 2) continue
            val names = methodGroups.indices.map { if (it == 0) cls else "$cls#${it + 1}" }
            names.drop(1).forEach { atoms[it] = atoms.getValue(cls) }
            methodGroups.forEachIndexed { i, members -> members.forEach { partOf[cls to it] = names[i] } }
            for (read in bytecode.values) for (r in read.references) {
                if (r.fromClass != cls || r.toClass != cls || r.toMember.isEmpty()) continue
                val part = partOf[cls to r.fromMember] ?: continue
                partOf.putIfAbsent(cls to r.toMember, part)
            }
            splitParts[cls] = names
            names.forEachIndexed { i, name -> partMembers[name] = methodGroups[i].sorted() }
            splitVendors[cls]?.forEachIndexed { i, vendor -> if (vendor != null && i < names.size) partVendor[names[i]] = vendor }
        }
        fun part(atom: String, member: String) = partOf[atom to member] ?: atom

        // M2 (D106): a contract part `X^` beside a vendor part or a vendor class the core calls. The core's calls go to
        // the contract, the implementation refers to it; once the implementation moves to its vendor's module and the
        // contract stays with the core, the core depends on its own contract only: the dependency inverted.
        val frozenModules = frozen
        val contractOf = HashMap<String, String>()
        val contractCallers = HashMap<String, MutableSet<String>>()
        fun isCoreCaller(atom: String) = atom !in partVendor && vendors.ofClass(classOf(atom)).isEmpty()
        // R057: an interface, an enum or a data class is a contract already, and an API module holds contracts only;
        // giving those a contract moved bare contracts of HTTP interfaces around.
        val apiModuleIds = apiModules ?: projects.map { it.path }.filter { it.endsWith("-api") && it !in repositoryOf }.toSet()
        val contractShaped = bytecode.values.flatMapTo(HashSet()) { read ->
            read.shapes.filterValues { it.any { kind -> kind in CONTRACT_SHAPES } }.keys +
                read.annotations.filterValues { names -> names.any { it in CONTRACT_ANNOTATIONS } }.keys
        }
        fun inModules(atom: String, modules: Collection<String>) = atoms.getValue(atom).let { g -> modules.any { g == it || g.startsWith("$it/") } }
        fun contractTarget(atom: String): Boolean {
            if (!contracts || atom.endsWith("^")) return false
            if (classOf(atom) in contractShaped || inModules(atom, frozenModules) || inModules(atom, apiModuleIds)) return false
            return atom in partVendor || vendors.ofClass(classOf(atom)).isNotEmpty()
        }
        fun contract(atom: String): String = contractOf.getOrPut(atom) {
            val name = "$atom^"
            atoms[name] = atoms.getValue(atom)
            val cls = classOf(atom)
            splitParts[cls] = (splitParts[cls] ?: listOf(cls)) + name
            name
        }

        val weights = mutableMapOf<Pair<Member, Member>, Int>()
        for ((project, read) in bytecode) for (reference in read.references) {
            if (skipGenerated && reference.generated) continue
            val fromClass = resolve(reference.fromClass, project) ?: continue
            val toClass = resolve(reference.toClass, project) ?: continue
            if (fromClass !in atoms || toClass !in atoms) continue
            // A folded class's members keep its name: `FooKt.helper` becomes `Foo` member `Kt.helper`, `Result.x` in
            // `Service`'s file `Result.x`.
            fun folded(cls: String, atom: String, member: String) =
                if (cls == atom.substringBefore('@')) member else "${if (cls.endsWith("Kt")) "Kt" else cls.substringAfterLast('.')}.$member"
            val fromMember = folded(reference.fromClass, fromClass, reference.fromMember)
            val toMember = folded(reference.toClass, toClass, reference.toMember)
            val from = part(fromClass, fromMember)
            val implementation = part(toClass, toMember)
            if (from == implementation) continue
            // A core caller from another class, or the core part of the class calling its vendor part.
            val inverted = contractTarget(implementation) && isCoreCaller(from) &&
                (classOf(from) != classOf(implementation) || implementation in partVendor)
            val to = if (inverted)
                contract(implementation).also { c ->
                    contractCallers.getOrPut(classOf(implementation)) { HashSet() } += classOf(from)
                    partMembers[c] = (partMembers[c].orEmpty() + toMember).distinct().sorted()
                }
            else implementation
            val key = Member(from, fromMember) to Member(to, toMember)
            // PY7: a deferred or type-only import weighs its setting's share of a load-time one, rounded up; 0 drops it.
            val factor = when (reference.kind) {
                ReferenceKind.DEFERRED -> deferredWeight
                ReferenceKind.TYPE_ONLY -> typeOnlyWeight
                // PY22: a process started by its command line depends on the command, but imports nothing.
                ReferenceKind.COMMAND -> 0.0
                else -> 1.0
            }
            val weight = if (factor == 1.0) reference.count else kotlin.math.ceil(reference.count * factor).toInt()
            if (weight <= 0) continue
            weights.merge(key, weight, Int::plus)
        }
        // Each implementation refers to its contract (it implements it).
        for ((implementation, contract) in contractOf) weights.merge(Member(implementation) to Member(contract), 1, Int::plus)
        // A bean injected by its interface: whoever uses the interface needs its only implementation at runtime, though
        // no class reference shows it (R035, Q18: moved to an application, another module's tests lost the bean).
        val beanAtoms = bytecode.flatMap { (project, read) ->
            read.annotations.filterValues { names -> names.any { it in BEAN_ANNOTATIONS || it in STEREOTYPES } }.keys.mapNotNull { resolve(it, project) }
        }.toSet()
        val implementations = HashMap<String, MutableSet<String>>()
        val supertypes = HashSet<Pair<String, String>>()
        for ((project, read) in bytecode) for (reference in read.references) {
            if (reference.kind != ReferenceKind.INHERIT) continue
            val implementation = resolve(reference.fromClass, project) ?: continue
            val contract = resolve(reference.toClass, project) ?: continue
            supertypes += implementation to contract
            if (implementation in beanAtoms && implementation != contract && contract in atoms) implementations.getOrPut(contract) { HashSet() } += implementation
        }
        val soleImplementation = implementations.filterValues { it.size == 1 }.mapValues { it.value.single() }
        // A use from the user's module, not an edge: a runtime tie may run against the compile order (a library's class
        // injecting an application's bean), so it must not count as a module cycle.
        val injected = weights.keys.mapNotNull { (from, to) ->
            val implementation = soleImplementation[to.atom] ?: return@mapNotNull null
            val module = atoms[from.atom]?.substringBefore('/') ?: return@mapNotNull null
            // Only an implementation the module gets through its dependencies: one in an application implementing a
            // library's interface is inversion of control, not a tie (R038: those uses dragged applications into reach).
            val home = atoms[implementation]?.substringBefore('/') ?: return@mapNotNull null
            (module to implementation).takeIf { home != module && home in dependsOn[module].orEmpty() }
        }.toSet()
        // An inlined constant's user still needs its holder to compile: the bytecode doesn't show it, the sources do.
        val constantUsers = HashSet<String>()
        for ((pair, count) in constantUses) {
            // A user named in two projects (a copy in another repository) is the copy that can see the holder: the
            // holder in its own project or one it depends on (R042: crediting the first copy made a cycle between
            // repositories). The holder as that project sees it: its own repository's copy, if it has one.
            // The projects compiling the user, folded into its file's main class or not (R044: a folded user had none).
            val candidates = bytecode.filterValues { pair.first in it.classes }.keys.toList().ifEmpty { listOf("") }
            val seeing = candidates.firstNotNullOfOrNull { project ->
                val holder = resolve(pair.second, project)?.takeIf { it in atoms } ?: return@firstNotNullOfOrNull null
                val home = atoms.getValue(holder).substringBefore('/')
                (project to holder).takeIf { project.isEmpty() || home == project || home in dependsOn[project].orEmpty() }
            }
            val userProject = seeing?.first ?: candidates.first()
            val from = resolve(pair.first, userProject) ?: continue
            val to = seeing?.second ?: resolve(pair.second, userProject) ?: continue
            if (from == to || from !in atoms || to !in atoms) continue
            weights.merge(Member(from) to Member(to), count, Int::plus)
            constantUsers += to
        }
        val direct = pairPull(utilityPull(weights.map { (members, weight) -> Edge(members.first, members.second, weight) }, utilityFanIn), pairPullCap)
        // D199: a class used needs its supertypes to compile, wherever they are; no pull, the arcs and closures only.
        val edges = direct + compileSupertypes(direct, supertypes, atoms.keys)

        // A class frozen code refers to stays put: moving it would make frozen code depend on its new module.
        val frozenAtoms = atoms.filterValues { group -> frozen.any { group == it || group.startsWith("$it/") } }.keys
        val neededByFrozen = edges.filter { it.from.atom in frozenAtoms && it.to.atom !in frozenAtoms }.map { it.to.atom }
        // An entry point belongs to its deployable: moving a controller or a main class changes what ships where.
        val entryPinned = entryPoints?.let { DeadCode.roots(atoms.keys, bytecode, it, emptySet()).keys }.orEmpty()
        val unplaceable = if (!pinUnplaceable) emptySet() else {
            // A constants-only class whose users the sources show moves with them; only one with no known user is pinned.
            val constants = bytecode.flatMap { (project, read) -> read.constantHolders.mapNotNull { resolve(it, project) } }
                .filter { it !in constantUsers }
            val referenced = edges.map { it.to.atom }.toSet()
            val beans = bytecode.flatMap { (project, read) ->
                read.annotations.filterValues { names -> names.any { it in BEAN_ANNOTATIONS } }.keys.mapNotNull { resolve(it, project) }
            }.filter { it !in referenced }
            (constants + beans).filter { it in atoms }.toSet()
        }
        // A pinned class named in two projects (a copy in another repository) pins every copy: its atoms are `a.B@:p`
        // (R043: the pin on a copied class silently didn't apply).
        val atomsByClass = atoms.keys.groupBy { it.substringBefore('@') }
        // A convention kept by annotation (Q31): entities stay in the domain module, wherever a gain points.
        val annotated = if (pinAnnotations.isEmpty()) emptyList() else bytecode.flatMap { (project, read) ->
            read.annotations.filterValues { names -> names.any { it in pinAnnotations } }.keys.mapNotNull { resolve(it, project) }
        }.filter { it in atoms }
        // `a.b.*` pins a package and the packages under it (R085: a package its owner keeps general on purpose).
        val pinnedAtoms = pinned.flatMap { p -> if (p.endsWith(".*")) atomsByClass.filterKeys { matches(it, p) }.values.flatten() else atomsByClass[p].orEmpty() }.toSet() +
            neededByFrozen + entryPinned + unplaceable + annotated
        // A pinned class's parts stay with it, unless a part is extracted on purpose (PY16c).
        // Only a configured pin: a class pinned for a frozen module's or an entry point's sake holds every part.
        val heldWhole = (neededByFrozen + entryPinned + unplaceable + annotated).toSet()
        val allPinned = pinnedAtoms + pinnedAtoms.filter { it !in extractable || it in heldWhole }.flatMap { splitParts[it].orEmpty() }
        val constraints = buildList {
            add(Constraint.AcyclicAt(moduleLevel, tolerateCycles))
            // Freezing a module covers its packages and classes.
            if (frozen.isNotEmpty() || consumerGroups.isNotEmpty() || closed.isNotEmpty()) add(Constraint.Frozen(frozen + consumerGroups.values + closed))
            if (allPinned.isNotEmpty()) add(Constraint.Pinned(allPinned))
        }
        // Vendor rules are the target's: another repository's classes and modules carry no labels (R043: the sibling has
        // no vendor modules, so its vendor classes were all misplaced and pushed into new modules).
        val byName = atoms.keys.filter { atoms.getValue(it).substringBefore('/') !in repositoryOf }
            // A contract part is the core's (R057: labelled with its class's vendor, it was misplaced in the core).
            .associateWith { atom -> if (atom.endsWith("^")) emptySet() else partVendor[atom]?.let { setOf(it) } ?: vendors.ofClass(classOf(atom)) }
            .filterValues { it.isNotEmpty() }
        // Names corrected by what the classes refer to (Q71, D135), when the run asks for it.
        val relabelled = if (vendors.isEmpty || !vendors.fromContent) emptyMap() else vendors.fromContent(
            byName,
            direct.groupBy({ it.from.atom }, { it.to.atom }).filterKeys { atoms[it]?.substringBefore('/') !in repositoryOf }.mapValues { it.value.toSet() },
            overridden = { atom -> classOf(atom) in vendors.overrides || atom in partVendor },
            supertypes = supertypes.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() },
        )
        val labels = if (vendors.isEmpty) null else Labels(
            level = moduleLevel,
            atomLabels = (byName + relabelled).filterValues { it.isNotEmpty() },
            groupLabels = groups.filter { it.level == moduleLevel && it.id !in repositoryOf }.associate { it.id to vendors.ofModule(it.id) },
            allowed = vendors.allowed,
        )
        // The libraries each class needs: the jars holding the external classes it refers to (D046).
        val atomArtifacts = mutableMapOf<String, MutableSet<String>>()
        for ((project, read) in bytecode) for (reference in read.references) {
            if (skipGenerated && reference.generated) continue
            if (reference.toClass in definedIn) continue
            val library = libraries.classArtifact[reference.toClass] ?: continue
            val from = resolve(reference.fromClass, project)?.let { part(it, reference.fromMember) } ?: continue
            atomArtifacts.getOrPut(from) { mutableSetOf() } += library
        }
        // A framework used only through its annotations (`@Command`) is needed all the same (Q30, R044: command-line
        // subcommands moved into a library without the framework, the library term saying nothing).
        for ((project, read) in bytecode) for ((cls, names) in read.annotations) {
            val from = resolve(cls, project) ?: continue
            // A nested annotation (`CommandLine$Command`) is indexed by its top-level class (R045).
            for (name in names) (libraries.classArtifact[name] ?: libraries.classArtifact[name.substringBefore('$')])
                ?.let { atomArtifacts.getOrPut(from) { mutableSetOf() } += it }
        }
        val atomProcessors = bytecode.flatMap { (project, read) ->
            read.annotations.mapNotNull { (cls, names) ->
                val atom = resolve(cls, project) ?: return@mapNotNull null
                LibraryIndex.processorsFor(names).takeIf { it.isNotEmpty() }?.let { atom to it }
            }
        }.toMap()
        val libraryModel = if (libraries.size.isEmpty()) null else Libraries(
            level = moduleLevel,
            atomArtifacts = atomArtifacts,
            size = libraries.size,
            dependsOn = libraries.dependsOn,
            atomProcessors = atomProcessors,
            groupProcessors = projects.associate { it.path to it.processors },
            groupProvides = projects.associate { it.path to it.artifacts.keys },
        )
        // An application is what ships (Gradle's application or war plugin, Grails), unless the run lists them; a
        // library holding a controller is not one, but its entry points count as foreign wherever they're dragged in.
        // A consumer is an application too: what it reaches is what the library would carry onto its classpath.
        // Another repository's applications are consumers of the target (D087): they may take its published modules and
        // their own repository's; the target's applications in their reach land on their classpath.
        val repositoryApps = projects.filter { it.deployable && it.path in repositoryOf }.map { it.path }.toSet()
        val applicationModules = (applications ?: projects.filter { it.deployable }.map { it.path }.toSet()) + repositoryApps + consumerGroups.values
        fun projectOf(atom: String) = atoms.getValue(atom).substringBefore('/')
        /** The atoms that refer to a library, or carry an annotation, starting with one of [prefixes]. */
        fun cannotLoad(prefixes: List<String>): Set<String> {
            val byLibrary = atomArtifacts.filterValues { libraries ->
                libraries.any { library -> prefixes.any { library.removePrefix("module:").startsWith(it) } }
            }.keys
            val byAnnotation = bytecode.flatMap { (project, read) ->
                read.annotations.filterValues { names -> names.any { name -> prefixes.any { name.startsWith(it) } } }.keys
                    .mapNotNull { resolve(it, project) }
            }
            return (byLibrary + byAnnotation).filter { it in atoms }.toSet()
        }
        val entryAtoms = DeadCode.roots(atoms.keys, bytecode, entryPoints ?: EntryPoints(), emptySet()).keys
        val cannotLoadByRepository = repositoryForbid.mapValues { (repository, prefixes) ->
            cannotLoad(prefixes).filter { repositoryOf[projectOf(it)] != repository }.toSet()
        }
        val applicationModel = if (applicationModules.isEmpty()) null
        else Applications(
            moduleLevel, applicationModules, entryAtoms, wraps, consumerGroups.values.toSet(),
            beans = bytecode.flatMap { (project, read) ->
                read.annotations.filterValues { names -> names.any { it in BEAN_ANNOTATIONS || it in STEREOTYPES } }.keys
                    .mapNotNull { resolve(it, project) }
            }.filter { it in atoms }.toSet(),
            consumerModules = consumerModules.filterKeys { it in consumerGroups }
                .map { (name, modules) -> consumerGroups.getValue(name) to modules.toSet() }.toMap() +
                repositoryApps.associateWith { app ->
                    val repository = repositoryOf.getValue(app)
                    repositoryImports[repository].orEmpty() + repositoryOf.filterValues { it == repository }.keys
                },
            consumerForbidden = consumerForbid.filterKeys { it in consumerGroups }.map { (name, prefixes) ->
                consumerGroups.getValue(name) to cannotLoad(prefixes)
            }.toMap() + repositoryApps.mapNotNull { app ->
                val repository = repositoryOf.getValue(app)
                // Only other repositories' classes: its own load in its own runtime.
                repositoryForbid[repository]?.let { prefixes -> app to cannotLoad(prefixes).filter { repositoryOf[projectOf(it)] != repository }.toSet() }
            }.toMap(),
            libraryBytes = libraryBytes(projects, libraries),
            compatible = compatibleMoves,
        )
        val consumerSeeds = consumers.mapValues { (name, patterns) ->
            atoms.keys.filter { atom -> patterns.any { matches(atom.substringBefore('@'), it) } }
                .also { require(it.isNotEmpty()) { "Consumer $name: no class matches ${patterns.joinToString()}" } }
        }
        // SL1: a consumer reaching a loader of a service it names takes its providers (and what they reach).
        val providersOf = services.mapNotNull { p -> resolve(p.provider, p.project)?.takeIf { it in atoms }?.let { p.service to it } }
            .groupBy({ it.first }, { it.second })
        val loading = HashMap<String, MutableSet<String>>()
        if (providersOf.isNotEmpty()) for ((project, classes) in Services.loaders(bytecode, providersOf.keys)) for ((cls, loaded) in classes) {
            resolve(cls, project)?.takeIf { it in atoms }?.let { loading.getOrPut(it) { HashSet() } += loaded }
        }
        val serviceProviders = if (loading.isEmpty()) emptyMap() else {
            val next = weights.keys.groupBy({ it.first.atom }, { it.second.atom })
            consumerSeeds.mapValues { (name, seeds) ->
                val wanted = consumerServices[name].orEmpty()
                val seen = seeds.toHashSet()
                val queue = ArrayDeque(seeds)
                val taken = HashSet<String>()
                fun visit(atom: String) { if (seen.add(atom)) queue += atom }
                while (queue.isNotEmpty()) {
                    val atom = queue.removeFirst()
                    next[atom]?.forEach(::visit)
                    for (service in loading[atom].orEmpty()) if (service in wanted) for (provider in providersOf[service].orEmpty()) {
                        if (provider !in seeds) taken += provider
                        visit(provider)
                    }
                }
                taken
            }.filterValues { it.isNotEmpty() }
        }
        // Tests never move; their uses tie a class to the module whose tests use it (a dependency if it leaves).
        val externalUses = testUses.flatMap { (project, uses) ->
            if (groups.none { it.id == project }) return@flatMap emptyList()
            uses.mapNotNull { (cls, count) -> resolve(cls, project)?.takeIf { it in atoms }?.let { ExternalUse(project, it, count, test = true) } }
        } + consumerSeeds.flatMap { (name, seeds) -> seeds.map { ExternalUse(consumerGroups.getValue(name), it) } } +
            serviceProviders.flatMap { (name, providers) -> providers.map { ExternalUse(consumerGroups.getValue(name), it) } } +
            injected.map { (module, implementation) -> ExternalUse(module, implementation) }
        // An identical copy should be deleted and the original taken from a published module (D093): a tie, priced per
        // copy until the original sits in a module the repository imports.
        val copyTies = copyUses.mapNotNull { (module, cls) ->
            val repository = repositoryOf[module] ?: return@mapNotNull null
            val owner = definedIn[cls]?.firstOrNull { it !in repositoryOf } ?: return@mapNotNull null
            if (groups.none { it.id == module }) return@mapNotNull null
            val original = resolve(cls, owner)?.takeIf { it in atoms } ?: return@mapNotNull null
            // Not an original the other repository can never take: pinned, or one it can't load (Q27, R043).
            if (original in allPinned) return@mapNotNull null
            if (original in cannotLoadByRepository[repository].orEmpty()) return@mapNotNull null
            val copy = atomOf(cls, module).takeIf { it in atoms }
            Triple(repository, original, copy)
        }
        // A contract is shaped like one (an interface, an enum, a data class, a declarative client or DTO annotation);
        // it must stay in its API module if it started there, and nothing else belongs in one.
        // The `-api` default is the target's naming: another repository's `-api` modules are its applications (R043).
        // At package depth, names without a colon are packages of contracts only (M10: a data model, R134).
        val packageApi = depth == Depth.PACKAGE && !apiModules.isNullOrEmpty() && apiModules.none { it.startsWith(":") }
        val contractLevel = if (packageApi) 1 else moduleLevel
        val apiGroups = if (packageApi) {
            val found = groups.filter { it.level == 1 && it.id.substringAfter('/') in apiModules.orEmpty() }
            val missing = apiModules.orEmpty() - found.map { it.id.substringAfter('/') }.toSet()
            require(missing.isEmpty()) { "API packages not in the build: $missing" }
            found.map { it.id }.toSet()
        } else (apiModules ?: projects.map { it.path }.filter { it.endsWith("-api") && it !in repositoryOf }.toSet())
            .filter { api -> groups.any { it.id == api } }.toSet()
        val shaped = bytecode.flatMap { (project, read) ->
            val byShape = read.shapes.filterValues { it.any { kind -> kind in CONTRACT_SHAPES } }.keys
            val byAnnotation = read.annotations.filterValues { names -> names.any { it in CONTRACT_ANNOTATIONS } }.keys
            (byShape + byAnnotation).mapNotNull { resolve(it, project) }
        }.filter { it in atoms }.toSet()
        val moduleOfAtom = { atom: String ->
            generateSequence(atoms.getValue(atom)) { id -> groups.first { it.id == id }.parent }
                .first { id -> groups.first { it.id == id }.level == contractLevel }
        }
        val contractModel = if (apiGroups.isEmpty()) null else Contracts(
            level = contractLevel,
            apiGroups = apiGroups,
            contracts = shaped.filter { moduleOfAtom(it) in apiGroups }.toSet(),
            shaped = shaped,
        )
        // A class changes as often as its source file did; a Kotlin file's classes and facade share its count.
        val frequency = if (history.isEmpty()) emptyMap() else bytecode.flatMap { (project, read) ->
            read.sources.mapNotNull { (cls, source) ->
                val count = history[source] ?: return@mapNotNull null
                resolve(cls, project)?.takeIf { it in atoms }?.let { it to count }
            }
        }.groupBy({ it.first }, { it.second }).mapValues { (_, counts) -> counts.max() }
        val changeModel = if (frequency.isEmpty()) null else Changes(moduleLevel, frequency, testProjects.filter { p -> groups.any { it.id == p } }.toSet())
        // A file's team commits are shared among its classes: a commit to a file holding three classes is one commit.
        val classesInSource = bytecode.values.flatMap { it.sources.values }.groupingBy { it }.eachCount()
        val atomTeams = if (ownership.isEmpty()) emptyMap() else bytecode.flatMap { (project, read) ->
            read.sources.mapNotNull { (cls, source) ->
                val owners = ownership[source] ?: return@mapNotNull null
                val share = 1.0 / (classesInSource[source] ?: 1)
                resolve(cls, project)?.takeIf { it in atoms }?.let { atom -> atom to owners.mapValues { it.value * share } }
            }
        }.toMap()
        val teamModel = if (atomTeams.isEmpty()) null else Teams(moduleLevel, atomTeams)
        // A file's classes (a Kotlin file may hold several) all changed with the other file's.
        val atomsOfSource = if (coChange.isEmpty()) emptyMap() else bytecode.flatMap { (project, read) ->
            read.sources.mapNotNull { (cls, source) -> resolve(cls, project)?.takeIf { it in atoms }?.let { source to it } }
        }.groupBy({ it.first }, { it.second })
        // A file pair's joint commits are shared among its class pairs, so a pair of files holding several classes
        // each weighs its commits once, not once per class pair (R021's assessment).
        val atomPairs = HashMap<Pair<String, String>, Double>()
        for ((files, commits) in coChange) {
            val left = atomsOfSource[files.first] ?: continue
            val right = atomsOfSource[files.second] ?: continue
            val share = commits.toDouble() / (left.size * right.size)
            for (a in left) for (b in right) if (a != b) atomPairs.merge(if (a < b) a to b else b to a, share, Double::plus)
        }
        val coChangeModel = if (atomPairs.isEmpty()) null else CoChanges(moduleLevel, atomPairs)
        val atomsOfFile = if (tasks.isEmpty()) emptyMap() else atomsOfSource.ifEmpty {
            bytecode.flatMap { (project, read) ->
                read.sources.mapNotNull { (cls, source) -> resolve(cls, project)?.takeIf { it in atoms }?.let { source to it } }
            }.groupBy({ it.first }, { it.second })
        }
        val taskAtoms = tasks.mapValues { (_, files) -> files.flatMap { atomsOfFile[it].orEmpty() }.toSet() }.filterValues { it.isNotEmpty() }
        val featureModel = if (taskAtoms.isEmpty()) null else Features(moduleLevel, taskAtoms)
        val repositoryModel = if (repositoryOf.isEmpty()) null else Repositories(
            moduleLevel,
            home = atoms.keys.mapNotNull { atom -> repositoryOf[projectOf(atom)]?.let { atom to it } }.toMap(),
            groupRepository = repositoryOf.filterKeys { project -> groups.any { it.id == project } },
            ties = copyTies.map { (repository, original, _) -> repository to original }.distinct(),
            published = repositoryImports,
            copyOf = copyTies.mapNotNull { (_, original, copy) -> copy?.let { it to original } }.toMap(),
        )
        val unitLevel = 1.takeIf { depth == Depth.PACKAGE && groups.count { it.level == moduleLevel && it.id in projectsWithAtoms(atoms) } == 1 }
        val problem = Problem(
            levels, groups, atoms, edges, constraints, labels, libraryModel, applicationModel, externalUses, contractModel,
            changeModel, teamModel, coChangeModel, featureModel, repositoryModel,
            splitParts.takeIf { it.isNotEmpty() }?.let { parts ->
                ClassSplits(
                    moduleLevel, parts, partMembers,
                    scope = parts.keys.associateWith { (splitScopes[it]?.total ?: 0) + contractCallers[it].orEmpty().size },
                    scopeText = parts.keys.mapNotNull { cls -> splitScopes[cls]?.let { s -> cls to "${s.callers} callers, ${s.testsToChange} test classes to change (${s.testsToSplit} touching both parts)" } }.toMap(),
                )
            },
            subtreeTies = subtreeTies(direct.map { Triple(it.from.atom, it.to.atom, it.weight) }, supertypes, moduleLevel),
            layers = layerModel(layers, groups.filter { it.level == moduleLevel }.map { it.id }.toSet(), moduleLevel)
                ?: packageLayers(layers, groups.filter { it.level == 1 && depth == Depth.PACKAGE }.map { it.id }),
            unitLevel = unitLevel,
            resourceEffects = resourceEffects(effects, tables, repositoryTables, bytecode, unitLevel ?: moduleLevel) { cls, project -> resolve(cls, project)?.takeIf { it in atoms } },
            forbiddenImports = if (forbid.isEmpty()) null else forbiddenImports(forbid, groups, depth, bytecode.flatMap { (project, read) ->
                read.references.mapNotNull { r -> resolve(r.fromClass, project)?.takeIf { it in atoms }?.let { it to r.toClass } }
            }),
            // Each atom's package, its main class's (a copy's `@module`, a part's `#n` and a split's `^` dropped; D185).
            splitPackages = me.blzr.gda.optimize.SplitPackages(
                moduleLevel,
                atoms.keys.associateWith { it.substringBefore('@').substringBefore('#').removeSuffix("^").substringBeforeLast('.', "") }
                    .filterValues { it.isNotEmpty() },
            ),
        )
        return Structure(problem, projects.map { it.path }, direct.sumOf { it.weight }, relabelled,
            serviceProviders.mapKeys { consumerGroups.getValue(it.key) })
    }

    private val CONTRACT_SHAPES = setOf("interface", "enum", "data")

    /**
     * The imports groups may not make (M10): each `forbid` name is a level-1 group, a module at module depth; at package
     * depth a package of that name, or every package of the module so named. [uses]: (atom, referred class) pairs.
     * A name matching no group is an error, a typo silently unforbidden.
     */
    private fun forbiddenImports(
        forbid: Map<String, List<String>>, groups: List<Group>, depth: Depth, uses: List<Pair<String, String>>,
    ): me.blzr.gda.optimize.ForbiddenImports {
        val level1 = groups.filter { it.level == 1 }
        val groupForbids = HashMap<String, MutableSet<String>>()
        for ((name, prefixes) in forbid) {
            val module = ":" + name.replace('/', ':')
            val targets = if (depth == Depth.PACKAGE) level1.filter { it.id.substringAfter('/') == name || it.parent == module }
            else level1.filter { it.id == module }
            require(targets.isNotEmpty()) { "forbid.$name names no ${if (depth == Depth.PACKAGE) "package or " else ""}module of the build" }
            targets.forEach { groupForbids.getOrPut(it.id) { HashSet() } += prefixes }
        }
        val rules = groupForbids.values.flatten().toSet()
        val atomUses = HashMap<String, MutableSet<String>>()
        for ((atom, cls) in uses) {
            val hit = rules.filter { cls == it || cls.startsWith("$it.") || cls.startsWith("$it$") }
            if (hit.isNotEmpty()) atomUses.getOrPut(atom) { HashSet() } += hit
        }
        return me.blzr.gda.optimize.ForbiddenImports(1, groupForbids, atomUses)
    }

    /**
     * The effects term's model (ED1c): each table's entity atom, found by its simple name in its module's classes, and each
     * atom's effects (a write wins over a read). Null when no effect names a table with an entity atom.
     */
    private fun resourceEffects(
        effects: List<Effects.Effect>, tables: List<TableOwnership.Table>, repositoryTables: Map<String, String>,
        bytecode: Map<String, Bytecode>, level: Int, atomOf: (String, String) -> String?,
    ): me.blzr.gda.optimize.ResourceEffects? {
        if (effects.isEmpty()) return null
        val entity = tables.mapNotNull { t ->
            val module = t.entityModule ?: return@mapNotNull null
            val cls = bytecode[module]?.classes?.firstOrNull { it.substringAfterLast('.') == t.entity } ?: return@mapNotNull null
            atomOf(cls, module)?.let { t.name to it }
        }.toMap()
        val byAtom = HashMap<String, HashMap<String, Boolean>>()
        for (e in effects) {
            if (e.table !in entity) continue
            val atom = atomOf(e.cls, e.module) ?: continue
            byAtom.getOrPut(atom) { HashMap() }.merge(e.table, e.write, Boolean::or)
        }
        val repositories = HashMap<String, MutableSet<String>>()
        for ((project, read) in bytecode) for (cls in read.classes) {
            val table = repositoryTables[cls.substringAfterLast('.')]?.takeIf { it in entity } ?: continue
            atomOf(cls, project)?.let { repositories.getOrPut(table) { HashSet() } += it }
        }
        return if (byAtom.isEmpty()) null else me.blzr.gda.optimize.ResourceEffects(level, entity, byAtom, repositories)
    }

    /** The modules holding an atom (a consumer's placeholder module holds none). */
    private fun projectsWithAtoms(atoms: Map<String, String>): Set<String> = atoms.values.mapTo(HashSet()) { it.substringBefore('/') }

    /**
     * The layer order over packages (M12): at package depth, `layers` naming packages (`a.b.cli < a.b.core`, no colon)
     * orders the packages of that name in every module. A package listed but absent is an error.
     */
    private fun packageLayers(layers: List<List<String>>, packageGroups: List<String>): me.blzr.gda.optimize.Layers? {
        if (layers.isEmpty() || layers.flatten().any { it.startsWith(":") }) return null
        val byName = packageGroups.groupBy { it.substringAfter('/') }
        val unknown = layers.flatten().filter { it !in byName }
        require(unknown.isEmpty()) { "Layered packages not in the build (packages need depth = package): $unknown" }
        val repeated = layers.flatten().groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        require(repeated.isEmpty()) { "Packages in more than one layer: $repeated" }
        return me.blzr.gda.optimize.Layers(1, layers.flatMapIndexed { i, layer -> layer.flatMap { name -> byName.getValue(name).map { it to i } } }.toMap())
    }

    /** The layer order over the build's [modules]: a module listed but absent is an error, a typo silently unlayered. */
    private fun layerModel(layers: List<List<String>>, modules: Set<String>, level: Int): me.blzr.gda.optimize.Layers? {
        if (layers.isEmpty()) return null
        // Packages (no colon) are ordered by packageLayers.
        if (layers.flatten().none { it.startsWith(":") }) return null
        val unknown = layers.flatten().filter { it !in modules }
        require(unknown.isEmpty()) { "Layered modules not in the build: $unknown" }
        val repeated = layers.flatten().groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        require(repeated.isEmpty()) { "Modules in more than one layer: $repeated" }
        return me.blzr.gda.optimize.Layers(level, layers.flatMapIndexed { i, layer -> layer.map { it to i } }.toMap())
    }

    /** An atom's class: `a.B#2^` → `a.B`. */
    private fun atomClass(atom: String) = atom.substringBefore('#').removeSuffix("^")

    /**
     * The package ties among [references] (from, to atoms, weight), Q67: two classes of one package, one referring to
     * the other. Not a subtype's reference to its supertype (a framework's base class, R081), not the parts of one
     * class; one pair per class pair, the parts referring most (R081: a class split in two counted each use twice).
     * Null when there are none.
     */
    fun subtreeTies(references: Collection<Triple<String, String, Int>>, supertypes: Set<Pair<String, String>>, level: Int): me.blzr.gda.optimize.SubtreeTies? {
        val best = HashMap<Pair<String, String>, Pair<Pair<String, String>, Int>>()
        for ((from, to, weight) in references) {
            val a = atomClass(from)
            val b = atomClass(to)
            if (a == b || (from to to) in supertypes) continue
            if (a.substringBeforeLast('.', "") != b.substringBeforeLast('.', "")) continue
            val classes = if (a < b) a to b else b to a
            val atoms = if (from < to) from to to else to to from
            val known = best[classes]
            if (known == null || weight > known.second) best[classes] = atoms to weight
        }
        return if (best.isEmpty()) null else me.blzr.gda.optimize.SubtreeTies(level, best.values.mapTo(HashSet()) { it.first })
    }

    /** The prefix of a planned consumer's module id (D065). */
    const val CONSUMER = "consumer:"

    /** SL6 (D195): 5 dropped three Disagree verdicts on four targets and no Agree; 3 and 10 did the same on POI. */
    const val DEFAULT_PAIR_PULL_CAP = 5.0

    /** `a.b.*`: every class under package `a.b`; `a.B`: that class and its nested classes. */
    fun matches(cls: String, pattern: String): Boolean =
        if (pattern.endsWith(".*")) cls.startsWith(pattern.removeSuffix("*")) else cls == pattern || cls.startsWith("$pattern$")

    /** Annotations of declarative clients and DTOs. */
    private val CONTRACT_ANNOTATIONS = setOf(
        "io.micronaut.http.client.annotation.Client", "io.micronaut.core.annotation.Introspected",
        "io.micronaut.serde.annotation.Serdeable", "io.micronaut.serde.annotation.Serdeable.Serializable",
        "io.micronaut.serde.annotation.Serdeable.Deserializable", "kotlinx.serialization.Serializable",
    )

    /** Annotations that make a class a bean the container wires in, often through an interface only. */
    /** Annotations that make a class a bean besides [BEAN_ANNOTATIONS]: controllers, repositories, factories (D085). */
    private val STEREOTYPES = setOf(
        "io.micronaut.http.annotation.Controller", "io.micronaut.data.annotation.Repository",
        "io.micronaut.data.jdbc.annotation.JdbcRepository", "io.micronaut.context.annotation.Factory",
        "org.springframework.stereotype.Component", "org.springframework.stereotype.Service",
        "org.springframework.stereotype.Repository", "org.springframework.stereotype.Controller",
        "org.springframework.web.bind.annotation.RestController",
    )

    private val BEAN_ANNOTATIONS = setOf(
        "jakarta.inject.Singleton", "javax.inject.Singleton", "io.micronaut.context.annotation.Prototype",
        "io.micronaut.context.annotation.Bean", "io.micronaut.context.annotation.Context", "jakarta.inject.Named",
    )

    /**
     * SL6 (D195): a class referred to from more than [threshold] packages other than its own is a utility (constants,
     * byte readers, marker annotations). Each reference to it pulls `threshold / packages` of its weight in the
     * modularity term, so all its users together pull as much as [threshold] packages would. Its weight, which the
     * module dependencies, the layers and the vendors count, is unchanged. 0 (the default) turns it off: on four targets
     * (R171, R172) it changed no move, the pair's saturation ([pairPull]) doing the work; to recheck on others.
     */
    fun utilityPull(edges: List<Edge>, threshold: Int): List<Edge> {
        if (threshold <= 0) return edges
        val packages = HashMap<String, MutableSet<String>>()
        for (edge in edges) {
            val from = packageOf(edge.from.atom)
            if (from != packageOf(edge.to.atom)) packages.getOrPut(edge.to.atom) { HashSet() } += from
        }
        return edges.map { edge ->
            val fanIn = packages[edge.to.atom]?.size ?: 0
            if (fanIn <= threshold) edge else edge.copy(pull = edge.weight * threshold.toDouble() / fanIn)
        }
    }

    /**
     * D199: compiling a class that uses another takes that one's supertypes, transitively: Kotlin and Java resolve a
     * member through them, so their modules must be on the user's compile classpath (R180, disagreement 83: a class's
     * move took a module dependency away from its users that its supertype, left behind, kept). Per user, an edge of
     * weight 1 and no pull to each ancestor of a class it refers to, unless it refers to that ancestor already: module
     * dependencies, layers, cycles and closures see the need; the modularity term doesn't, so base classes draw no one.
     */
    fun compileSupertypes(edges: List<Edge>, supertypes: Set<Pair<String, String>>, atoms: Set<String>): List<Edge> {
        val parents = supertypes.filter { (sub, sup) -> sub != sup && sub in atoms && sup in atoms }.groupBy({ it.first }, { it.second })
        if (parents.isEmpty()) return emptyList()
        val ancestors = HashMap<String, Set<String>>()
        fun ancestorsOf(atom: String): Set<String> = ancestors.getOrPut(atom) {
            val seen = HashSet<String>()
            val queue = ArrayDeque(parents[atom].orEmpty())
            while (queue.isNotEmpty()) {
                val next = queue.removeFirst()
                if (next != atom && seen.add(next)) queue += parents[next].orEmpty()
            }
            seen
        }
        val existing = edges.mapTo(HashSet()) { it.from.atom to it.to.atom }
        val implied = LinkedHashSet<Pair<String, String>>()
        for (edge in edges) {
            val user = edge.from.atom
            for (ancestor in ancestorsOf(edge.to.atom)) if (ancestor != user && (user to ancestor) !in existing) implied += user to ancestor
        }
        return implied.map { (from, to) -> Edge(Member(from), Member(to), 1, pull = 0.0, compileOnly = true) }
    }

    /**
     * SL6 (D195): a class pair's pull in the modularity term saturates at [cap], shared among its members' edges. Past a
     * few references, more of them from one class to one other don't tie the two closer: a lookup table naming 85 enum
     * constants, a mapper calling one save helper 90 times, a command calling its store 30 times (R164, R168, R169). Its
     * weight, which module dependencies, layers and vendors count, is unchanged. 0 turns it off.
     */
    fun pairPull(edges: List<Edge>, cap: Double): List<Edge> {
        if (cap <= 0.0) return edges
        val pairPull = edges.groupBy { it.from.atom to it.to.atom }.mapValues { (_, e) -> e.sumOf { it.pull } }
        return edges.map { edge ->
            val total = pairPull.getValue(edge.from.atom to edge.to.atom)
            if (total <= cap) edge else edge.copy(pull = edge.pull * cap / total)
        }
    }

    /** An atom's package: its class's name up to the last dot (a Python module's, its package's). */
    private fun packageOf(atom: String) = classOf(atom).substringBeforeLast('.', "")

    /** The class an atom stands for: without its project (`@:p`) or its part (`#2`). */
    fun classOf(atom: String) = atom.substringBefore('@').substringBefore('#')

    /** The package group of [cls] in [project]: the same package name in two projects is two groups. */
    fun packageGroup(project: String, cls: String) = "$project/${cls.substringBeforeLast('.', "<default>")}"
}
