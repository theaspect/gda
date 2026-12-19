package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The triage file: moves judged once are known by key and skipped while their sources stay the same. */
class AssessmentsTest {
    @Test
    fun `replays a class judged whole with the parts it has since gained`() {
        // S was judged whole; its contract S^ and split part S#2 exist now, both still beside it in :app. T#2 is a part
        // named by itself, and O^ belongs to another class: neither joins.
        val atoms = listOf("a.S", "a.S^", "a.S#2", "a.T#2", "a.T", "a.O^")
        val module = mapOf("a.S" to ":app", "a.S^" to ":app", "a.S#2" to ":app", "a.T#2" to ":app", "a.T" to ":app", "a.O^" to ":app")
        val move = me.blzr.gda.optimize.Relocate(setOf("a.S", "a.T#2"), 0, me.blzr.gda.optimize.Target.Existing(":lib"))
        assertEquals(setOf("a.S", "a.S^", "a.S#2", "a.T#2"), Assessments.whole(move, atoms) { module[it] }.nodes)
        assertEquals(setOf("a.S", "a.T#2"), Assessments.whole(move, atoms) { if (it == "a.S") ":app" else ":lib" }.nodes, "parts elsewhere stay")
    }

    @TempDir
    lateinit var dir: File

    @Test
    fun `keys a move by its classes, sources and target, whatever their order`() {
        val key = Assessments.key(listOf("a.B", "a.A"), listOf(":m2", ":m1"), ":t")

        assertEquals(key, Assessments.key(listOf("a.A", "a.B"), listOf(":m1", ":m2"), ":t"))
        assertNotEquals(key, Assessments.key(listOf("a.A", "a.B"), listOf(":m1", ":m2"), ":u"))
        assertEquals(12, key.length)
    }

    @Test
    fun `takes an agent's verdicts from a report, skipping the cached ones, and links a finding`() {
        val report = listOf(
            "# Report", "", "## 1. `a.A`: :m1 → :t, delta -10.0", "", "Key: `aaaaaaaaaaaa` · sources `111111111111`", "",
            "Terms: ...", "", "**Assessment** (agent with project context): Agree. Its only callers are in :t, like F009's;", "Finding: F001.", "",
            "## 2. `a.B`: :m1 → :t, delta -5.0", "", "Key: `bbbbbbbbbbbb` · sources `222222222222`", "",
            "**Assessment** (cached from R001, sources unchanged): Partly. Old.", "",
            "## 3. `a.C`: :m1 → :t, delta -1.0", "", "Key: `cccccccccccc` · sources `333333333333`", "", "Terms: ...",
        ).joinToString("\n")

        val entries = Assessments.harvest(report, "R002")

        assertEquals(
            listOf(Assessments.Entry("aaaaaaaaaaaa", "111111111111", "R002", "Agree", "F001", "Its only callers are in :t, like F009's; Finding: F001.")),
            entries,
        )
    }

    @Test
    fun `stores verdicts and keeps the newest per key`() {
        val file = File(dir, "assessments.tsv")
        Assessments.append(file, listOf(Assessments.Entry("k", "s1", "R001", "Disagree", "", "first\tlook")))
        Assessments.append(file, listOf(Assessments.Entry("k", "s2", "R002", "Agree", "F009", "second")))

        val known = Assessments.load(file).getValue("k")

        assertEquals(Assessments.Entry("k", "s2", "R002", "Agree", "F009", "second"), known)
    }

    @Test
    fun `reuses a verdict on the same sources and asks for a re-check when they changed`() {
        val entry = Assessments.Entry("k", "s1", "R001", "Agree", "F001", "fine")

        assertEquals(
            listOf("Key: `k` · sources `s1`", "", "**Assessment** (cached from R001, sources unchanged → F001): Agree. fine"),
            Assessments.lines("k", "s1", entry),
        )
        assertEquals(
            "*Earlier assessment* (R001 → F001; the sources changed since, re-check): Agree. fine",
            Assessments.lines("k", "s2", entry).last(),
        )
    }

