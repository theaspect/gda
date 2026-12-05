package me.blzr.gda.structure

import java.io.File

/**
 * Classes another project keeps a copy of (D068): a main source file at the same path under a source root
 * (`com/x/Foo.kt`) in both projects. Read from the sources only, so the other project's build never runs.
 *
 * An identical copy (the same code once comments and blank lines are gone) should be deleted there and taken from
 * the target's published artifact; a diverged one under the same name is a clash on any classpath holding both.
 */
object Copies {
    data class Copy(val key: String, val target: List<File>, val other: List<File>, val differing: Int) {
        val identical get() = differing == 0
    }

    private val SKIP = setOf("build", "out", ".git", ".gradle", ".idea", ".worktrees", "node_modules")
    private val SOURCE_ROOT = Regex("""(?:^|/)src/main/(?:kotlin|java|groovy)/(.+\.(?:kt|java|groovy))$""")

    /** Main source files by their path under the source root. */
    fun sources(projectDir: File): Map<String, List<File>> =
        projectDir.walkTopDown().onEnter { it.name !in SKIP }.filter { it.isFile }
            .mapNotNull { file ->
                val path = file.relativeTo(projectDir).invariantSeparatorsPath
                SOURCE_ROOT.find(path)?.groupValues?.get(1)?.let { it to file }
            }
            .groupBy({ it.first }, { it.second })

    /** The target's source files that [other] holds too, with how many lines differ (best pair). */
    fun find(target: File, other: File): List<Copy> {
        val ours = sources(target)
        return sources(other).mapNotNull { (key, theirs) ->
            val mine = ours[key] ?: return@mapNotNull null
            val differing = mine.minOf { a -> theirs.minOf { b -> differing(normalize(a.readText()), normalize(b.readText())) } }
            Copy(key, mine, theirs, differing)
        }.sortedWith(compareBy({ it.differing }, { it.key }))
    }

    /** The code's lines without comments, blank lines and indentation. */
    fun normalize(text: String): List<String> =
        text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines().map { it.replace(Regex("""//.*$"""), "").trim() }.filter { it.isNotEmpty() }

    /** Lines in one but not the other, as multisets: a cheap, order-blind size of the difference. */
    fun differing(a: List<String>, b: List<String>): Int {
        val counts = HashMap<String, Int>()
        a.forEach { counts.merge(it, 1, Int::plus) }
        b.forEach { counts.merge(it, -1, Int::plus) }
        return counts.values.sumOf { kotlin.math.abs(it) }
    }

    /**
     * Copies inside one build (D077): the same path under a source root in two modules, a class copied rather than
     * shared. Each with the modules holding it and how many lines differ between the closest two.
     */
    fun within(projectDir: File): List<Pair<String, Pair<List<File>, Int>>> =
        sources(projectDir).filterValues { it.size > 1 }.map { (key, files) ->
            val texts = files.map { normalize(it.readText()) }
            var best = Int.MAX_VALUE
            for (i in texts.indices) for (j in i + 1 until texts.size) best = minOf(best, differing(texts[i], texts[j]))
            key to (files to best)
        }.sortedWith(compareBy({ it.second.second }, { it.first }))

    fun withinSection(copies: List<Pair<String, Pair<List<File>, Int>>>, projectDir: File): String = buildString {
        if (copies.isEmpty()) return ""
        appendLine("## Copies inside the build")
        appendLine()
        appendLine(
            "Source files at the same path in several modules (D077): copied, not shared. Identical ones (0) can merge into " +
                "one module both use; diverged ones are two classes under one name.",
        )
        appendLine()
        appendLine("| File | Modules | Differing lines |")
        appendLine("| --- | --- | --- |")
        for ((key, found) in copies) {
            val modules = found.first.map { it.relativeTo(projectDir).invariantSeparatorsPath.substringBefore("/src/") }
            appendLine("| $key | ${modules.joinToString()} | ${found.second} |")
        }
        appendLine()
    }

    /** A report section: each copy, where the target keeps it, and what to do. */
    fun section(name: String, copies: List<Copy>, moduleOf: (String) -> String?, published: Set<String>): String = buildString {
        if (copies.isEmpty()) return ""
        appendLine("## Copies in $name")
        appendLine()
        appendLine(
            "Source files $name holds at the same path. Identical: delete the copy and take the class from a published " +
                "module (the optimizer counts it as used by $name). Diverged: two classes under one name, a clash on a " +
                "classpath holding both; merge by hand.",
        )
        appendLine()
        appendLine("| File | Module here | Differing lines | Status |")
        appendLine("| --- | --- | --- | --- |")
        for (copy in copies) {
            val module = moduleOf(copy.key) ?: "?"
            val status = when {
                copy.identical && module in published -> "identical: delete the copy"
                copy.identical -> "identical: publish, then delete the copy"
                module in published -> "**clash**: diverged, on $name's classpath"
                else -> "diverged"
            }
            appendLine("| ${copy.key} | $module | ${copy.differing} | $status |")
        }
        appendLine()
    }
}
