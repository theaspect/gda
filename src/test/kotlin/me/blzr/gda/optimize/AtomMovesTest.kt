package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AtomMovesTest {
    @Test
    fun `offers a file a new package beside its own, never a new module of its own`() {
        val packages = problem {
            group("m1") { group("p1") { atoms("A", "B") }; group("p2") { atoms("C") } }
        }
        val candidates = AtomMoves.candidates(Layout(packages, StructureCost()))

        assertTrue(Relocate(setOf("A"), 0, Target.New(Target.Existing("m1"))) in candidates)
        // C is its package's only file: a new package would only rename it.
        assertFalse(Relocate(setOf("C"), 0, Target.New(Target.Existing("m1"))) in candidates)

        val modules = problem(levels = listOf("class", "module", "project")) {
            group("m1") { atoms("A", "B") }
            group("m2") { atoms("C") }
        }
        assertTrue(AtomMoves.candidates(Layout(modules, StructureCost())).none { it.target is Target.New })
    }
}
