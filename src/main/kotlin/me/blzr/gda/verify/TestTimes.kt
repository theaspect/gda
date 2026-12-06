package me.blzr.gda.verify

import java.io.File
import java.util.Locale

/**
 * The tests a build last ran, per module, from its JUnit XML reports (`<module>/build/test-results/test/TEST-*.xml`):
 * a change applied in a worktree is measured before and after (Q55). Only what the last run left counts, so run the
 * tests without the build cache: a module restored from it shows its original time.
 */
object TestTimes {
    data class Module(val suites: Int, val tests: Int, val failed: Int, val skipped: Int, val seconds: Double)

    private val SUITE = Regex("""<testsuite\b[^>]*>""")
    private val SKIP = setOf(".git", ".gradle", ".idea", ".worktrees", "node_modules", "src")

    private fun attribute(tag: String, name: String) = Regex("""\s$name="([^"]*)"""").find(tag)?.groupValues?.get(1)

    /** Per module path (`:a:b`, the root `:`), its suites' totals. */
    fun read(projectDir: File): Map<String, Module> {
        val reports = projectDir.walkTopDown()
            // Below a build directory only the test results matter.
            .onEnter { dir -> dir.name !in SKIP && (dir.parentFile?.name != "build" || dir.name == "test-results") }
            .filter { it.isFile && it.name.startsWith("TEST-") && it.extension == "xml" }
            .filter { it.parentFile.invariantSeparatorsPath.endsWith("build/test-results/test") }
        return reports.mapNotNull { file ->
            val tag = file.bufferedReader().use { reader -> SUITE.find(reader.readText().take(8192))?.value } ?: return@mapNotNull null
            val relative = file.relativeTo(projectDir).invariantSeparatorsPath.substringBefore("build/test-results/").trimEnd('/')
            val module = ":" + relative.replace('/', ':')
            fun count(name: String) = attribute(tag, name)?.toIntOrNull() ?: 0
            module to Module(1, count("tests"), count("failures") + count("errors"), count("skipped"), attribute(tag, "time")?.toDoubleOrNull() ?: 0.0)
        }.groupBy({ it.first }, { it.second }).mapValues { (_, suites) ->
            Module(suites.size, suites.sumOf { it.tests }, suites.sumOf { it.failed }, suites.sumOf { it.skipped }, suites.sumOf { it.seconds })
        }.toSortedMap()
    }

    /** `<module>.tests`, `.failed`, `.seconds` and the totals, for a properties file. */
    fun values(modules: Map<String, Module>): Map<String, Double> = buildMap {
        for ((module, m) in modules) {
            put("$module.tests", m.tests.toDouble())
            put("$module.failed", m.failed.toDouble())
            put("$module.seconds", m.seconds)
        }
        put("total.tests", modules.values.sumOf { it.tests }.toDouble())
        put("total.failed", modules.values.sumOf { it.failed }.toDouble())
        put("total.seconds", modules.values.sumOf { it.seconds })
    }

    /**
     * [values] as a properties file. A module path's `:` separates a key from its value in that format, so it is
     * escaped (F024: `--baseline` read gda's own file wrong).
     */
    fun propertiesText(values: Map<String, Double>): String =
        values.entries.joinToString("\n", postfix = "\n") { (key, value) -> "${key.replace(":", "\\:").replace("=", "\\=")} = $value" }

    /** A Markdown table of every module: tests, failed, seconds, before and after when [before] is given. */
    fun table(before: Map<String, Double>, after: Map<String, Double>): String {
        val modules = (before.keys + after.keys).map { it.substringBeforeLast('.') }.distinct().sortedWith(compareBy({ it == "total" }, { it }))
        fun cell(values: Map<String, Double>, key: String) = values[key]?.let { format(it) } ?: ""
        fun pair(key: String) = if (before.isEmpty()) cell(after, key) else "${cell(before, key)} → ${cell(after, key)}"
        return buildString {
            appendLine("| Module | Tests | Failed | Seconds |")
            appendLine("| --- | ---: | ---: | ---: |")
            for (module in modules) appendLine("| $module | ${pair("$module.tests")} | ${pair("$module.failed")} | ${pair("$module.seconds")} |")
        }
    }

    private fun format(value: Double) = if (value == Math.rint(value)) "%.0f".format(Locale.ROOT, value) else "%.1f".format(Locale.ROOT, value)
}
