package me.blzr.gda.optimize

/**
 * Packages a module adopted (Q23): classes moved to another module keep their package, to keep a pull request small,
 * so a module ends up holding packages that name another module. Each module has its own package; a package outside
 * it is adopted, and renaming it under the module's own package is a pull request of its own.
 *
 * A package names a module when one of its segments is the module's name (`appweb` for `:app-web`, `acme` for
 * `:lib-acme`). A module's own package: configured; else the package named after it that holds most of its classes;
 * else the deepest prefix 90% of its classes share, unless that prefix names another module (the module lives in
 * another's package wholesale: its own is proposed as `<root>.<name>`).
 */
object ModulePackages {
    /**
     * [classes] classes of package [pkg] sit in [module]; the package names module [from] (null: none); rename it to
     * [rename], under a package that doesn't exist yet when [proposed].
     */
    data class Adopted(val module: String, val pkg: String, val classes: Int, val from: String?, val rename: String, val proposed: Boolean = false)

    fun packageOf(cls: String) = cls.substringBefore('@').substringBeforeLast('.', "")

    /** The package segments that name [module]: its name without separators, and without a leading `lib`. */
    fun nameKeys(module: String): Set<String> {
        val parts = module.substringAfterLast(':').lowercase().split('-', '_').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptySet()
        val stripped = (if (parts.size > 1 && parts.first() == "lib") parts.drop(1) else parts).joinToString("")
        return setOf(parts.joinToString(""), stripped)
    }

    /**
     * Where a package's name ends, if it names something: the deepest end of a run of consecutive segments that joined
     * is a key (`appweb` + `api` for `:app-web-api`), with the key; the longest run wins at one end.
     */
    private fun nameEnd(segments: List<String>, isKey: (String) -> Boolean): Pair<Int, String>? {
        for (end in segments.indices.reversed()) {
            for (start in 0..end) {
                val joined = segments.subList(start, end + 1).joinToString("")
                if (isKey(joined)) return end to joined
            }
        }
        return null
    }

    /** The module a package names ([names]: key → module). */
    private fun namedBy(pkg: String, names: Map<String, String>): String? =
        nameEnd(pkg.split('.')) { it in names }?.let { names[it.second] }

    private fun names(modules: Collection<String>): Map<String, String> {
        val all = modules.flatMap { m -> nameKeys(m).map { it to m } }
        // A segment naming two modules names neither.
        return all.groupBy({ it.first }, { it.second }).filterValues { it.distinct().size == 1 }.mapValues { it.value.first() }
    }

    /**
     * Each module's own package, by the rules above; a module without one is absent. [depth] > 0 fixes how many
     * segments an own package has (a project's convention: `com.example.app` is 3); 0 takes the deepest that fits.
     */
    fun own(classesOf: Map<String, Collection<String>>, configured: Map<String, String>, depth: Int = 0, share: Double = 0.9, minDepth: Int = 3): Map<String, String> {
        val names = names(classesOf.keys)
        val inferred = classesOf.mapNotNull { (module, classes) ->
            configured[module]?.let { return@mapNotNull module to it }
            val packages = classes.map(::packageOf).filter { it.isNotEmpty() }
            if (packages.isEmpty()) return@mapNotNull null
            val keys = nameKeys(module)
            // The prefix ending in a segment named after the module, holding the most of its classes.
            val named = packages.mapNotNull { pkg ->
                val segments = pkg.split('.')
                // Named after the module: as deep as its name, whatever the convention (`com.example.vendor.acme`).
                val (at, _) = nameEnd(segments) { it in keys } ?: return@mapNotNull null
                segments.take(at + 1).joinToString(".")
            }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            if (named != null) return@mapNotNull module to named
            val counts = HashMap<String, Int>()
            for (pkg in packages) {
                val segments = pkg.split('.')
                val depths = if (depth > 0) listOf(depth).filter { it <= segments.size } else (minDepth..segments.size).toList()
                for (d in depths) counts.merge(segments.take(d).joinToString("."), 1, Int::plus)
            }
            val common = counts.filter { (_, n) -> n >= share * packages.size }.maxByOrNull { it.key.count { c -> c == '.' } }?.key
            common?.takeIf { namedBy(it, names).let { other -> other == null || other == module } }?.let { module to "?$it" }
        }.toMap()
        // A shared prefix (`com.example.vendor` in three modules) is nobody's own (R043).
        val shared = inferred.values.filter { it.startsWith("?") }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        return inferred.filterValues { it !in shared }.mapValues { it.value.removePrefix("?") }
    }

