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

    private fun sha1(text: String) =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)
}
