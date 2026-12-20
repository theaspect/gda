package me.blzr.gda.structure

/**
 * Gathering enums (F12, D181): an enum whose constants each belong to another part of the build, so it holds every
 * part's knowledge and each new case edits its module and reruns all that depends on it (the owner, 2026-12-20: "when
 * things from different modules fall into one enum"). Read from who uses each constant:
 *
 * - **Shared users** touch many of its constants (more than a third, at least [SHARED_MIN]): its switches, lists,
 *   converters and registries, the code a split turns into a lookup or a method on the type.
 * - **Own users** touch a few: a constant's own classes (its handler, its parameters, its API). Constants sharing an own
 *   user are one **group**.
 *
 * - **Case classes** are own users naming one constant, named after it, and holding it as their identity: read in a
 *   constructor (passed to a base, a property set) or a getter (`override val kind get() = IMPORT`). A class only
 *   comparing with it (`require(kind == IMPORT)`) or passing it as an argument is a feature of that case, not its
 *   implementation (R153). A vocabulary (colours, field names, states) has no case classes.
 * - **Already keyed**: most case classes extend one base: the cases are classes already, the enum their tag.
 *
 * A normal enum is a vocabulary, or keeps its case classes in its module unswitched. A gathering one has case classes
 * in other modules (or switches there). The strategy follows where the case classes live:
 *
 * - **sealed**: every user in the enum's module, switched over in two places or more: a sealed interface, a subclass
 *   per case carrying its behaviour, the `when`s still exhaustive (Kotlin: same module and package).
 * - **enums**: each case's classes in one module, the cases spread over two modules or more: an enum per module behind
 *   an interface the shared code takes, each module owning its cases.
 * - **beans**: a case's classes spread over several modules: an interface in the enum's module and an implementation
 *   per case as a bean where it is used, found through a registry by id.
 */
object GatheringEnums {
    /**
     * [MOVE]: the cases are already subclasses of one base, each passing its constant (the dispatch exists): move the
     * enum next to them instead of reshaping it. [UNTAG]: such a hierarchy inside the enum's module: the base sealed,
     * the tag dropped.
     */
    enum class Strategy { KEEP, SEALED, ENUMS, BEANS, MOVE, UNTAG }

    /** Constants sharing an own user, and those users. */
    data class Group(val constants: List<String>, val users: Set<String>)

    data class Finding(
        val enum: String,
        val module: String,
        val constants: Int,
        val groups: List<Group>,
        /** Each case with classes of its own: the constant → its case classes. */
        val cases: Map<String, Set<String>>,
        /** Classes touching many of its constants: switches, lists, registries. */
        val shared: Set<String>,
        /** Own users per module. */
        val users: Map<String, Int>,
        /** Shared users per module. */
        val switched: Map<String, Int>,
        val strategy: Strategy,
    ) {
        val foreign get() = users.filterKeys { it != module }.values.sum() + switched.filterKeys { it != module }.values.sum()
    }

    /** Fewer constants than this is a flag, not a registry. */
    const val MIN_CONSTANTS = 4

    /** The fewest constants a shared user touches (more than a third of them, and at least this). */
    const val SHARED_MIN = 3

    /** The fewest cases with classes of their own (and a quarter of the constants used) for a registry, not a vocabulary. */
    const val MIN_CASES = 3

    /** `CE_AUTO_MERGE` → `ceautomerge`: what a case class's name holds; null when too short to tell. */
    private fun stem(constant: String) = constant.replace("_", "").lowercase().takeIf { it.length >= 3 }

    private fun names(cls: String, constant: String) =
        stem(constant)?.let { it in cls.substringAfterLast('.').substringBefore('$').lowercase() } == true

