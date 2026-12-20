package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EffectMovesTest {
    // The entities O and L in :domain, their repositories OR and LR in :app; S in :app writes both tables, V in :web reads o.
    private val problem = problem(levels = listOf("class", "module", "project")) {
        group("domain") { atoms("O", "L", "X") }
        group("app") { atoms("OR", "LR", "S") }
        group("web") { atoms("V") }
    }.copy(resourceEffects = ResourceEffects(1, mapOf("o" to "O", "l" to "L"),
        mapOf("S" to mapOf("o" to true, "l" to true), "V" to mapOf("o" to false)),
        mapOf("o" to setOf("OR"), "l" to setOf("LR"))))

    @Test
    fun `moves a table's entity with its repositories, and tables written by the same classes together (ED1d)`() {
        val candidates = EffectMoves.candidates(Layout(problem, StructureCost())).toSet()

        val newModule = Target.New(Target.Existing(ROOT))
        assertTrue(Relocate(setOf("O", "OR"), 0, newModule) in candidates)
        assertTrue(Relocate(setOf("O", "OR"), 0, Target.Existing("app")) in candidates, "into the module writing it")
        assertTrue(Relocate(setOf("O", "OR", "L", "LR"), 0, Target.Existing("app")) in candidates, "both tables S writes")
        // A reader's module is no target.
        assertTrue(candidates.none { it.target == Target.Existing("web") })
    }

    @Test
    fun `gathers a table with its writer at the price of the effects (ED1c, ED1d)`() {
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            effectReadWeight = 1.0, effectWriteWeight = 2.0))

        // S's two writes and V's read cross: 5. Both tables into :app: only V's read is left.
        assertEquals(5.0, layout.total)
        assertEquals(-4.0, layout.delta(Relocate(setOf("O", "OR", "L", "LR"), 0, Target.Existing("app"))))
    }

    @Test
    fun `offers an entity with what it uses of its module, and with what uses it there plus its repositories (R144)`() {
        // In :domain, O uses its value type V; U uses O; P1-P4 are unrelated. OR, O's repository, is in :app.
        val knot = problem(levels = listOf("class", "module", "project")) {
            group("domain") { atoms("O", "V", "U", "P1", "P2", "P3", "P4") }
            group("app") { atoms("OR", "S") }
            edge("O", "V")
            edge("U", "O")
            edge("OR", "O")
        }.copy(resourceEffects = ResourceEffects(1, mapOf("o" to "O"), mapOf("S" to mapOf("o" to true)), mapOf("o" to setOf("OR"))))

        val candidates = EffectMoves.candidates(Layout(knot, StructureCost())).toSet()

        val newModule = Target.New(Target.Existing(ROOT))
        assertTrue(Relocate(setOf("O", "V"), 0, newModule) in candidates, "down: with what it uses")
        assertTrue(Relocate(setOf("O", "U", "OR"), 0, newModule) in candidates, "up: with its users and repository")
        val pinned = knot.copy(constraints = knot.constraints + Constraint.Pinned(setOf("V")))
        assertTrue(EffectMoves.candidates(Layout(pinned, StructureCost())).none { "V" in it.nodes }, "a pinned class holds its closure")
    }
}
