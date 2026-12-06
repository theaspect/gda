package me.blzr.gda.optimize

/**
 * Packages a module adopted (Q23): classes moved to another module keep their package, to keep a pull request small,
 * so a module ends up holding packages that name another module. Each module has its own package (configured, or the
 * deepest prefix most of its classes share); a package outside it is adopted, and renaming it under the module's own
 * package is a pull request of its own.
 */
object ModulePackages {
    /** [classes] classes of package [pkg] sit in [module]; the package names [from] (null: no module); rename to [rename]. */
    data class Adopted(val module: String, val pkg: String, val classes: Int, val from: String?, val rename: String)

    fun packageOf(cls: String) = cls.substringBefore('@').substringBeforeLast('.', "")

    /**
     * Each module's own package: [configured], else the deepest package prefix holding at least [share] of its
     * classes, of at least [minDepth] segments (`com.example.app`); a module without one has none.
     */
    fun own(classesOf: Map<String, Collection<String>>, configured: Map<String, String>, share: Double = 0.6, minDepth: Int = 3): Map<String, String> =
        classesOf.mapNotNull { (module, classes) ->
            configured[module]?.let { return@mapNotNull module to it }
            val packages = classes.map(::packageOf).filter { it.isNotEmpty() }
            if (packages.isEmpty()) return@mapNotNull null
            val counts = HashMap<String, Int>()
            for (pkg in packages) {
                val segments = pkg.split('.')
                for (depth in minDepth..segments.size) counts.merge(segments.take(depth).joinToString("."), 1, Int::plus)
            }
            counts.filter { (_, n) -> n >= share * packages.size }.maxByOrNull { it.key.count { c -> c == '.' } }?.let { module to it.key }
        }.toMap()

    /** Every package a module holds outside its own, largest first. */
    fun adopted(classesOf: Map<String, Collection<String>>, own: Map<String, String>): List<Adopted> {
        val result = mutableListOf<Adopted>()
        for ((module, classes) in classesOf) {
            val home = own[module] ?: continue
            for ((pkg, members) in classes.groupBy(::packageOf)) {
                if (pkg.isEmpty() || pkg == home || pkg.startsWith("$home.")) continue
                val from = own.entries.filter { (other, prefix) -> other != module && (pkg == prefix || pkg.startsWith("$prefix.")) }
                    .maxByOrNull { it.value.length }
                val tail = if (from != null) pkg.removePrefix(from.value).removePrefix(".") else pkg.substringAfterLast('.')
                result += Adopted(module, pkg, members.size, from?.key, if (tail.isEmpty()) home else "$home.$tail")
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
                "request small. Renaming one under the module's package is a pull request of its own. Own packages: the run's " +
                "`package.<module>`, else the deepest prefix 60% of a module's classes share. " +
                "${adopted.size} adopted packages, ${adopted.sumOf { it.classes }} classes, in ${adopted.map { it.module }.distinct().size} modules.",
        )
        appendLine()
        appendLine("| Module | Its package | Adopted package | Classes | Names module | Rename to |")
        appendLine("| --- | --- | --- | ---: | --- | --- |")
        for (a in adopted.take(limit)) appendLine("| ${a.module} | `${own[a.module]}` | `${a.pkg}` | ${a.classes} | ${a.from ?: ""} | `${a.rename}` |")
        if (adopted.size > limit) appendLine("| … | | ${adopted.size - limit} more | ${adopted.drop(limit).sumOf { it.classes }} | | |")
        appendLine()
    }
}