    fun find(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet()): List<Finding> {
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        val constants = bytecode.values.flatMap { it.enumConstants.entries }.associate { it.key to it.value }
            .filter { (enum, list) -> list.size >= MIN_CONSTANTS && enum !in exclude }
        if (constants.isEmpty()) return emptyList()
        // enum → user → the constants it names. A nested class folds into its top-level class (a `when`'s mapping too).
        val touched = HashMap<String, HashMap<String, MutableSet<String>>>()
        // enum → user → the constants it holds as its identity: read in a constructor or a getter.
        val identity = HashMap<String, HashMap<String, MutableSet<String>>>()
        for (read in bytecode.values) for (r in read.references) {
            val names = constants[r.toClass] ?: continue
            if (r.fromClass == r.toClass || r.fromClass in exclude || r.toMember !in names) continue
            touched.getOrPut(r.toClass) { HashMap() }.getOrPut(r.fromClass) { HashSet() } += r.toMember
            val member = r.fromMember.substringAfterLast('.')
            if (member == "<init>" || member.startsWith("get")) identity.getOrPut(r.toClass) { HashMap() }.getOrPut(r.fromClass) { HashSet() } += r.toMember
        }
        val baseOf = bytecode.values.flatMap { it.classShapes }.associate { it.cls to it.supertypes.firstOrNull() }
        for (read in bytecode.values) for (site in read.switches) {
            if (site.enum !in constants || site.cls == site.enum || site.cls in exclude) continue
            touched.getOrPut(site.enum) { HashMap() }.getOrPut(site.cls) { HashSet() } += site.cases
        }
        return touched.mapNotNull { (enum, byUser) ->
            val module = moduleOf[enum] ?: return@mapNotNull null
            val n = constants.getValue(enum).size
            val threshold = maxOf(SHARED_MIN, (n + 2) / 3)
            val (shared, own) = byUser.entries.partition { it.value.size >= threshold }
            val groups = groups(own.associate { it.key to it.value })
            val held = identity[enum].orEmpty()
            val cases = own.filter { (user, named) -> named.size == 1 && names(user, named.single()) && named.single() in held[user].orEmpty() }
                .groupBy({ it.value.single() }, { it.key }).mapValues { it.value.toSet() }
            val caseClasses = cases.values.flatten()
            val base = caseClasses.mapNotNull { baseOf[it] }.filter { it != enum }.groupingBy { it }.eachCount().maxByOrNull { it.value }
            val keyed = base != null && base.value * 2 >= caseClasses.size
            val users = own.groupingBy { moduleOf[it.key] ?: "?" }.eachCount()
            val switched = shared.groupingBy { moduleOf[it.key] ?: "?" }.eachCount()
            val used = own.flatMap { it.value }.toSet().size
            val strategy = if (cases.size < maxOf(MIN_CASES, (used + 3) / 4)) Strategy.KEEP else strategy(module, cases, switched, moduleOf, keyed)
            Finding(enum, module, n, groups, cases, shared.map { it.key }.toSet(), users, switched, strategy)
        }.sortedWith(compareByDescending<Finding> { it.foreign }.thenBy { it.enum })
    }

    private fun strategy(module: String, cases: Map<String, Set<String>>, switched: Map<String, Int>, moduleOf: Map<String, String>, keyed: Boolean): Strategy {
        // A case's home: the modules of its classes besides the enum's (its parameters often sit beside the enum).
        val homes = cases.values.map { classes -> classes.mapNotNull { moduleOf[it] }.toSet().minus(module) }
        if (keyed) return if (homes.all { it.isEmpty() }) Strategy.UNTAG else Strategy.MOVE
        val foreignSwitches = switched.keys.any { it != module }
        if (homes.all { it.isEmpty() } && !foreignSwitches) {
            return if (switched.values.sum() >= 2) Strategy.SEALED else Strategy.KEEP
        }
        val single = homes.filter { it.isNotEmpty() }
        if (single.all { it.size == 1 } && single.map { it.single() }.toSet().size >= 2) return Strategy.ENUMS
        return Strategy.BEANS
    }

    /** Constants joined by a shared own user: union-find over each user's constants. */
    private fun groups(own: Map<String, Set<String>>): List<Group> {
        val parent = HashMap<String, String>()
        fun root(c: String): String {
            var x = c
            while (parent.getValue(x) != x) x = parent.getValue(x)
            return x
        }
        for (cs in own.values) for (c in cs) parent.putIfAbsent(c, c)
        for (cs in own.values) {
            val first = root(cs.first())
            for (c in cs) root(c).let { if (it != first) parent[it] = first }
        }
        val members = parent.keys.groupBy(::root)
        return members.values.map { cs ->
            val set = cs.toSet()
            Group(cs.sorted(), own.filterValues { users -> users.any { it in set } }.keys)
        }.sortedByDescending { it.constants.size }
    }

    private fun simple(cls: String) = cls.substringAfterLast('.')

    private fun example(f: Finding) = f.cases.entries.maxByOrNull { it.value.size }
        ?.let { (constant, classes) -> "`$constant`: " + classes.sorted().take(3).joinToString { "`${simple(it)}`" } }.orEmpty()

