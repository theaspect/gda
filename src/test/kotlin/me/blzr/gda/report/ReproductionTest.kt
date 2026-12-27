package me.blzr.gda.report

import me.blzr.gda.optimize.Relocate
import me.blzr.gda.optimize.Result
import me.blzr.gda.optimize.ScoredMove
import me.blzr.gda.optimize.Target
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ReproductionTest {
    private fun move(atom: String, from: String, to: String, delta: Double, created: List<String> = emptyList()) =
        ScoredMove(Relocate.atom(atom, to), setOf(atom), 0, mapOf(atom to from), to, created, emptyList(), delta)

    private val result = Result(
        100.04, 80.0,
        listOf(move("a.One", ":core", ":app", -15.0), move("a.Two", ":core", "new-1", -5.04, created = listOf("new-1"))),
        emptyMap(), emptyList(),
    )

    @Test
    fun `fingerprints the costs and each move by what moved where, a created module as new`() {
        val lines = Reproduction.fingerprint(result)

        assertEquals(listOf("start 100.0", "end 80.0"), lines.take(2))
        assertTrue(lines[2].matches(Regex("""move \w{12} -15\.0 # a\.One: :core -> :app""")), lines[2])
        assertTrue(lines[3].endsWith("-5.0 # a.Two: :core -> new"), lines[3])
        // The same move into another created module's name keeps its key: "new" either way.
        val renamed = result.copy(moves = listOf(result.moves[0], move("a.Two", ":core", "new-7", -5.04, created = listOf("new-7"))))
        assertEquals(lines, Reproduction.fingerprint(renamed))
    }

    @Test
    fun `compares fingerprints line by line, descriptions aside, naming what differs`() {
        val lines = Reproduction.fingerprint(result)

        assertEquals(emptyList<String>(), Reproduction.compare(lines, lines.map { it.substringBefore(" #") }))
        val other = Reproduction.fingerprint(result.copy(endCost = 79.0, moves = result.moves.take(1)))
        val differences = Reproduction.compare(lines, other)
        assertEquals(2, differences.size)
        assertTrue(differences[0].startsWith("line 2: expected `end 80.0`, got `end 79.0`"))
        assertTrue(differences[1].contains("got `nothing`"))
    }

    @Test
    fun `the consumers' needs and cuts join the fingerprint, and an older fingerprint without them still matches`(@TempDir dir: File) {
        val lines = Reproduction.fingerprint(result) + Reproduction.consumers(mapOf("zeta" to 30, "alpha" to 12), emptyList()) +
            "cut 0123456789ab 2 1 40 300 # alpha: com.example.old"

        assertEquals(listOf("need alpha 12", "need zeta 30"), lines.subList(4, 6))
        assertEquals(emptyList<String>(), Reproduction.compare(Reproduction.fingerprint(result), lines))
        val file = File(dir, "run.fingerprint").apply { writeText(lines.joinToString("\n")) }
        assertEquals(lines, Reproduction.read(file))
        assertEquals(1, Reproduction.compare(lines, lines.map { it.replace("need zeta 30", "need zeta 31") }).size)
    }

    @Test
    fun `reads a fingerprint from its file or from a report holding one`(@TempDir dir: File) {
        val lines = Reproduction.fingerprint(result)
        val report = File(dir, "run.report.md").apply { writeText("# Report\n\nstart of the text\n\n```text\n${lines.joinToString("\n")}\n```\n") }

        assertEquals(lines, Reproduction.read(report))
    }

    @Test
    fun `says whether the checkout is the commit named, and flags an unpinned history window`() {
        val lines = Reproduction.fingerprint(result)
        val section = Reproduction.section("https://example.com/alpha.git", "abc", "def0", 365, "", lines, "old" to lines)

        assertTrue("results may differ" in section)
        assertTrue("not pinned" in section)
        assertTrue("Reproduced: the fingerprint matches old." in section)
        assertTrue(lines.all { it in section })
        assertTrue("the commit the configuration names" in Reproduction.section("r", "def", "def0", 0, "", lines, null))
    }
}
