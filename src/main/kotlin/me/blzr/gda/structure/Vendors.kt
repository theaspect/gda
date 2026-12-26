package me.blzr.gda.structure

import me.blzr.gda.optimize.Problem

/**
 * Which classes and modules belong to which vendor (Q33–Q36): VendorA, VendorB and the like are meant as extensions of a
 * vendor-neutral core, which don't know each other.
 *
 * A class or module gets a vendor when one of the vendor's [keywords] equals one of its package segments (module path
 * segments for a module), one of the CamelCase words of its simple name, or starts its simple name, case-insensitive
 * (`JobVendorBPolicyExport` is VendorB's; `VendorAMapsSync` matches `vendoramaps`). A class with two vendors is a bridge, such as a
 * converter from one system to another. [overrides] set a class's vendors explicitly (empty: core). [allowed] are
 * vendor-to-vendor dependencies that are fine, such as `vendora` to `vendorc` (both CompanyA).
 */
data class Vendors(
    val keywords: Map<String, List<String>>,
    val overrides: Map<String, Set<String>> = emptyMap(),
    val allowed: Set<Pair<String, String>> = emptySet(),
    /** Correct names by content (Q71, D135): see [fromContent]. */
    val fromContent: Boolean = false,
) {
    fun ofClass(cls: String): Set<String> {
        overrides[cls]?.let { return it }
        val segments = cls.substringBeforeLast('.', "").split('.').map { it.lowercase() }
        val name = cls.substringAfterLast('.')
        val simple = name.lowercase()
        val words = name.split(Regex("(?<=[a-z0-9])(?=[A-Z])|_")).map { it.lowercase() }
        // A package segment starting with the keyword counts too (`acmeactivity`): its classes are that vendor's even
        // without the word in their names (R040, Q21).
        return matching { keyword -> segments.any { it.startsWith(keyword) } || keyword in words || simple.startsWith(keyword) }
    }

    /**
     * Labels by what a class refers to, correcting those by name (Q71, D135), from [byName] (atom → its vendors by
     * name, absent: core) and [references] (atom → the atoms it refers to): an atom set by an override keeps it.
     * - A core class referring to classes of one vendor only, at least [min] of them and at least a third of the
     *   labelled-or-not classes it refers to, is that vendor's: a neutral package name hid it (R079: an all-vendor
     *   package counted as core pulled a planner out of the vendor's module).
     * - A class one vendor's name labels that refers to at least two classes of another vendor it may not depend on is
     *   a bridge, the core's: it works across vendors (DISAGREEMENTS #9, set by hand until now).
     * Amended (R086's review, 11 of 29 right): references to the class's own subtypes don't count (a base class's
     * factory); a subclass of a core base other classes extend too stays as named (a registry's members: customer
     * configurations); a bridge needs at least three classes of the other vendor, or a third of its own vendor's (one
     * helper touching another vendor's fields is a leak to report, not a bridge). [supertypes]: atom → its supertypes.
     * Returns the atoms whose label changed, with the new label.
     */
    fun fromContent(
        byName: Map<String, Set<String>>,
        references: Map<String, Set<String>>,
        overridden: (String) -> Boolean,
        supertypes: Map<String, Set<String>> = emptyMap(),
        min: Int = 3,
    ): Map<String, Set<String>> {
        fun cls(atom: String) = atom.substringBefore('#').removeSuffix("^")
        val subtypes = supertypes.flatMap { (sub, sups) -> sups.map { cls(it) to cls(sub) } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        val changed = HashMap<String, Set<String>>()
        for ((atom, targets) in references) {
            if (atom.endsWith("^") || overridden(atom)) continue
            val own = cls(atom)
            val mySubtypes = subtypes[own].orEmpty()
            val others = targets.map(::cls).filter { it != own && it !in mySubtypes }.toSet()
            if (others.isEmpty()) continue
            val perVendor = others.mapNotNull { t -> byName[t]?.singleOrNull()?.let { it to t } }.groupBy({ it.first }, { it.second })
                .mapValues { it.value.toSet().size }
            val mine = byName[atom].orEmpty()
            if (mine.isEmpty()) {
                val vendor = perVendor.keys.singleOrNull() ?: continue
                val count = perVendor.getValue(vendor)
                // A member of a family: a core base several classes extend (D135 amended).
                val family = supertypes[atom].orEmpty().map(::cls).any { base -> byName[base].isNullOrEmpty() && subtypes[base].orEmpty().size >= 3 }
                if (!family && count >= min && count * 3 >= others.size) changed[atom] = setOf(vendor)
            } else if (mine.size == 1) {
                val vendor = mine.single()
                val ownCount = perVendor[vendor] ?: 0
                val crossed = perVendor.filter { (other, count) ->
                    other != vendor && (vendor to other) !in allowed && count >= 2 && (count >= min || count * 3 >= ownCount)
                }
                if (crossed.isNotEmpty()) changed[atom] = emptySet()
            }
        }
        return changed
    }

    /** The classes [fromContent] relabelled, for the report: each with its label by name and by content. */
    fun contentSection(relabelled: Map<String, Set<String>>, limit: Int = 40): String = buildString {
        if (relabelled.isEmpty()) return ""
        appendLine("## Vendor labels from content")
        appendLine()
        appendLine(
            "Classes whose label by name (`vendor.<name>` keywords) their references contradict (D135): a neutral name over " +
                "one vendor's code takes the vendor; a class named after one vendor working on another's is a bridge, the " +
                "core's. Set a class back with `vendor.class.<class>`.",
        )
        appendLine()
        appendLine("| Class | By name | By content |")
        appendLine("| --- | --- | --- |")
        for ((atom, label) in relabelled.entries.sortedBy { it.key }.take(limit)) {
            appendLine("| `$atom` | ${ofClass(atom.substringBefore('#').removeSuffix("^")).joinToString().ifEmpty { "core" }} | ${label.joinToString().ifEmpty { "core" }} |")
        }
        if (relabelled.size > limit) appendLine("| ${relabelled.size - limit} more | | |")
        appendLine()
    }

    /** A module's labels: a segment of its path equal to a keyword; a Python module's path splits on dots too (D147). */
    fun ofModule(path: String): Set<String> {
        val segments = path.split(':', '-', '/', '.').filter { it.isNotEmpty() }.map { it.lowercase() }
        return matching { it in segments }
    }

    /** Whether a class of [from] vendors may depend on a class of [to] vendors. Core depends on nothing vendor-specific. */
    fun mayDepend(from: Set<String>, to: Set<String>): Boolean =
        to.all { target -> target in from || from.any { (it to target) in allowed } }

    private fun matching(test: (String) -> Boolean) =
        keywords.filterValues { words -> words.any { test(it.lowercase()) } }.keys.toSet()

    val isEmpty get() = keywords.isEmpty() && overrides.isEmpty()
}

/** The vendor-boundary findings of a layout, for the report. */
object VendorReport {
    private const val ROWS = 25

    fun build(problem: Problem, vendors: Vendors, moduleOf: (String) -> String): String = buildString {
        val tags = problem.atoms.keys.associateWith(vendors::ofClass)
        val cross = mutableMapOf<Pair<String, String>, Int>()
        val coreToVendor = mutableMapOf<Pair<String, String>, Int>()
        for (edge in problem.edges) {
            if (edge.compileOnly) continue
            val from = tags.getValue(edge.from.atom)
            val to = tags.getValue(edge.to.atom)
            if (to.isEmpty() || vendors.mayDepend(from, to)) continue
            val target = if (from.isEmpty()) coreToVendor else cross
            target.merge(edge.from.atom to edge.to.atom, edge.weight, Int::plus)
        }

        appendLine("## Vendor boundaries")
        appendLine()
        appendLine("Vendors by keyword: " + vendors.keywords.entries.joinToString("; ") { "${it.key} (${it.value.joinToString()})" } +
            (if (vendors.allowed.isEmpty()) "" else ". Allowed: " + vendors.allowed.joinToString { "${it.first} → ${it.second}" }) + ".")
        val counts = tags.values.groupingBy { if (it.size > 1) "bridge" else it.firstOrNull() ?: "core" }.eachCount()
        appendLine("Classes: " + counts.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" } + ".")
        appendLine()

        appendLine("### Vendor → another vendor (${cross.values.sum()} references, ${cross.size} class pairs)")
        appendLine()
        appendLine("Each is a vendor class knowing another vendor's class. A class that only looks the same in both systems")
        appendLine("is often better duplicated on the user's side than shared.")
        appendLine()
        append(pairTable(cross, tags, moduleOf))

        appendLine("### Duplication candidates")
        appendLine()
        appendLine("Classes other vendors use, by the vendor using them: copy the class into that vendor's side (D045).")
        appendLine()
        appendLine("| Class | Its vendor | Used by vendor | Users | References |")
        appendLine("| --- | --- | --- | --- | --- |")
        cross.entries
            .groupBy({ it.key.second to label(tags.getValue(it.key.first)) }, { it.key.first to it.value })
            .entries.sortedByDescending { (_, users) -> users.sumOf { it.second } }
            .take(ROWS)
            .forEach { (key, users) ->
                appendLine("| ${key.first} | ${label(tags.getValue(key.first))} | ${key.second} | ${users.size} | ${users.sumOf { it.second }} |")
            }
        appendLine()

        appendLine("### Core → vendor (${coreToVendor.values.sum()} references, ${coreToVendor.size} class pairs)")
        appendLine()
        appendLine("Core classes knowing a vendor's class: extension-point candidates (an interface in the core the vendors")
        appendLine("implement), or the core class belongs on the vendor's side.")
        appendLine()
        appendLine("| Vendor class | Vendor | Core users | References | Strongest user |")
        appendLine("| --- | --- | --- | --- | --- |")
        coreToVendor.entries.groupBy({ it.key.second }, { it.key.first to it.value })
            .entries.sortedByDescending { (_, users) -> users.sumOf { it.second } }
            .take(ROWS)
            .forEach { (target, users) ->
                val strongest = users.maxBy { it.second }
                appendLine("| $target | ${label(tags.getValue(target))} | ${users.size} | ${users.sumOf { it.second }} | ${strongest.first} (${moduleOf(strongest.first)}) |")
            }
        appendLine()

        appendLine("### Vendor classes in core modules")
        appendLine()
        appendLine("| Module | Vendor classes | Examples |")
        appendLine("| --- | --- | --- |")
        problem.atoms.entries
            .map { (cls, _) -> moduleOf(cls) to cls }
            .filter { (module, cls) -> vendors.ofModule(module).isEmpty() && tags.getValue(cls).isNotEmpty() }
            .groupBy({ it.first }, { it.second })
            .entries.sortedByDescending { it.value.size }
            .forEach { (module, classes) ->
                val byVendor = classes.groupingBy { label(tags.getValue(it)) }.eachCount()
                appendLine("| $module | ${byVendor.entries.joinToString { "${it.key} ${it.value}" }} | ${classes.sorted().take(3).joinToString()} |")
            }
        appendLine()
    }

    private fun pairTable(pairs: Map<Pair<String, String>, Int>, tags: Map<String, Set<String>>, moduleOf: (String) -> String) =
        buildString {
            appendLine("| From | Vendor | To | Vendor | References |")
            appendLine("| --- | --- | --- | --- | --- |")
            for ((pair, weight) in pairs.entries.sortedByDescending { it.value }.take(ROWS)) {
                appendLine("| ${pair.first} (${moduleOf(pair.first)}) | ${label(tags.getValue(pair.first))} | ${pair.second} (${moduleOf(pair.second)}) | ${label(tags.getValue(pair.second))} | $weight |")
            }
            appendLine()
        }

    private fun label(tags: Set<String>) = if (tags.isEmpty()) "core" else tags.sorted().joinToString("+")
}
