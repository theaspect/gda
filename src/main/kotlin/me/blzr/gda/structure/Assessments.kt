package me.blzr.gda.structure

import me.blzr.gda.optimize.Relocate
import me.blzr.gda.optimize.Target
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * The triage file (D072): every recommended move an assessing agent has judged, so a later run's identical move,
 * on unchanged sources, isn't judged again. A move is known by its key: the classes it moves, where from and where to
 * (a module a move creates is just "new"); its verdict holds while the moved classes' sources stay the same.
 *
 * The file is tab-separated, newest line last; the last line for a key wins:
 * `key  sources  run  verdict  finding  reason  move`; `move` replays the move on a later run's layout
 * (`level|nodes|target`, target `=group`, or `+parent` for a new group under it).
 */
object Assessments {
    data class Entry(
        val key: String, val sources: String, val run: String, val verdict: String, val finding: String, val reason: String,
        val move: String = "",
    )

    private val VERDICT = Regex("""\*\*Assessment\*\* \(([^)]*)\):\s*(Agree|Partly|Disagree)\.?\s*(.*)""", RegexOption.DOT_MATCHES_ALL)
    private val KEY = Regex("""Key: `(\w+)` · sources `(\w+)`(?: · move `([^`]*)`)?""")
    private val FINDING_MARK = Regex("""Finding: ((?:F|RC|B)\d{3})""")

    fun key(atoms: Collection<String>, from: Collection<String>, to: String): String =
        sha1(atoms.sorted().joinToString(",") + "|" + from.toSortedSet().joinToString(",") + "|" + to)

    /** What a verdict depends on: the moved classes' sources, in a stable order; a missing source counts as empty. */
    fun sourcesHash(texts: List<String?>): String = sha1(texts.joinToString("\u0000") { it.orEmpty() })

