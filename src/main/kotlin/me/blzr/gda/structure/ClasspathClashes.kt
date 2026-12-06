package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import java.io.File
import java.util.zip.ZipFile

/**
 * Classpath clashes (B2): one class in two jars of an application's runtime classpath. Which copy loads depends on the
 * classpath's order; two copies that differ (a shaded old version, an API jar renamed between groups, a fork) make a
 * class behave by the order of jars. Read from the deployables' runtime jars (D120's read); a copy whose bytes are equal
 * (the same CRC) is only weight, a differing one is a risk.
 */
object ClasspathClashes {
    /** In [app], [first] and [second] both hold [classes] classes; [differing] of them with different bytes. */
    data class Clash(val app: String, val first: String, val second: String, val classes: Int, val differing: Int, val example: String)

    private val crcCache = HashMap<String, Map<String, Long>>()

    /** A jar's class files (multi-release and module descriptors aside) with their CRCs. */
    fun classes(file: File): Map<String, Long> = crcCache.getOrPut(file.path) {
        if (!file.isFile) return@getOrPut emptyMap()
        try {
            ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { e ->
                    e.name.endsWith(".class") && !e.name.startsWith("META-INF/") && !e.name.endsWith("module-info.class") && !e.name.endsWith("package-info.class")
                }.associate { it.name to it.crc }
            }
        } catch (_: Exception) { emptyMap() }
    }

    fun find(projects: List<ProjectInfo>): List<Clash> = projects.filter { it.deployable && it.runtimeArtifacts.isNotEmpty() }.flatMap { project ->
        val holders = HashMap<String, MutableList<Pair<String, Long>>>()
        for ((id, file) in project.runtimeArtifacts) for ((cls, crc) in classes(file)) holders.getOrPut(cls) { mutableListOf() } += LibraryWeight.key(id) to crc
        val byPair = HashMap<Pair<String, String>, MutableList<Pair<String, Boolean>>>()
        for ((cls, copies) in holders) {
            if (copies.size < 2) continue
            val sorted = copies.sortedBy { it.first }
            for (i in sorted.indices) for (j in i + 1 until sorted.size) {
                byPair.getOrPut(sorted[i].first to sorted[j].first) { mutableListOf() } += cls to (sorted[i].second != sorted[j].second)
            }
        }
        byPair.map { (pair, list) ->
            val example = (list.firstOrNull { it.second } ?: list.first()).first.removeSuffix(".class").replace('/', '.')
            Clash(project.path, pair.first, pair.second, list.size, list.count { it.second }, example)
        }
    }.sortedWith(compareByDescending<Clash> { it.differing }.thenByDescending { it.classes }.thenBy { it.app })

    fun section(clashes: List<Clash>, limit: Int = 25): String = buildString {
        if (clashes.isEmpty()) return ""
        // The same pair in several applications is one finding: shown once, with its applications.
        val grouped = clashes.groupBy { Triple(it.first, it.second, it.classes to it.differing) }
            .map { (k, of) -> of.first() to of.map { it.app }.sorted() }
            .sortedWith(compareByDescending<Pair<Clash, List<String>>> { it.first.differing }.thenByDescending { it.first.classes })
        appendLine("## Classpath clashes")
        appendLine()
        appendLine(
            "Classes held by two jars of an application's runtime classpath (B2): which copy loads depends on the order of " +
                "jars. *Differing*: copies with different bytes, a risk (an old shaded version, an API renamed between groups); " +
                "equal copies are only weight. Exclude one of the two from the build, or align their versions.",
        )
        appendLine()
        appendLine("| First jar | Second jar | Classes in both | Differing | Example | Applications |")
        appendLine("| --- | --- | ---: | ---: | --- | --- |")
        for ((c, apps) in grouped.take(limit)) appendLine("| `${c.first}` | `${c.second}` | ${c.classes} | ${c.differing} | `${c.example}` | ${apps.joinToString()} |")
        if (grouped.size > limit) appendLine("| ${grouped.size - limit} more | | | | | |")
        appendLine()
    }
}