    /**
     * Every package a module holds outside its own, largest first. A vendor's package (named by a vendor keyword in
     * [vendorWords], `com.example.vendor.acme`) is never adopted: vendor code living in its vendor's package is the
     * convention, wherever the module (the user, R043).
     */
    fun adopted(classesOf: Map<String, Collection<String>>, own: Map<String, String>, vendorWords: Set<String> = emptySet()): List<Adopted> {
        val names = names(classesOf.keys + own.keys)
        val words = vendorWords.map { it.lowercase() }.toSet()
        fun isVendorPackage(pkg: String): Boolean {
            val segments = pkg.split('.')
            val naming = nameEnd(segments) { it in names }?.second
            // Named by a vendor's word, or by a module whose name holds one (`acme` + `sync` for `:lib-acme-sync`).
            return if (naming != null) segments.any { it in words && it in naming } else segments.any { it in words }
        }
        val result = mutableListOf<Adopted>()
        for ((module, classes) in classesOf) {
            val home = own[module]
            for ((pkg, members) in classes.groupBy(::packageOf)) {
                if (pkg.isEmpty() || (home != null && (pkg == home || pkg.startsWith("$home.")))) continue
                if (isVendorPackage(pkg)) continue
                val byOwn = own.entries.filter { (other, prefix) -> other != module && (pkg == prefix || pkg.startsWith("$prefix.")) }
                    .maxByOrNull { it.value.length }
                val from = byOwn?.key ?: namedBy(pkg, names)?.takeIf { it != module }
                if (from == null && home == null) continue
                val base = home ?: pkg.split('.').take(2).joinToString(".") + "." + nameKeys(module).last()
                val prefix = byOwn?.value ?: from?.let { f ->
                    val segments = pkg.split('.')
                    nameEnd(segments) { it in nameKeys(f) }?.let { (end, _) -> segments.take(end + 1).joinToString(".") }
                }
                val tail = if (prefix != null) pkg.removePrefix(prefix).removePrefix(".") else pkg.substringAfterLast('.')
                result += Adopted(module, pkg, members.size, from, if (tail.isEmpty()) base else "$base.$tail", proposed = home == null)
            }
        }
        return result.sortedWith(compareByDescending<Adopted> { it.classes }.thenBy { it.module }.thenBy { it.pkg })
    }

    /** The report section: each module's own package and its adopted ones, each a rename of its own. */
    fun section(own: Map<String, String>, adopted: List<Adopted>, limit: Int = 40): String = buildString {
        if (adopted.isEmpty()) return ""
        appendLine("## Adopted packages")
        appendLine()
        appendLine(
            "Packages a module holds outside its own package (Q23), mostly left by moves that kept the package to keep a pull " +
                "request small. Renaming one under the module's package is a pull request of its own. A package names a module " +
                "when a segment is the module's name; a module's own package is the run's `package.<module>`, else the one named " +
                "after it, else the prefix 90% of its classes share; frozen (generated) modules aside. *Proposed*: the module " +
                "lives in another's package wholesale; set `package.<module>` to choose its own. " +
                "${adopted.size} adopted packages, ${adopted.sumOf { it.classes }} classes, in ${adopted.map { it.module }.distinct().size} modules.",
        )
        appendLine()
        appendLine("| Module | Its package | Adopted package | Classes | Names module | Rename to |")
        appendLine("| --- | --- | --- | ---: | --- | --- |")
        for (a in adopted.take(limit)) {
            val rename = "`${a.rename}`" + if (a.proposed) " (proposed)" else ""
            appendLine("| ${a.module} | ${own[a.module]?.let { "`$it`" } ?: "none"} | `${a.pkg}` | ${a.classes} | ${a.from ?: ""} | $rename |")
        }
        if (adopted.size > limit) appendLine("| … | | ${adopted.size - limit} more | ${adopted.drop(limit).sumOf { it.classes }} | | |")
        appendLine()
    }
}
