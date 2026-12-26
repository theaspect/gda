package me.blzr.gda.optimize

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
    fun `the section lists each cut's references`() {
        val text = Cuts.section(Cuts.find(problem, minClasses = 5))
        assertTrue("| fresh | `lib` | `com.example.old` | 8 | 2 | 9 | 12 |" in text, text)
        assertTrue("- `com.example.shared.Hub` → `com.example.old.Old1`" in text, text)
    }
}
