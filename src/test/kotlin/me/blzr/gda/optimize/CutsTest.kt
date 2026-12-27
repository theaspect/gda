package me.blzr.gda.optimize

import me.blzr.gda.structure.Exposure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * M8 (D197), R159's case with neutral names: a consumer of `lib` needs the shared code and the new format; two
 * references from the shared code into the old format keep the old format's eight classes, and the helper only they
 * use, in its reach.
 */
class CutsTest {
    private fun ref(from: String, to: String) = Edge(Member(from), Member(to))

    private val old = (1..8).map { "com.example.old.Old$it" }

    private val problem = problem(listOf("class", "module", "project")) {
        group("lib") { atoms("com.example.shared.Hub", "com.example.shared.Bytes", "com.example.fresh.Sheet", "com.example.oldhelp.Helper", *old.toTypedArray()) }
        group("consumer:fresh") { atoms("com.example.app.Main") }
        group("other") { atoms("com.example.other.Tool") }
    }.let { p ->
        p.copy(
            edges = listOf(
                ref("com.example.fresh.Sheet", "com.example.shared.Hub"),
                ref("com.example.shared.Hub", "com.example.shared.Bytes"),
                // The two references to cut: the shared code calling into the old format.
                ref("com.example.shared.Hub", old[0]),
                ref("com.example.shared.Bytes", old[1]),
            ) + old.zipWithNext { a, b -> ref(a, b) } + old.map { ref(it, "com.example.shared.Bytes") } +
                ref(old.last(), "com.example.oldhelp.Helper"),
            applications = Applications(1, setOf("consumer:fresh"), consumers = setOf("consumer:fresh")),
            externalUses = listOf(ExternalUse("consumer:fresh", "com.example.fresh.Sheet")),
        )
    }

    @Test
    fun `finds the fewest references holding a subtree in a consumer's reach, and what cutting them frees`() {
        val cut = Cuts.find(problem, minClasses = 5).single()

        assertEquals("consumer:fresh", cut.consumer)
        assertEquals("lib", cut.module)
        assertEquals("com.example.old", cut.subtree)
        assertEquals(8, cut.reachedInSubtree)
        assertEquals(listOf("com.example.shared.Bytes" to old[1], "com.example.shared.Hub" to old[0]), cut.references)
        // The old format's eight classes and the helper only they use.
        assertEquals(9, cut.freed)
        assertEquals(12, cut.reachedBefore)
    }

    @Test
    fun `names no cut where the consumer needs the subtree itself, or more references than the limit hold it`() {
        val needed = problem.copy(externalUses = problem.externalUses + ExternalUse("consumer:fresh", old[3]))
        assertTrue(Cuts.find(needed, minClasses = 5).none { it.subtree == "com.example.old" })
        assertTrue(Cuts.find(problem, minClasses = 5, maxReferences = 1).isEmpty())
    }

    @Test
    fun `the section lists each cut's references with their kind`() {
        val text = Cuts.section(Cuts.find(problem, minClasses = 5))
        assertTrue("| fresh | `lib` | `com.example.old` | 8 | 2 | 2 | 9 | 12 | 3 | 12 | 4 |" in text, text)
        assertTrue("- `com.example.shared.Hub` → `com.example.old.Old1` (body)" in text, text)
    }

    @Test
    fun `a reference in a public signature waits for a major release, so a minor one frees nothing here`() {
        val public = (Hub to old[0])
        val cut = Cuts.find(problem, minClasses = 5, exposure = { from, to -> if (from to to == public) Exposure.PUBLIC else null }).single()

        assertEquals(mapOf(public to Exposure.PUBLIC), cut.exposures)
        assertEquals(listOf(Bytes to old[1]), cut.compatible)
        // The public reference alone still holds the old format: the consumer needs as much as before.
        assertEquals(12, cut.reachedAfterMinor)
        assertTrue("- `$Hub` → `${old[0]}` (public signature: a major release)" in Cuts.section(listOf(cut)))
    }

    @Test
    fun `the module's classes the consumer never reaches that refer into the subtree move along, and the carried classes drop`() {
        val legacy = "com.example.shared.Legacy"
        // Reached today only through the old format, and referring back into it.
        val back = "com.example.shared.Back"
        val withLegacy = problem.copy(
            atoms = problem.atoms + (legacy to problem.atoms.getValue(Hub)) + (back to problem.atoms.getValue(Hub)),
            edges = problem.edges + ref(legacy, old[2]) + ref("com.example.other.Tool", legacy) + ref(old[4], back) + ref(back, old[5]),
        )
        val cut = Cuts.find(withLegacy, minClasses = 5).single()

        // Left behind, the old module would keep depending on the subtree, and the consumer would carry it all the same.
        assertEquals(listOf(back, legacy), cut.along)
        assertEquals(14, cut.carriedBefore)
        // The shared code, the new format and the helper stay; the old format and the class moving along leave.
        assertEquals(4, cut.carriedAfter)
        assertTrue(cut.stillCarriedThrough.isEmpty())
    }

    @Test
    fun `the class files' bytes of what a cut frees, of the needs and of the carried classes (D201)`() {
        val cut = Cuts.find(problem, minClasses = 5, bytes = { if (it.startsWith("com.example.old.")) 1_000L else 100L }).single()

        // Twelve reached: the eight old ones and four others, the helper among them.
        assertEquals(8_400, cut.reachedBeforeBytes)
        assertEquals(8_100, cut.freedBytes)
        assertEquals(cut.reachedBeforeBytes - cut.freedBytes, cut.reachedAfterMinorBytes)
        assertEquals(8_400, cut.carriedBeforeBytes)
        assertEquals(400, cut.carriedAfterBytes)

        val text = Cuts.section(listOf(cut), mapOf("consumer:fresh" to (12 to 8_400L)))
        assertTrue("| fresh | 12 | 8 kB |" in text, text)
        assertTrue("cut 2 to free 9, 8 kB of class files" in text, text)
        assertEquals("1 235 kB", Cuts.kb(1_234_567))
    }

    @Test
    fun `the fingerprint names each cut by a stable key and its numbers`() {
        val lines = Cuts.fingerprint(Cuts.find(problem, minClasses = 5))
        assertEquals(1, lines.size)
        assertTrue(lines.single().matches(Regex("""cut \w{12} 2 2 9 4 # fresh: com\.example\.old""")), lines.single())
    }

    private companion object {
        const val Hub = "com.example.shared.Hub"
        const val Bytes = "com.example.shared.Bytes"
    }
}