    @Test
    fun `counts the judged moves a run keeps and drops, and lists the dropped ones`() {
        val known = listOf(
            Assessments.Entry("a1", "s", "R001", "Agree", "F001", "good"),
            Assessments.Entry("a2", "s", "R001", "Agree", "F002", "also good"),
            Assessments.Entry("d1", "s", "R001", "Disagree", "", "bad"),
        ).associateBy { it.key }

        assertEquals(
            "Of the moves judged before: Agree kept 1 of 2, Partly kept 0 of 0, Disagree dropped 1 of 1.",
            Assessments.keptSummary(known, setOf("a1", "new")),
        )
        val section = Assessments.droppedSection(known, setOf("a1"))
        assertEquals(true, "| Agree | `a2` | R001 | F002 | no move recorded | also good |" in section)
        assertEquals(true, "| Disagree | `d1` | R001 |  | no move recorded | bad |" in section)
        assertEquals(false, "`a1`" in section)
    }

    @Test
    fun `replays a dropped judged move to tell the move budget from a term fighting it`() {
        val move = me.blzr.gda.optimize.Relocate(setOf("a.B", "a.A"), 0, me.blzr.gda.optimize.Target.New(me.blzr.gda.optimize.Target.Existing("root")))
        val spec = Assessments.encode(move)!!
        assertEquals("0|a.A,a.B|+root", spec)
        assertEquals(move, Assessments.decode(spec))

        val known = listOf(
            Assessments.Entry("w", "s", "R001", "Agree", "F001", "wanted", "0|a.A|=m1"),
            Assessments.Entry("f", "s", "R001", "Agree", "F002", "fought", "0|a.B|=m2"),
            Assessments.Entry("g", "s", "R001", "Agree", "", "gone", "0|a.Gone|=m1"),
            Assessments.Entry("p", "s", "R001", "Disagree", "", "pinned", "0|a.Pinned|=m1"),
            Assessments.Entry("d", "s", "R001", "Agree", "", "done", "0|a.Done|=m1"),
        ).associateBy { it.key }
        val section = Assessments.droppedSection(
            known, emptySet(),
            replay = { m -> when (m.nodes.single()) { "a.A" -> -12.0; "a.B" -> 30.0; "a.Pinned" -> Double.NaN; "a.Done" -> 0.0; else -> null } },
            why = { "a cycle m1 → m2 → m1" },
            against = { "subtreeTie +600, team +20" },
        )

        assertEquals(true, "still wanted (delta -12): past the move budget" in section)
        assertEquals(true, "a term fights it (delta +30: subtreeTie +600, team +20)" in section)
        assertEquals(true, "can't replay (classes or target gone)" in section)
        assertEquals(true, "blocked by a cycle m1 → m2 → m1" in section)
        assertEquals(true, "done already, or neutral (delta 0)" in section)
    }

    @Test
    fun `collapses chains of moves into where classes end`() {
        // A went :a → new-1 → :c (net :a → :c); B went :a → :b and back (no net move); C went :a → :c directly.
        val start = mapOf("x.A" to ":a", "x.B" to ":a", "x.C" to ":a", "y.D" to ":b")
        val end = mapOf("x.A" to ":c", "x.B" to ":a", "x.C" to ":c", "y.D" to ":b")

        assertEquals(listOf(Triple(":a", ":c", listOf("x.A", "x.C"))), MoveReport.netMoves(start, end))
    }

    @Test
    fun `keeps only the verdicts whose move names this target's classes or groups`() {
        val ours = Assessments.Entry("k1", "s", "R1", "Agree", "", "a reason", "0|com.example.Order|=:store")
        val theirs = Assessments.Entry("k2", "s", "R2", "Disagree", "", "another target's reason", "0|org.other.Thing|=:web")
        val unknown = Assessments.Entry("k3", "s", "R3", "Partly", "", "no move recorded")
        val known = listOf(ours, theirs, unknown).associateBy { it.key }

        assertEquals(setOf("k1"), Assessments.ofTarget(known, setOf("com.example.Order", ":store")).keys)
    }
}