    fun load(file: File): Map<String, Entry> {
        if (!file.isFile) return emptyMap()
        return file.readLines().drop(1).filter { it.isNotBlank() }.mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 6) null else Entry(f[0], f[1], f[2], f[3], f[4], f[5], f.getOrElse(6) { "" })
        }.associateBy { it.key }
    }

    fun append(file: File, entries: List<Entry>) {
        if (entries.isEmpty()) return
        if (!file.isFile) file.writeText("key\tsources\trun\tverdict\tfinding\treason\tmove\n")
        file.appendText(entries.joinToString("") { e ->
            listOf(e.key, e.sources, e.run, e.verdict, e.finding, e.reason, e.move).joinToString("\t") { it.replace(Regex("\\s+"), " ").trim() } + "\n"
        })
    }

    /**
     * The verdicts an agent wrote into a report: each move section's key line and its `**Assessment** (...)` paragraph.
     * Verdicts the report took from the file (`(cached ...)`) are skipped. The finding is the paragraph's
     * `Finding: F004` mark only: a reason mentions other findings for context (R016, R021: two mislinks by the first
     * id mentioned).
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
                FINDING_MARK.find(reason)?.groupValues?.get(1).orEmpty(), reason, key.groupValues[3])
        }

    /** Each move key in a report with its replayable spec, for entries recorded before specs were (A3). */
    fun specs(report: String): Map<String, String> =
        KEY.findAll(report).filter { it.groupValues[3].isNotEmpty() }.associate { it.groupValues[1] to it.groupValues[3] }

    /** Known entries without a spec that [report] has one for, completed. */
    fun completed(known: Map<String, Entry>, report: String): List<Entry> {
        val specs = specs(report)
        return known.values.filter { it.move.isEmpty() && it.key in specs }.map { it.copy(move = specs.getValue(it.key)) }
    }

    /** The lines a report prints under a move: its key, and the earlier verdict when there is one. */
    fun lines(key: String, sources: String, known: Entry?, move: String = ""): List<String> = buildList {
        add("Key: `$key` · sources `$sources`" + if (move.isEmpty()) "" else " · move `$move`")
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
    /**
     * The verdicts of this target: those whose recorded move names one of [names] (the run's classes and groups). The
     * triage file is shared by every target run from one checkout; without this, one target's verdicts, with its class
     * names and reasons, were listed in another's report (R095). A verdict with no recorded move can't be told apart:
     * left out.
     */
    fun ofTarget(known: Map<String, Entry>, names: Set<String>): Map<String, Entry> =
        known.filterValues { entry -> decode(entry.move)?.nodes?.any { it in names } == true }

    fun keptSummary(known: Map<String, Entry>, current: Set<String>): String {
        if (known.isEmpty()) return ""
        fun count(verdict: String) = known.values.filter { it.verdict == verdict }.let { all -> all.count { it.key in current } to all.size }
        val (agreeKept, agree) = count("Agree")
        val (partlyKept, partly) = count("Partly")
        val (disagreeKept, disagree) = count("Disagree")
        return "Of the moves judged before: Agree kept $agreeKept of $agree, Partly kept $partlyKept of $partly, " +
            "Disagree dropped ${disagree - disagreeKept} of $disagree."
    }

    /** A move as text, to replay it later (A3): `level|node,node|=group`, or `…|+parent` for a new group under parent. */
    fun encode(move: Relocate): String? {
        val target = when (val t = move.target) {
            is Target.Existing -> "=${t.id}"
            is Target.New -> (t.under as? Target.Existing)?.let { "+${it.id}" } ?: return null
        }
        return "${move.level}|${move.nodes.sorted().joinToString(",")}|$target"
    }

    fun decode(spec: String): Relocate? {
        val parts = spec.split('|')
        if (parts.size != 3) return null
        val level = parts[0].toIntOrNull() ?: return null
        val target = when (parts[2].firstOrNull()) {
            '=' -> Target.Existing(parts[2].drop(1))
            '+' -> Target.New(Target.Existing(parts[2].drop(1)))
            else -> return null
        }
        return Relocate(parts[1].split(',').filter { it.isNotEmpty() }.toSet(), level, target)
    }

    /**
     * [move] with the parts of each whole class it names: a split's `X#2`, a contract's `X^` (`X#2^`), among [atoms] in
     * the same module as `X` ([moduleOf]). A key recorded before those parts existed named `X` for all of it; a key
     * naming `X#2` itself is a part and stays as it is. Class moves only.
     */
    fun whole(move: Relocate, atoms: Collection<String>, moduleOf: (String) -> String?): Relocate {
        if (move.level != 0) return move
        val whole = move.nodes.filter { '#' !in it && !it.endsWith("^") }.toSet()
        if (whole.isEmpty()) return move
        val parts = atoms.filter { atom ->
            atom !in move.nodes && ('#' in atom || atom.endsWith("^")) &&
                atom.substringBefore('#').removeSuffix("^").let { base -> base in whole && moduleOf(atom) == moduleOf(base) }
        }
        return if (parts.isEmpty()) move else move.copy(nodes = move.nodes + parts)
    }

    /**
     * The judged moves this run no longer recommends, by verdict. With [replay] (a move's delta on the final layout, or
     * null when it can't be replayed, NaN when a constraint forbids it), each says why: still wanted (a negative delta: past the move budget), a term
     * now fights it (a positive delta), or gone (its classes or target no longer exist). A3: after R028, half the
     * drops at 20 moves were the budget.
     */
    fun droppedSection(
        known: Map<String, Entry>,
        current: Set<String>,
        replay: (Relocate) -> Double? = { null },
        /** Why a forbidden move is forbidden (Q19): a pin, a frozen module, or the cycle it would close. */
        why: (Relocate) -> String? = { null },
        /** The terms against a move a term fights (R081: which one, without a rerun): `subtreeTie +600, team +200`. */
        against: (Relocate) -> String? = { null },
    ): String = buildString {
        val dropped = known.values.filter { it.key !in current }
        if (dropped.isEmpty()) return ""
        appendLine("### Judged moves this run no longer recommends")
        appendLine()
        appendLine(
            "A dropped *Agree* may mean a term or weight now works against a move judged right; a dropped *Disagree* is " +
                "an improvement.",
        )
        appendLine()
        appendLine("| Verdict | Key | Judged in | Finding | Now | Reason (start) |")
        appendLine("| --- | --- | --- | --- | --- | --- |")
        for (entry in dropped.sortedWith(compareBy({ listOf("Agree", "Partly", "Disagree").indexOf(it.verdict) }, { it.finding }, { it.key }))) {
            val reason = entry.reason.take(140).replace("|", "/") + if (entry.reason.length > 140) "…" else ""
            val move = decode(entry.move)
            val delta = move?.let(replay)
            val now = when {
                entry.move.isEmpty() -> "no move recorded"
                delta == null -> "can't replay (classes or target gone)"
                delta.isNaN() -> "blocked by ${move.let(why) ?: "a constraint"}"
                kotlin.math.abs(delta) < 0.5 -> "done already, or neutral (delta 0)"
                delta < 0 -> "still wanted (delta ${"%.0f".format(Locale.ROOT, delta)}): past the move budget"
                else -> "a term fights it (delta +${"%.0f".format(Locale.ROOT, delta)}${move.let(against)?.let { ": $it" }.orEmpty()})"
            }
            appendLine("| ${entry.verdict} | `${entry.key}` | ${entry.run} | ${entry.finding} | $now | $reason |")
        }
        appendLine()
    }

    private fun sha1(text: String) =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(12)
}
