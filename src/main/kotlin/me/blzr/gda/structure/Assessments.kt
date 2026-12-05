package me.blzr.gda.structure

import java.io.File
import java.security.MessageDigest

/**
 * The triage file (D072): every recommended move an assessing agent has judged, so a later run's identical move,
 * on unchanged sources, isn't judged again. A move is known by its key: the classes it moves, where from and where to
 * (a module a move creates is just "new"); its verdict holds while the moved classes' sources stay the same.
 *
 * The file is tab-separated, newest line last; the last line for a key wins:
 * `key  sources  run  verdict  finding  reason`.
 */
object Assessments {
    data class Entry(val key: String, val sources: String, val run: String, val verdict: String, val finding: String, val reason: String)

    private val VERDICT = Regex("""\*\*Assessment\*\* \(([^)]*)\):\s*(Agree|Partly|Disagree)\.?\s*(.*)""", RegexOption.DOT_MATCHES_ALL)
    private val KEY = Regex("""Key: `(\w+)` · sources `(\w+)`""")
    private val FINDING = Regex("""\b((?:F|RC|B)\d{3})\b""")
    private val FINDING_MARK = Regex("""Finding: ((?:F|RC|B)\d{3})""")

    fun key(atoms: Collection<String>, from: Collection<String>, to: String): String =
        sha1(atoms.sorted().joinToString(",") + "|" + from.toSortedSet().joinToString(",") + "|" + to)

    /** What a verdict depends on: the moved classes' sources, in a stable order; a missing source counts as empty. */
    fun sourcesHash(texts: List<String?>): String = sha1(texts.joinToString("\u0000") { it.orEmpty() })

    fun load(file: File): Map<String, Entry> {
        if (!file.isFile) return emptyMap()
        return file.readLines().drop(1).filter { it.isNotBlank() }.mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 6) null else Entry(f[0], f[1], f[2], f[3], f[4], f[5])
        }.associateBy { it.key }
    }

    fun append(file: File, entries: List<Entry>) {
        if (entries.isEmpty()) return
        if (!file.isFile) file.writeText("key\tsources\trun\tverdict\tfinding\treason\n")
        file.appendText(entries.joinToString("") { e ->
            listOf(e.key, e.sources, e.run, e.verdict, e.finding, e.reason).joinToString("\t") { it.replace(Regex("\\s+"), " ").trim() } + "\n"
        })
    }

    /**
     * The verdicts an agent wrote into a report: each move section's key line and its `**Assessment** (...)` paragraph.
     * Verdicts the report took from the file (`(cached ...)`) are skipped. The finding is the paragraph's
     * `Finding: F004` mark, else the first finding id it mentions.
     */
    fun harvest(report: String, run: String): List<Entry> =
        report.split(Regex("""(?m)^(?=## \d+\. )""")).drop(1).mapNotNull { section ->
            val key = KEY.find(section) ?: return@mapNotNull null
            val paragraph = section.split(Regex("""\n\s*\n""")).firstOrNull { it.trimStart().startsWith("**Assessment**") }
                ?: return@mapNotNull null
            val verdict = VERDICT.find(paragraph.trim()) ?: return@mapNotNull null
            if (verdict.groupValues[1].startsWith("cached")) return@mapNotNull null
            val reason = verdict.groupValues[3].replace(Regex("\\s+"), " ").trim()
            Entry(key.groupValues[1], key.groupValues[2], run, verdict.groupValues[2],
                (FINDING_MARK.find(reason)?.groupValues?.get(1) ?: FINDING.find(reason)?.value).orEmpty(), reason)
        }

    /** The lines a report prints under a move: its key, and the earlier verdict when there is one. */
    fun lines(key: String, sources: String, known: Entry?): List<String> = buildList {
        add("Key: `$key` · sources `$sources`")
        if (known == null) return@buildList
        val finding = if (known.finding.isEmpty()) "" else " → ${known.finding}"
        if (known.sources == sources) {
            add("")
            add("**Assessment** (cached from ${known.run}, sources unchanged$finding): ${known.verdict}. ${known.reason}")
        } else {
            add("")
            add("*Earlier assessment* (${known.run}$finding; the sources changed since, re-check): ${known.verdict}. ${known.reason}")
        }
    }

    /**
     * How a run treats the moves judged before (the user: a recommendation that disappears is a signal too): judged
     * right and still recommended is good, judged wrong and gone is good. Comparing runs on these two counts tells
     * whether a weight change helped.
     */
    fun keptSummary(known: Map<String, Entry>, current: Set<String>): String {
        if (known.isEmpty()) return ""
        fun count(verdict: String) = known.values.filter { it.verdict == verdict }.let { all -> all.count { it.key in current } to all.size }
        val (agreeKept, agree) = count("Agree")
        val (partlyKept, partly) = count("Partly")
        val (disagreeKept, disagree) = count("Disagree")
        return "Of the moves judged before: Agree kept $agreeKept of $agree, Partly kept $partlyKept of $partly, " +
            "Disagree dropped ${disagree - disagreeKept} of $disagree."
    }

    /** The judged moves this run no longer recommends, by verdict: a dropped Agree may mean a term now fights it. */
    fun droppedSection(known: Map<String, Entry>, current: Set<String>): String = buildString {
        val dropped = known.values.filter { it.key !in current }
        if (dropped.isEmpty()) return ""
        appendLine("### Judged moves this run no longer recommends")
        appendLine()
        appendLine(
            "A dropped *Agree* may mean a term or weight now works against a move judged right; a dropped *Disagree* is " +
                "an improvement.",
        )
        appendLine()
        appendLine("| Verdict | Key | Judged in | Finding | Reason (start) |")
        appendLine("| --- | --- | --- | --- | --- |")
        for (entry in dropped.sortedWith(compareBy({ listOf("Agree", "Partly", "Disagree").indexOf(it.verdict) }, { it.finding }, { it.key }))) {
            val reason = entry.reason.take(140).replace("|", "/") + if (entry.reason.length > 140) "…" else ""
            appendLine("| ${entry.verdict} | `${entry.key}` | ${entry.run} | ${entry.finding} | $reason |")
        }
        appendLine()
    }

    private fun sha1(text: String) =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)
}
