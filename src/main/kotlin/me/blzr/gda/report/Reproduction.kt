package me.blzr.gda.report

import me.blzr.gda.optimize.Result
import java.io.File
import java.util.Locale
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * A run anyone can repeat (RS2, D187): the target and its commit, gda's own version, and a fingerprint of the result,
 * so a rerun elsewhere says whether it reached the same recommendations. The search is deterministic (R164 run twice:
 * the same moves and costs); what varies is the input: another commit of the target, a history window ending at
 * another time, another gda.
 */
object Reproduction {
    /** gda's build: its version, the commit it was built from, and whether the working tree had uncommitted changes. */
    data class Build(val version: String, val commit: String, val dirty: Boolean) {
        override fun toString() = "$version (${commit.ifEmpty { "commit unknown" }.take(12)}${if (dirty) ", uncommitted changes" else ""})"
    }

    fun gda(): Build {
        val properties = Properties()
        Reproduction::class.java.getResourceAsStream("/me/blzr/gda/version.properties")?.use(properties::load)
        return Build(properties.getProperty("version", "unknown"), properties.getProperty("commit", ""), properties.getProperty("dirty") == "true")
    }

    /** The commit checked out at [dir]; null outside git. */
    fun commit(dir: File): String? = try {
        val process = ProcessBuilder("git", "rev-parse", "HEAD").directory(dir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        if (process.waitFor(1, TimeUnit.MINUTES) && process.exitValue() == 0) output else null
    } catch (_: Exception) {
        null
    }

    /**
     * The result as lines a rerun compares: `start`, `end`, then one `move <key> <delta>` per move, the key from the
     * moved nodes, where from and where to (a created group is "new"). After `#`, a description the comparison ignores.
     */
    fun fingerprint(result: Result): List<String> = listOf("start ${number(result.startCost)}", "end ${number(result.endCost)}") +
        result.moves.map { m ->
            val to = if (m.created.isEmpty()) m.to else "new"
            val key = Assessments.key(m.nodes.map { "${m.level}:$it" }, m.from.values, to).take(12)
            val what = if (m.nodes.size == 1) m.nodes.single() else "${m.nodes.size} ${if (m.level == 0) "classes" else "groups"}"
            "move $key ${number(m.delta)} # $what: ${m.from.values.toSortedSet().joinToString(",")} -> $to"
        }

    /** The fingerprint lines of a file: a fingerprint file itself, or a report holding one. */
    fun read(file: File): List<String> = file.readLines().map { it.trim() }.filter { FINGERPRINT_LINE.matches(it) }

    /**
     * The planned consumers' needs and the cuts that free them (D200), after the moves: `need <consumer> <classes>`, then
     * [Cuts.fingerprint]'s `cut` lines, so one run reproduces the cuts' numbers too.
     */
    fun consumers(needs: Map<String, Int>, cuts: List<me.blzr.gda.optimize.Cuts.Cut>): List<String> =
        needs.toSortedMap().map { (consumer, n) -> "need $consumer $n" } + me.blzr.gda.optimize.Cuts.fingerprint(cuts)

    /**
     * What differs between [expected] and [actual], line by line, descriptions aside; empty when they match. Only the
     * kinds of line [expected] holds are compared: a fingerprint from before the `need` and `cut` lines still reproduces.
     */
    fun compare(expected: List<String>, actualLines: List<String>): List<String> {
        fun bare(line: String) = line.substringBefore('#').trim()
        val kinds = expected.map { it.substringBefore(' ') }.toSet()
        val actual = actualLines.filter { it.substringBefore(' ') in kinds }
        val differences = mutableListOf<String>()
        for (i in 0 until maxOf(expected.size, actual.size)) {
            val want = expected.getOrNull(i)
            val got = actual.getOrNull(i)
            if (want != null && got != null && bare(want) == bare(got)) continue
            differences += "line ${i + 1}: expected `${want ?: "nothing"}`, got `${got ?: "nothing"}`"
        }
        return differences
    }

    /**
     * The report's section: what the run read (the target's repository and commit, the history window), what ran it
     * (gda, the JDK), and the fingerprint; with an expected fingerprint, whether this run reproduced it.
     */
    fun section(
        repository: String, wantedCommit: String, actualCommit: String?, historyDays: Int, historyUntil: String,
        fingerprint: List<String>, expected: Pair<String, List<String>>?,
    ): String = buildString {
        appendLine("## Reproduction")
        appendLine()
        appendLine("To repeat this run (RS2, D187): check out the target at its commit, run the same configuration with this gda, " +
            "and compare the fingerprint (`--expect <this report or its .fingerprint file>`).")
        appendLine()
        appendLine("- Target: ${repository.ifBlank { "repository not named (`target.repository`)" }} at `${actualCommit ?: "no git commit"}`" +
            when {
                wantedCommit.isBlank() -> "; the configuration names no commit (`target.commit`)"
                actualCommit != null && actualCommit.startsWith(wantedCommit) -> ", the commit the configuration names"
                else -> "; **the configuration names `$wantedCommit`: results may differ**"
            })
        if (historyDays > 0) appendLine("- History: $historyDays days" + if (historyUntil.isNotBlank()) " up to $historyUntil" else
            " up to the run's start, **not pinned**: set `historyUntil` (D134), or a rerun reads another window")
        appendLine("- gda: ${gda()}; JDK ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})")
        appendLine()
        appendLine("```text")
        fingerprint.forEach(::appendLine)
        appendLine("```")
        if (expected != null) {
            val differences = compare(expected.second, fingerprint)
            appendLine()
            if (differences.isEmpty()) appendLine("Reproduced: the fingerprint matches ${expected.first}.")
            else {
                appendLine("**Not reproduced**: ${differences.size} line(s) differ from ${expected.first}:")
                appendLine()
                differences.forEach { appendLine("- $it") }
            }
        }
        appendLine()
    }

    private val FINGERPRINT_LINE = Regex("""^(start|end) -?\d+\.\d$|^move \w{12} -?\d+\.\d( #.*)?$|^need \S+ \d+$|^cut \w{12}( \d+){4}( #.*)?$""")

    private fun number(value: Double) = "%.1f".format(Locale.ROOT, value)
}
