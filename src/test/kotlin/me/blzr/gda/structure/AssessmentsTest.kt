package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The triage file: moves judged once are known by key and skipped while their sources stay the same. */
class AssessmentsTest {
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
}