    private fun counts(m: Map<String, Int>, shown: Int = 4) = m.entries.sortedByDescending { it.value }
        .let { e -> e.take(shown).joinToString(", ") { "${it.key} ${it.value}" } + if (e.size > shown) ", …" else "" }

    private val advice = mapOf(
        Strategy.MOVE to "already classes of one base taking their constant: move the enum next to them, above its module",
        Strategy.UNTAG to "already subclasses of one base: make the base sealed, drop the tag",
        Strategy.SEALED to "a sealed interface, a subclass per case with its behaviour",
        Strategy.ENUMS to "an enum per module behind one interface",
        Strategy.BEANS to "an interface, a bean per case where it is used, a registry by id",
    )

    /**
     * The modules above each module: those depending on it, directly or through others ([dependsOn]: each module's direct
     * dependencies). A change to a class there reruns their tests.
     */
    fun above(dependsOn: Map<String, Set<String>>): Map<String, Int> {
        val users = HashMap<String, MutableSet<String>>()
        for ((module, deps) in dependsOn) for (d in deps) users.getOrPut(d) { HashSet() } += module
        return dependsOn.keys.associateWith { start ->
            val seen = HashSet<String>()
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty()) for (u in users[queue.removeFirst()].orEmpty()) if (seen.add(u)) queue += u
            seen.size
        }
    }

    /**
     * [changes]: commits per source file in the history window, read only when an enum is listed; [dependsOn]: each
     * module's direct dependencies. With both, each enum shows how often it changed and how many modules each change
     * reran: what an enum per module, or beans, would stop (D181, R153).
     */
    fun section(
        bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 20,
        changes: () -> Map<String, Int> = { emptyMap() }, dependsOn: Map<String, Set<String>> = emptyMap(),
    ): String = buildString {
        val all = find(bytecode, exclude)
        val found = all.filter { it.strategy != Strategy.KEEP }
        if (found.isEmpty()) return ""
        val history = changes()
        val sourceOf = bytecode.values.flatMap { it.sources.entries }.associate { it.key to it.value }
        val modulesAbove = above(dependsOn)
        // The costliest first: changes times the modules each reruns (R153: a key changed once a year is no priority).
        fun cost(f: Finding) = (sourceOf[f.enum]?.let { history[it] } ?: 0) * (modulesAbove[f.module] ?: 0)
        val ranked = if (history.isEmpty()) found else found.sortedByDescending(::cost)
        appendLine("## Gathering enums")
        appendLine()
        appendLine(
            "Enums whose constants each belong to another part of the build (F12, D181): every new case edits the enum's " +
                "module and reruns all that depends on it, and the enum holds each part's knowledge. *Own users* touch a few " +
                "constants (a case's handler, parameters, API); constants sharing one are a *group*. *Switched in*: classes " +
                "touching many constants (switches, lists, registries), what a split turns into a lookup or a method on the " +
                "type. *Cases*: constants with classes of their own, naming only that constant and named after it " +
                "(`IMPORT`: `ImportHandler`); an enum with few is a vocabulary and stays. *Split*: **sealed** when every case " +
                "class is in the enum's module and it is switched over in two places or more; **enums** when each case's " +
                "classes sit in one module and the cases in several; **beans** when a case's classes spread over several " +
                "modules. ${all.size - found.size} more enums of ${MIN_CONSTANTS}+ constants are vocabularies or keep their " +
                "cases together.",
        )
        appendLine()
        if (history.isNotEmpty()) {
            appendLine(
                "*Changed*: commits to the enum's file in the history window; *Modules above*: those depending on its module, " +
                    "whose tests each change reruns. Their product is what the split stops: a new case then edits its own module.",
            )
            appendLine()
        }
        appendLine("| Enum | Module | Constants | Cases | Own users by module | Switched in | Changed | Modules above | Split | For example |")
        appendLine("| --- | --- | ---: | ---: | --- | --- | ---: | ---: | --- | --- |")
        for (f in ranked.take(limit)) {
            val strategy = f.strategy.name.lowercase()
            appendLine(
                "| `${simple(f.enum)}` | ${f.module} | ${f.constants} | ${f.cases.size} | ${counts(f.users)} | " +
                    "${counts(f.switched).ifEmpty { "none" }} | ${sourceOf[f.enum]?.let { history[it] } ?: "–"} | " +
                    "${modulesAbove[f.module] ?: "–"} | **$strategy**: ${advice.getValue(f.strategy)} | ${example(f)} |",
            )
        }
        if (found.size > limit) appendLine("| ${found.size - limit} more | | | | | | | | | |")
        appendLine()
    }
}
