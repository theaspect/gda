package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** Level costs only (sizeBase 1, λ 0) unless a test says otherwise: 10 per package, 100 per module, 1000 above. */
class GreedyOptimizerTest {
    private val levelsOnly = ExponentialCost(sizeBase = 1.0, lambda = 0.0)

    /** A and B in p1 both lean on C, alone in p2 of the same module. */
    private fun leaningOnC(block: ProblemBuilder.() -> Unit = {}) = problem {
        group("m1") {
            group("p1") { atoms("A", "B") }
            group("p2") { atoms("C") }
        }
        edge("A", "C", weight = 5)
        edge("B", "C", weight = 5)
        block()
    }

    @Test
    fun `moves an atom to the package that uses it`() {
        // Moving C into p1 costs 10 × 10 instead of 100 × 10; moving A or B into p2 only gets to 550.
        val result = GreedyOptimizer().optimize(leaningOnC(), levelsOnly)

        assertEquals(listOf(ScoredMove("C", "p2", "p1", -900.0)), result.moves)
        assertEquals(1000.0, result.startCost)
        assertEquals(100.0, result.endCost)
    }

    @Test
    fun `never moves a pinned atom`() {
        // A then B follow C into p2, each saving 450; A goes first on a tie.
        val result = GreedyOptimizer().optimize(leaningOnC { pin("C") }, levelsOnly)

        assertEquals(
            listOf(ScoredMove("A", "p1", "p2", -450.0), ScoredMove("B", "p1", "p2", -450.0)),
            result.moves,
        )
    }

    @Test
    fun `makes no move when nothing improves`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            edge("A", "B")
        }

        assertEquals(emptyList<ScoredMove>(), GreedyOptimizer().optimize(problem, levelsOnly).moves)
    }

    /**
     * A (pinned, m1) uses C 5 times and B once; B uses C once; B and C sit in m2. Moving C next to A saves the most
     * but makes B → C point from m2 back to m1 while A → B points from m1 to m2.
     */
    private fun moduleCycle(block: ProblemBuilder.() -> Unit) = problem {
        group("m1") { group("p1") { atoms("A") } }
        group("m2") {
            group("p2") { atoms("B") }
            group("p3") { atoms("C") }
        }
        edge("A", "C", weight = 5)
        edge("A", "B")
        edge("B", "C")
        pin("A")
        block()
    }

    @Test
    fun `takes the best move even when it makes a module cycle, unless told not to`() {
        val result = GreedyOptimizer().optimize(moduleCycle {}, levelsOnly)

        assertEquals(listOf("C" to "p1", "B" to "p1"), result.moves.map { it.atom to it.to })
    }

    @Test
    fun `keeps the module graph acyclic`() {
        // C → p1 would save 4050 but closes m1 → m2 → m1; B → p1 saves 90, after which C can follow without a cycle.
        val result = GreedyOptimizer().optimize(moduleCycle { acyclicAt("module") }, levelsOnly)

        assertEquals(listOf("B" to "p1", "C" to "p1"), result.moves.map { it.atom to it.to })
        assertEquals(70.0, result.endCost)
    }

    @Test
    fun `refuses a start that already breaks a constraint`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("B") } }
            edge("A", "B")
            edge("B", "A")
            acyclicAt("module")
        }

        assertThrows<IllegalArgumentException> { GreedyOptimizer().optimize(problem, levelsOnly) }
    }

    @Test
    fun `puts scrambled atoms back into their planted packages`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 5, scrambled = 8, seed = 7)

        val result = GreedyOptimizer().optimize(planted.problem, ExponentialCost())

        assertEquals(planted.ideal, result.atoms)
    }
}
