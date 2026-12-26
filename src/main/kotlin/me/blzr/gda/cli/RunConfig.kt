package me.blzr.gda.cli

import me.blzr.gda.optimize.SizeMeasure
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.structure.Depth
import me.blzr.gda.structure.EntryPoints
import me.blzr.gda.structure.Vendors
import java.io.File
import java.util.Properties

/**
 * One `optimize` run, saved as a `.properties` file so it can be repeated and cited in the research journal
 * (`.claude/specs/60-research/runs/`). Command-line options override it. [project] is relative to the file, or absolute.
 */
data class RunConfig(
    val project: File? = null,
    val include: String? = null,
    val freeze: List<String> = emptyList(),
    /** Modules nothing moves into or out of, whose uses pin nothing (a library's examples, benchmarks, fuzzers; D184). */
    val closed: List<String> = emptyList(),
    /** Classes that stay where they are, such as the API another project takes as an artifact. */
    val pin: List<String> = emptyList(),
    val depth: Depth = Depth.MODULE,
    val maxMoves: Int = 50,
    /** The least a move must gain to be made (D156); 0: any gain. */
    val minGain: Double = 0.0,
    /** Drop the references of classes generated for others, such as Micronaut's wrappers (not lambdas). */
    val skipGenerated: Boolean = true,
    /** Save the moves every this many moves, so `--resume` can continue an interrupted run; 0 never. */
    val checkpointEvery: Int = 1,
    /** Recompute the cost from scratch every this many moves and stop on drift; 0 never. */
    val verifyEvery: Int = 10,
    /** Vendor rules (`vendor.<name>`, `vendor.allow`, `vendor.class.<class>`); empty: no vendor analysis. */
    val vendors: Vendors = Vendors(emptyMap()),
    /** What counts as called from outside, for the dead-code candidates (`entry.annotations`, `.supertypes`, `.classes`). */
    val entry: EntryPoints = EntryPoints(),
    /** Keep entry points (controllers, `main`, Lambda handlers) in their modules. */
    val pinEntryPoints: Boolean = true,
    /** Modules that are applications (nothing should depend on them); empty: the deployable projects. */
    val applications: List<String> = emptyList(),
    /** `A>B`: application A packages application B (the same service in another runtime). */
    val wraps: Set<Pair<String, String>> = emptySet(),
    /** Pin constants-only classes and beans nothing refers to directly: bytecode can't place them. */
    val pinUnplaceable: Boolean = true,
    /** Applications' closures follow build files' stale project declarations too (Q86). */
    val declaredDependencies: Boolean = false,
    /** Fetch a short summary of each conflicting library from its project site (Q75): opt-in, it goes on the network. */
    val describeLibraries: Boolean = false,
    /** Classes carrying one of these annotations stay put (Q31): a convention, such as entities in the domain module. */
    val pinAnnotations: List<String> = emptyList(),
    /** Split classes whose methods fall into unrelated groups into one atom per group (M1, D101); price with `classSplitWeight`. */
    val splitClasses: Boolean = false,
    /** Split core classes by vendor: each vendor's methods a part with its label (M1b, D103). */
    val splitVendors: Boolean = false,
    /** Split interfaces by their clients into role interfaces (Q64, D104: interface segregation). */
    val splitInterfaces: Boolean = false,
    /** Extract contracts so a vendor part or class can leave the core with the dependency inverted (M2, D106). */
    val extractContracts: Boolean = false,
    /** Read service registrations: providers are dead-code roots, the report lists them (SL1, D186). */
    val services: Boolean = false,
    /** Types split apart for security, such as a writing API beside its read API (D107): never split; holders reported. */
    val guarded: List<String> = emptyList(),
    /** API modules (Q43); empty: those whose path ends with `-api`. */
    val apiModules: List<String> = emptyList(),
    /** The layer order of the modules (DM6, D153), lowest first, each layer its modules; empty: none. */
    val layers: List<List<String>> = emptyList(),
    /**
     * Imports a module or package may not make (M10): `forbid.<name> = prefix,…`, the name a module's path without its
     * first colon (`a/b` for `:a:b`) or, at package depth, a package.
     */
    val forbid: Map<String, List<String>> = emptyMap(),
    /** How many days of git history weigh how often classes change (D044); 0: no history. */
    val historyDays: Int = 90,
    /** The history window's end (ISO date-time with offset), for a run reproducible after new commits (D134); empty: now. */
    val historyUntil: String = "",
    /** Which change metric reads the history (`commits`, `churn`, `none`). */
    val historyMetric: String = "commits",
    /** Teams by name, each a list of authors (names or emails), for Conway's law (D064); kept in private runs. */
    val teams: Map<String, List<String>> = emptyMap(),
    /** Commits touching more files than this say nothing about coupling (D071). */
    val coChangeMaxFiles: Int = 20,
    /** Pairs changed together fewer times than this are noise (D071). */
    val coChangeMin: Int = 2,
    /** A task id in a commit subject (D073). */
    val taskPattern: String = DEFAULT_TASK_PATTERN,
    /** A commit subject that marks a fix (D074). */
    val fixPattern: String = DEFAULT_FIX_PATTERN,
    /**
     * The Python that parses a Python project (D146, D147): a command on the PATH or a path to the interpreter; blank:
     * the first of `python3`, `python` that runs a Python 3 ([me.blzr.gda.python.SystemPython.find]).
     */
    val pythonExecutable: String = "",
    /** A Python project's modules by name (D151): each the files under the listed packages, or the listed files. */
    val pythonModules: Map<String, List<String>> = emptyMap(),
    /** A Python import inside a function, against one at load time (PY7); 0 drops it. */
    val deferredImportWeight: Double = 1.0,
    /** A class referred to from more than this many other packages is a utility whose references pull less (SL6, D195); 0: off. */
    val utilityFanIn: Int = 0,
    /** A class pair's pull in the modularity term saturates at this many references (SL6, D195); 0: off. */
    val pairPullCap: Double = me.blzr.gda.structure.StructureAdapter.DEFAULT_PAIR_PULL_CAP,
    /** A published library (SL5, D196): a moved class keeps its old module depending on its new one until a major release. */
    val compatibleMoves: Boolean = false,
    /** A Python import for the type checker only (`if TYPE_CHECKING:`), against one at load time (PY7); 0 drops it. */
    val typeOnlyImportWeight: Double = 1.0,
    /** Planned consumers (D065): another service → the classes it will take as a library (`a.B`, `a.b.*`). */
    val consumers: Map<String, List<String>> = emptyMap(),
    /** Per consumer: the modules it takes, published (D068); `consumer.<name>.modules`. */
    val consumerModules: Map<String, List<String>> = emptyMap(),
    /** Per consumer: library or annotation prefixes it can't load (D069); `consumer.<name>.forbid`. */
    val consumerForbid: Map<String, List<String>> = emptyMap(),
    /** Per consumer: the services whose providers it needs, through a loader it reaches (SL1, D186); `consumer.<name>.services`. */
    val consumerServices: Map<String, List<String>> = emptyMap(),
    /** The target's repository, for a rerun elsewhere (RS2, D187); `target.repository`. */
    val targetRepository: String = "",
    /** The target's commit this run is meant for: a checkout elsewhere is checked against it (RS2); `target.commit`. */
    val targetCommit: String = "",
    /** Per consumer: its source tree, compared for copies of the target's classes (D068); `consumer.<name>.copies`. */
    val consumerCopies: Map<String, String> = emptyMap(),
    /** The team's other repositories read with the target (D087): name → its directory, relative to the run file. */
    val repositories: Map<String, String> = emptyMap(),
    /** Per repository: the group of the target's artifacts it imports (`repository.<name>.group`); absent: any group. */
    val repositoryGroups: Map<String, String> = emptyMap(),
    /** Per repository: library or annotation prefixes it can't load from the target (`repository.<name>.forbid`, D069). */
    val repositoryForbid: Map<String, List<String>> = emptyMap(),
    /**
     * Which tests the skill runs in a worktree before and after a change (Q55): `dependents`, the changed modules and
     * those depending on them, or `all`. gda itself doesn't read it.
     */
    val verifyTests: String = "dependents",
    /** Modules' own packages (Q23): `package.<module>` (the path without its first colon, `a/b` for `:a:b`); others inferred. */
    val modulePackages: Map<String, String> = emptyMap(),
    /** Segments in a module's own package by the project's convention (`com.example.app`: 3, Q23); 0: inferred. */
    val packageDepth: Int = 0,
    /** Threads evaluating candidate moves; 0: one per processor. */
    val threads: Int = 0,
    val cost: StructureCost = StructureCost(),
) {
    /** Every setting, one `key = value` per line, in the file's own format. */
    fun describe(): List<String> = buildList {
        project?.let { add("project = ${it.path.replace(File.separatorChar, '/')}") }
        include?.let { add("include = $it") }
        add("freeze = ${freeze.joinToString(",")}")
        add("closed = ${closed.joinToString(",")}")
        add("target.repository = $targetRepository")
        add("target.commit = $targetCommit")
        add("pin = ${pin.joinToString(",")}")
        add("depth = ${depth.name.lowercase()}")
        add("maxMoves = $maxMoves")
        add("minGain = $minGain")
        add("skipGenerated = $skipGenerated")
        add("checkpointEvery = $checkpointEvery")
        add("verifyEvery = $verifyEvery")
        vendors.keywords.forEach { (name, words) -> add("vendor.$name = ${words.joinToString(",")}") }
        if (vendors.allowed.isNotEmpty()) add("vendor.allow = ${vendors.allowed.joinToString(",") { "${it.first}>${it.second}" }}")
        vendors.overrides.forEach { (cls, names) -> add("vendor.class.$cls = ${names.joinToString(",").ifEmpty { "core" }}") }
        if (vendors.fromContent) add("vendor.fromContent = true")
        add("entry.annotations = ${entry.annotations.sorted().joinToString(",")}")
        add("entry.supertypes = ${entry.supertypes.sorted().joinToString(",")}")
        add("entry.classes = ${entry.classes.sorted().joinToString(",")}")
        add("pinEntryPoints = $pinEntryPoints")
        add("applications = ${applications.joinToString(",")}")
        add("wraps = ${wraps.joinToString(",") { "${it.first}>${it.second}" }}")
        add("threads = $threads")
        add("pinUnplaceable = $pinUnplaceable")
        add("declaredDependencies = $declaredDependencies")
        add("describeLibraries = $describeLibraries")
        add("pinAnnotations = ${pinAnnotations.joinToString(",")}")
        add("splitClasses = $splitClasses")
        add("splitVendors = $splitVendors")
        add("splitInterfaces = $splitInterfaces")
        add("extractContracts = $extractContracts")
        add("services = $services")
        add("guarded = ${guarded.joinToString(",")}")
        add("apiModules = ${apiModules.joinToString(",")}")
        add("layers = ${layers.joinToString(" < ") { it.joinToString(",") }}")
        forbid.toSortedMap().forEach { (name, prefixes) -> add("forbid.$name = ${prefixes.joinToString(",")}") }
        add("historyDays = $historyDays")
        add("historyUntil = $historyUntil")
        add("historyMetric = $historyMetric")
        add("coChangeMaxFiles = $coChangeMaxFiles")
        add("coChangeMin = $coChangeMin")
        add("taskPattern = $taskPattern")
        add("fixPattern = $fixPattern")
        add("python.executable = $pythonExecutable")
        add("python.deferredImportWeight = $deferredImportWeight")
        add("utilityFanIn = $utilityFanIn")
        add("pairPullCap = $pairPullCap")
        add("compatibleMoves = $compatibleMoves")
        add("python.typeOnlyImportWeight = $typeOnlyImportWeight")
        pythonModules.forEach { (name, prefixes) -> add("python.module.$name = ${prefixes.joinToString(",")}") }
        teams.forEach { (team, authors) -> add("team.$team = ${authors.joinToString(",")}") }
        consumers.forEach { (consumer, classes) -> add("consumer.$consumer = ${classes.joinToString(",")}") }
        consumerModules.forEach { (consumer, modules) -> add("consumer.$consumer.modules = ${modules.joinToString(",")}") }
        consumerForbid.forEach { (consumer, prefixes) -> add("consumer.$consumer.forbid = ${prefixes.joinToString(",")}") }
        consumerServices.forEach { (consumer, services) -> add("consumer.$consumer.services = ${services.joinToString(",")}") }
        consumerCopies.forEach { (consumer, path) -> add("consumer.$consumer.copies = $path") }
        repositories.forEach { (name, path) -> add("repository.$name = $path") }
        repositoryGroups.forEach { (name, group) -> add("repository.$name.group = $group") }
        repositoryForbid.forEach { (name, prefixes) -> add("repository.$name.forbid = ${prefixes.joinToString(",")}") }
        add("verifyTests = $verifyTests")
        add("packageDepth = $packageDepth")
        modulePackages.forEach { (module, pkg) -> add("package.${module.removePrefix(":").replace(':', '/')} = $pkg") }
        add("cost.levelBase = ${cost.levelBase}")
        add("cost.sizeBase = ${cost.sizeBase}")
        add("cost.lambda = ${cost.lambda}")
        add("cost.nodeWeight = ${cost.nodeWeight}")
        add("cost.sizeMeasure = ${cost.sizeMeasure.name.lowercase()}")
        add("cost.edgeWeight = ${cost.edgeWeight}")
        add("cost.modularityWeight = ${cost.modularityWeight}")
        add("cost.modularityBase = ${cost.modularityBase}")
        add("cost.resolution = ${cost.resolution}")
        add("cost.resolutionBase = ${cost.resolutionBase}")
        add("cost.dependencyWeight = ${cost.dependencyWeight}")
        add("cost.misplacedWeight = ${cost.misplacedWeight}")
        add("cost.crossingWeight = ${cost.crossingWeight}")
        add("cost.crossingArcWeight = ${cost.crossingArcWeight}")
        add("cost.applicationArcWeight = ${cost.applicationArcWeight}")
        add("cost.foreignEntryWeight = ${cost.foreignEntryWeight}")
        add("cost.draggedWeight = ${cost.draggedWeight}")
        add("cost.newModuleWeight = ${cost.newModuleWeight}")
        add("cost.draggedBeanWeight = ${cost.draggedBeanWeight}")
        add("cost.libraryMBWeight = ${cost.libraryMBWeight}")
        add("cost.foreignVendorWeight = ${cost.foreignVendorWeight}")
        add("cost.repositoryMoveWeight = ${cost.repositoryMoveWeight}")
        add("cost.copyTieWeight = ${cost.copyTieWeight}")
        add("cost.missingLibraryWeight = ${cost.missingLibraryWeight}")
        add("cost.classSplitWeight = ${cost.classSplitWeight}")
        add("cost.splitScopeWeight = ${cost.splitScopeWeight}")
        add("cost.consumerApplicationWeight = ${cost.consumerApplicationWeight}")
        add("cost.consumerOutsideWeight = ${cost.consumerOutsideWeight}")
        add("cost.consumerForbiddenWeight = ${cost.consumerForbiddenWeight}")
        add("cost.contractWeight = ${cost.contractWeight}")
        add("cost.rebuildWeight = ${cost.rebuildWeight}")
        add("cost.teamWeight = ${cost.teamWeight}")
        add("cost.coChangeWeight = ${cost.coChangeWeight}")
        add("cost.subtreeTieWeight = ${cost.subtreeTieWeight}")
        add("cost.featureScatterWeight = ${cost.featureScatterWeight}")
        add("cost.libraryWeight = ${cost.libraryWeight}")
        add("cost.processorWeight = ${cost.processorWeight}")
        add("cost.cycleWeight = ${cost.cycleWeight}")
        add("cost.upwardWeight = ${cost.upwardWeight}")
        add("cost.displacedWeight = ${cost.displacedWeight}")
        add("cost.liftedWeight = ${cost.liftedWeight}")
        add("cost.forbiddenImportWeight = ${cost.forbiddenImportWeight}")
        add("cost.effectReadWeight = ${cost.effectReadWeight}")
        add("cost.effectWriteWeight = ${cost.effectWriteWeight}")
        add("cost.splitPackageWeight = ${cost.splitPackageWeight}")
    }

    companion object {
        private val COST_KEYS = listOf(
            "levelBase", "sizeBase", "lambda", "nodeWeight", "sizeMeasure", "edgeWeight", "modularityWeight",
            "modularityBase", "resolution", "resolutionBase", "dependencyWeight", "misplacedWeight", "crossingWeight", "crossingArcWeight", "applicationArcWeight", "foreignEntryWeight", "draggedWeight", "newModuleWeight", "draggedBeanWeight", "libraryMBWeight", "foreignVendorWeight", "repositoryMoveWeight", "copyTieWeight", "missingLibraryWeight", "classSplitWeight", "splitScopeWeight", "consumerApplicationWeight", "consumerOutsideWeight", "consumerForbiddenWeight", "contractWeight", "rebuildWeight", "teamWeight", "coChangeWeight", "subtreeTieWeight", "featureScatterWeight", "libraryWeight",
            "processorWeight", "cycleWeight", "upwardWeight", "displacedWeight", "liftedWeight", "forbiddenImportWeight", "effectReadWeight", "effectWriteWeight", "splitPackageWeight",
        ).map { "cost.$it" }

        /** `vendor.<name> = keywords`, `vendor.allow = a>b,...`, `vendor.class.<class> = names` or `core`, `vendor.fromContent`. */
        private fun vendorsOf(properties: Properties): Vendors {
            val keys = properties.stringPropertyNames().filter { it.startsWith("vendor.") }
            val keywords = keys.filter { it != "vendor.allow" && it != "vendor.fromContent" && !it.startsWith("vendor.class.") }
                .associate { it.removePrefix("vendor.") to list(properties.getProperty(it)) }
            val allowed = list(properties.getProperty("vendor.allow")).map {
                val (from, to) = it.split('>').map(String::trim)
                from to to
            }.toSet()
            val overrides = keys.filter { it.startsWith("vendor.class.") }.associate { key ->
                key.removePrefix("vendor.class.") to list(properties.getProperty(key)).filter { it != "core" }.toSet()
            }
            return Vendors(keywords.toSortedMap(), overrides, allowed, properties.getProperty("vendor.fromContent")?.trim()?.toBooleanStrict() ?: false)
        }

        const val DEFAULT_TASK_PATTERN = """\b[A-Z][A-Z0-9]+-\d+\b"""
        const val DEFAULT_FIX_PATTERN = """(?i)\b(fix(es|ed)?|bug|hotfix|revert)\b"""

        private fun list(text: String?) = text?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

        fun load(file: File): RunConfig {
            val properties = Properties().apply { file.reader().use(::load) }
            val known = setOf(
                "project", "include", "freeze", "closed", "target.repository", "target.commit", "pin", "depth", "maxMoves", "minGain", "skipGenerated", "checkpointEvery", "verifyEvery",
                "entry.annotations", "entry.supertypes", "entry.classes", "pinEntryPoints", "applications", "wraps", "threads", "pinUnplaceable", "declaredDependencies", "describeLibraries", "pinAnnotations", "splitClasses", "splitVendors", "splitInterfaces", "extractContracts", "services", "guarded", "apiModules", "layers", "historyDays", "historyUntil", "historyMetric", "coChangeMaxFiles", "coChangeMin", "taskPattern", "fixPattern", "python.executable", "python.deferredImportWeight", "python.typeOnlyImportWeight", "utilityFanIn", "pairPullCap", "compatibleMoves", "verifyTests", "packageDepth",
            ) + COST_KEYS
            val unknown = properties.stringPropertyNames().filterNot { it.startsWith("vendor.") || it.startsWith("python.module.") || it.startsWith("team.") || it.startsWith("consumer.") || it.startsWith("repository.") || it.startsWith("package.") || it.startsWith("forbid.") }.toSet() - known
            require(unknown.isEmpty()) { "Unknown keys in $file: $unknown" }

            fun text(key: String) = properties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
            fun number(key: String, default: Double) = text(key)?.toDouble() ?: default

            /** `<prefix><name><suffix>` keys; a name holds no dot. */
            fun named(prefix: String, suffix: String) = properties.stringPropertyNames().filter { key ->
                val rest = key.removePrefix(prefix)
                key.startsWith(prefix) && rest.endsWith(suffix) && '.' !in rest.removeSuffix(suffix)
            }.sorted()
            fun consumerKeys(suffix: String) = named("consumer.", suffix)
            fun repositoryKeys(suffix: String) = named("repository.", suffix)
            fun byName(keys: List<String>, prefix: String, suffix: String) = keys.associate { it.removePrefix(prefix).removeSuffix(suffix) to properties.getProperty(it).trim() }
            val badConsumerKeys = properties.stringPropertyNames().filter { it.startsWith("consumer.") } -
                listOf("", ".modules", ".forbid", ".copies", ".services").flatMap(::consumerKeys).toSet()
            require(badConsumerKeys.isEmpty()) { "Unknown keys in $file: $badConsumerKeys" }
            val badRepositoryKeys = properties.stringPropertyNames().filter { it.startsWith("repository.") } -
                listOf("", ".group", ".forbid").flatMap(::repositoryKeys).toSet()
            require(badRepositoryKeys.isEmpty()) { "Unknown keys in $file: $badRepositoryKeys" }

            val defaults = StructureCost()
            return RunConfig(
                project = text("project")?.let { path -> File(path).takeIf { it.isAbsolute } ?: File(file.absoluteFile.parentFile, path) }?.normalize(),
                include = text("include"),
                freeze = list(text("freeze")),
                closed = list(text("closed")),
                targetRepository = text("target.repository").orEmpty(),
                targetCommit = text("target.commit").orEmpty(),
                pin = list(text("pin")),
                depth = text("depth")?.let { Depth.valueOf(it.uppercase()) } ?: Depth.MODULE,
                maxMoves = text("maxMoves")?.toInt() ?: 50,
                minGain = text("minGain")?.toDouble() ?: 0.0,
                skipGenerated = text("skipGenerated")?.toBooleanStrict() ?: true,
                pinEntryPoints = text("pinEntryPoints")?.toBooleanStrict() ?: true,
                applications = list(text("applications")),
                wraps = list(text("wraps")).map { it.substringBefore('>').trim() to it.substringAfter('>').trim() }.toSet(),
                threads = text("threads")?.toInt() ?: 0,
                pinUnplaceable = text("pinUnplaceable")?.toBooleanStrict() ?: true,
                declaredDependencies = text("declaredDependencies")?.toBooleanStrict() ?: false,
                describeLibraries = text("describeLibraries")?.toBooleanStrict() ?: false,
                pinAnnotations = list(text("pinAnnotations")),
                splitClasses = text("splitClasses")?.toBooleanStrict() ?: false,
                splitVendors = text("splitVendors")?.toBooleanStrict() ?: false,
                splitInterfaces = text("splitInterfaces")?.toBooleanStrict() ?: false,
                extractContracts = text("extractContracts")?.toBooleanStrict() ?: false,
                services = text("services")?.toBooleanStrict() ?: false,
                guarded = list(text("guarded")),
                apiModules = list(text("apiModules")),
                layers = text("layers")?.split("<")?.map(::list)?.filter { it.isNotEmpty() }.orEmpty(),
                forbid = properties.stringPropertyNames().filter { it.startsWith("forbid.") }
                    .associate { it.removePrefix("forbid.") to list(properties.getProperty(it)) },
                historyDays = text("historyDays")?.toInt() ?: 90,
                historyUntil = text("historyUntil").orEmpty(),
                historyMetric = (text("historyMetric") ?: "commits").also { me.blzr.gda.history.ChangeMetrics.named(it) },
                coChangeMaxFiles = text("coChangeMaxFiles")?.toInt() ?: 20,
                coChangeMin = text("coChangeMin")?.toInt() ?: 2,
                taskPattern = (text("taskPattern") ?: DEFAULT_TASK_PATTERN).also { Regex(it) },
                fixPattern = (text("fixPattern") ?: DEFAULT_FIX_PATTERN).also { Regex(it) },
                pythonExecutable = text("python.executable") ?: "",
                deferredImportWeight = text("python.deferredImportWeight")?.toDouble() ?: 1.0,
                utilityFanIn = text("utilityFanIn")?.toInt() ?: 0,
                pairPullCap = text("pairPullCap")?.toDouble() ?: me.blzr.gda.structure.StructureAdapter.DEFAULT_PAIR_PULL_CAP,
                compatibleMoves = text("compatibleMoves")?.toBooleanStrict() ?: false,
                typeOnlyImportWeight = text("python.typeOnlyImportWeight")?.toDouble() ?: 1.0,
                pythonModules = properties.stringPropertyNames().filter { it.startsWith("python.module.") }.sorted()
                    .associate { it.removePrefix("python.module.") to list(properties.getProperty(it)) },
                teams = properties.stringPropertyNames().filter { it.startsWith("team.") }.sorted()
                    .associate { it.removePrefix("team.") to list(properties.getProperty(it)) },
                consumers = consumerKeys("").associate { it.removePrefix("consumer.") to list(properties.getProperty(it)) },
                consumerModules = consumerKeys(".modules")
                    .associate { it.removePrefix("consumer.").removeSuffix(".modules") to list(properties.getProperty(it)) },
                consumerForbid = consumerKeys(".forbid")
                    .associate { it.removePrefix("consumer.").removeSuffix(".forbid") to list(properties.getProperty(it)) },
                consumerServices = consumerKeys(".services")
                    .associate { it.removePrefix("consumer.").removeSuffix(".services") to list(properties.getProperty(it)) },
                consumerCopies = consumerKeys(".copies")
                    .associate { it.removePrefix("consumer.").removeSuffix(".copies") to properties.getProperty(it).trim() },
                repositories = byName(repositoryKeys(""), "repository.", ""),
                repositoryGroups = byName(repositoryKeys(".group"), "repository.", ".group"),
                repositoryForbid = byName(repositoryKeys(".forbid"), "repository.", ".forbid").mapValues { list(it.value) },
                verifyTests = (text("verifyTests") ?: "dependents").also {
                    require(it in setOf("dependents", "all")) { "verifyTests is dependents or all, not $it" }
                },
                packageDepth = text("packageDepth")?.toInt() ?: 0,
                modulePackages = properties.stringPropertyNames().filter { it.startsWith("package.") }.sorted()
                    .associate { ":" + it.removePrefix("package.").replace('/', ':') to properties.getProperty(it).trim() },
                checkpointEvery = text("checkpointEvery")?.toInt() ?: 1,
                verifyEvery = text("verifyEvery")?.toInt() ?: 10,
                vendors = vendorsOf(properties),
                entry = EntryPoints(
                    annotations = text("entry.annotations")?.let { list(it).toSet() } ?: EntryPoints.DEFAULT_ANNOTATIONS,
                    supertypes = text("entry.supertypes")?.let { list(it).toSet() } ?: EntryPoints.DEFAULT_SUPERTYPES,
                    classes = list(text("entry.classes")).toSet(),
                ),
                cost = StructureCost(
                    levelBase = number("cost.levelBase", defaults.levelBase),
                    sizeBase = number("cost.sizeBase", defaults.sizeBase),
                    lambda = number("cost.lambda", defaults.lambda),
                    nodeWeight = number("cost.nodeWeight", defaults.nodeWeight),
                    sizeMeasure = text("cost.sizeMeasure")?.let { SizeMeasure.valueOf(it.uppercase()) }
                        ?: defaults.sizeMeasure,
                    edgeWeight = number("cost.edgeWeight", defaults.edgeWeight),
                    modularityWeight = number("cost.modularityWeight", defaults.modularityWeight),
                    modularityBase = number("cost.modularityBase", defaults.modularityBase),
                    resolution = number("cost.resolution", defaults.resolution),
                    resolutionBase = number("cost.resolutionBase", defaults.resolutionBase),
                    dependencyWeight = number("cost.dependencyWeight", defaults.dependencyWeight),
                    misplacedWeight = number("cost.misplacedWeight", defaults.misplacedWeight),
                    crossingWeight = number("cost.crossingWeight", defaults.crossingWeight),
                    crossingArcWeight = number("cost.crossingArcWeight", defaults.crossingArcWeight),
                    applicationArcWeight = number("cost.applicationArcWeight", defaults.applicationArcWeight),
                    foreignEntryWeight = number("cost.foreignEntryWeight", defaults.foreignEntryWeight),
                    draggedWeight = number("cost.draggedWeight", defaults.draggedWeight),
                    newModuleWeight = number("cost.newModuleWeight", defaults.newModuleWeight),
                    draggedBeanWeight = number("cost.draggedBeanWeight", defaults.draggedBeanWeight),
                    libraryMBWeight = number("cost.libraryMBWeight", defaults.libraryMBWeight),
                    foreignVendorWeight = number("cost.foreignVendorWeight", defaults.foreignVendorWeight),
                    repositoryMoveWeight = number("cost.repositoryMoveWeight", defaults.repositoryMoveWeight),
                    copyTieWeight = number("cost.copyTieWeight", defaults.copyTieWeight),
                    missingLibraryWeight = number("cost.missingLibraryWeight", defaults.missingLibraryWeight),
                    classSplitWeight = number("cost.classSplitWeight", defaults.classSplitWeight),
                    splitScopeWeight = number("cost.splitScopeWeight", defaults.splitScopeWeight),
                    consumerApplicationWeight = number("cost.consumerApplicationWeight", defaults.consumerApplicationWeight),
                    consumerOutsideWeight = number("cost.consumerOutsideWeight", defaults.consumerOutsideWeight),
                    consumerForbiddenWeight = number("cost.consumerForbiddenWeight", defaults.consumerForbiddenWeight),
                    contractWeight = number("cost.contractWeight", defaults.contractWeight),
                    rebuildWeight = number("cost.rebuildWeight", defaults.rebuildWeight),
                    teamWeight = number("cost.teamWeight", defaults.teamWeight),
                    coChangeWeight = number("cost.coChangeWeight", defaults.coChangeWeight),
                    subtreeTieWeight = number("cost.subtreeTieWeight", defaults.subtreeTieWeight),
                    featureScatterWeight = number("cost.featureScatterWeight", defaults.featureScatterWeight),
                    libraryWeight = number("cost.libraryWeight", defaults.libraryWeight),
                    processorWeight = number("cost.processorWeight", defaults.processorWeight),
                    cycleWeight = number("cost.cycleWeight", defaults.cycleWeight),
                    upwardWeight = number("cost.upwardWeight", defaults.upwardWeight),
                    displacedWeight = number("cost.displacedWeight", defaults.displacedWeight),
                    liftedWeight = number("cost.liftedWeight", defaults.liftedWeight),
                    forbiddenImportWeight = number("cost.forbiddenImportWeight", defaults.forbiddenImportWeight),
                    effectReadWeight = number("cost.effectReadWeight", defaults.effectReadWeight),
                    effectWriteWeight = number("cost.effectWriteWeight", defaults.effectWriteWeight),
                    splitPackageWeight = number("cost.splitPackageWeight", defaults.splitPackageWeight),
                ),
            )
        }
    }
}
