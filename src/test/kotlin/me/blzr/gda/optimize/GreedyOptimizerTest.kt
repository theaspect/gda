package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.Assertions.assertFalse
import kotlin.math.abs

/**
 * Level costs only (sizeBase 1, λ 0, no node cost) unless a test says otherwise: 10 per package, 100 per module, 1000
 * above.
 */
class GreedyOptimizerTest {
    private val levelsOnly = StructureCost(levelBase = 10.0, sizeBase = 1.0, lambda = 0.0, nodeWeight = 0.0, edgeWeight = 1.0,
        modularityWeight = 0.0)

    private fun Result.summary() = moves.map { it.nodes to it.to }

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

        assertEquals(listOf(setOf("C") to "p1"), result.summary())
        assertEquals(-900.0, result.moves.single().delta)
        assertEquals(listOf("p2"), result.moves.single().removed)
        assertEquals(100.0, result.endCost)
    }

    @Test
    fun `makes no move gaining less than the least gain asked (D156)`() {
        // The one move gains 900.
        assertEquals(emptyList<ScoredMove>(), GreedyOptimizer(minGain = 901.0).optimize(leaningOnC(), levelsOnly).moves)
        assertEquals(1, GreedyOptimizer(minGain = 899.0).optimize(leaningOnC(), levelsOnly).moves.size)
    }

    @Test
    fun `never moves a pinned atom`() {
        // A then B follow C into p2, each saving 450; A goes first on a tie.
        val result = GreedyOptimizer().optimize(leaningOnC { pin("C") }, levelsOnly)

        assertEquals(listOf(setOf("A") to "p2", setOf("B") to "p2"), result.summary())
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

        assertEquals(listOf(setOf("C") to "p1", setOf("B") to "p1"), result.summary())
    }

    @Test
    fun `keeps the module graph acyclic`() {
        // C → p1 would save 4050 and p3 → m1 3600, both closing m1 → m2 → m1; B → p1 saves 90, after which C can
        // follow without a cycle.
        val result = GreedyOptimizer().optimize(moduleCycle { acyclicAt("module") }, levelsOnly)

        assertEquals(listOf(setOf("B") to "p1", setOf("C") to "p1"), result.summary())
        assertEquals(70.0, result.endCost)
    }

    /** m1 ⇄ m2 at the start (A ⇄ B), as Python packages may import each other; m3 leans on m1. */
    private fun cyclicStart(tolerate: Boolean) = problem {
        group("m1") { group("p1") { atoms("A") } }
        group("m2") { group("p2") { atoms("B") } }
        group("m3") { group("p3") { atoms("C", "D") } }
        edge("A", "B")
        edge("B", "A")
        edge("C", "A")
        edge("D", "C")
        acyclicAt("module", tolerateExisting = tolerate)
    }

    @Test
    fun `a cycle at the start is tolerated when asked, and no move may add dependencies on a cycle (D148)`() {
        assertFalse(Layout(cyclicStart(tolerate = false), levelsOnly).satisfiesConstraints())
        val layout = Layout(cyclicStart(tolerate = true), levelsOnly)
        assertTrue(layout.satisfiesConstraints())
        assertEquals(listOf(listOf("m1", "m2")), layout.cyclicGroups(2))
        // D into m1 adds m1 → m3 beside m3 → m1: all three modules on one cycle, four dependencies instead of two.
        assertEquals("more dependencies on a cycle (2 → 4)", layout.violation(Relocate.atom("D", "p1")))
        assertFalse(layout.allows(Relocate.atom("D", "p1")))
        // B joining A dissolves the cycle.
        assertEquals(null, layout.violation(Relocate.atom("B", "p1")))
        assertTrue(layout.allows(Relocate.atom("B", "p1")))
    }

    @Test
    fun `names why a move is forbidden - a pin, or the cycle it would close and the reference closing it`() {
        val layout = Layout(moduleCycle { acyclicAt("module") }, levelsOnly)

        assertEquals("a cycle m1 → m2 → m1 (B → C)", layout.violation(Relocate.atom("C", "p1")))
        assertEquals("a pinned class", layout.violation(Relocate.atom("A", "p2")))
        assertEquals(null, layout.violation(Relocate.atom("B", "p1")))
    }

    private fun vendors(problem: Problem) = problem.copy(labels = Labels(
        level = 2,
        atomLabels = mapOf("a1" to setOf("vendora"), "a2" to setOf("vendora")),
        groupLabels = mapOf("m1" to emptySet(), "ma" to setOf("vendora")),
    ))

    @Test
    fun `charges a core class in a vendor module heavily, not as a ban`() {
        // c1 leans on VendorA's a2 five times: joining it saves 4950 in edges; misplacing costs the misplaced weight.
        val problem = vendors(problem {
            group("m1") { group("p1") { atoms("c1") } }
            group("ma") { group("pa") { atoms("a2") } }
            edge("c1", "a2", weight = 5)
            pin("a2")
        })

        val cheap = GreedyOptimizer().optimize(problem, levelsOnly.copy(misplacedWeight = 1000.0))
        val dear = GreedyOptimizer().optimize(problem, levelsOnly.copy(misplacedWeight = 10_000.0))

        assertEquals(listOf(setOf("c1") to "pa"), cheap.summary())
        assertEquals(emptyList<ScoredMove>(), dear.moves)
    }

    @Test
    fun `moves a vendor class out of a core module to its vendor`() {
        // VendorA's a1 in core m1 is misplaced; it joins a2 in VendorA's ma, leaving c1's single reference to cross.
        val problem = vendors(problem {
            group("m1") { group("p1") { atoms("c1", "a1") } }
            group("ma") { group("pa") { atoms("a2") } }
            edge("c1", "a1", weight = 2)
            edge("a1", "a2")
            pin("c1", "a2")
        })

        val result = GreedyOptimizer().optimize(problem, levelsOnly.copy(misplacedWeight = 10_000.0, crossingWeight = 1.0))

        assertEquals(listOf(setOf("a1") to "pa"), result.summary())
    }

    @Test
    fun `swaps instead of renaming, the few leave when nearly all would move`() {
        // p1 holds a knit cluster of five and a loner; moving the five to a new package is a rename, so the loner goes.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B", "C", "D", "E", "X") } }
            group("m2") { group("p2") { atoms("U") } }
            for ((from, to) in listOf("A" to "B", "B" to "C", "C" to "D", "D" to "E")) edge(from, to, weight = 3)
            edge("U", "X", weight = 2)
        }

        val candidates = ClusterMoves.candidates(Layout(problem, levelsOnly))

        assertTrue(candidates.none { it.nodes.size == 5 && it.target is Target.New })
        assertTrue(candidates.any { it.nodes == setOf("X") && it.target == Target.New(Target.Existing("m1")) })
    }

    @Test
    fun `proposes a package within a module as one move, to the modules it is tied to`() {
        val problem = problem(levels = listOf("class", "module", "project")) {
            group("m1") { atoms("a.A1", "a.A2", "b.B1") }
            group("m2") { atoms("c.C1") }
        }.let {
            // Dotted class names: the DSL's edge() would read the dot as a member.
            it.copy(edges = listOf(Edge(Member("a.A1"), Member("c.C1")), Edge(Member("a.A2"), Member("a.A1"))))
        }

        val candidates = PackageMoves.candidates(Layout(problem, levelsOnly))

        assertTrue(Relocate(setOf("a.A1", "a.A2"), 0, Target.Existing("m2")) in candidates)
        assertTrue(candidates.none { "b.B1" in it.nodes })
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
    fun `moves a knit cluster whole where no single atom move pays`() {
        // A ⇄ B are knit (weight 10) and used only by the pinned U in m2: 100 + 6000. Either alone moving to p2
        // breaks the knit edge across modules; both together end at 10 × 10 + 10 × 6.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B", "X") } }
            group("m2") { group("p2") { atoms("U") } }
            edge("A", "B", weight = 10)
            edge("U", "A", weight = 3)
            edge("U", "B", weight = 3)
            pin("U")
        }

        val result = GreedyOptimizer().optimize(problem, levelsOnly)

        assertEquals(listOf(setOf("A", "B") to "p2"), result.summary())
        assertEquals(160.0, result.endCost)
    }

    /**
     * With a size factor of 2, C1 ⇄ C2 (weight 100) make p3 dear to grow, so B1, B2 are better off next to it than in
     * it. Sizes: p2 2 (or 3 with X), p3 2.
     */
    private fun heavyNeighbor(block: ProblemBuilder.() -> Unit) = problem {
        group("m1") {
            group("p1") { atoms("A") }
            block()
        }
        group("m2") { group("p3") { atoms("C1", "C2") } }
        edge("B1", "B2")
        edge("C1", "B1")
        edge("C1", "C2", weight = 100)
    }

    private val sizeTwo = StructureCost(levelBase = 10.0, sizeBase = 2.0, lambda = 0.0, nodeWeight = 0.0, edgeWeight = 1.0,
        modularityWeight = 0.0)

    @Test
    fun `moves a package to the module that uses it`() {
        // Start: B1 → B2 10 × 2² = 40; C1 → B1 across modules 1000 × 2⁵ = 32 000; C1 → C2 10 × 2² × 100 = 4000.
        // p2 → m2: C1 → B1 meets in m2 of 4 atoms, 100 × 2⁴ = 1600, total 5640. Merging into p3 gets only to 16 320.
        val result = GreedyOptimizer().optimize(heavyNeighbor { group("p2") { atoms("B1", "B2") } }, sizeTwo)

        assertEquals(setOf("p2") to "m2", result.summary().first())
        assertEquals(-30400.0, result.moves.first().delta)
    }

    @Test
    fun `extracts a cluster into a new package next to its users`() {
        // X shares p2 but not the edges: moving p2 whole takes X along into m2 (7280); a new package for B1, B2 in
        // m2 keeps m2 at 4 atoms: 40 + 1600 + 4000 = 5640, from 68 080.
        val result = GreedyOptimizer().optimize(heavyNeighbor { group("p2") { atoms("B1", "B2", "X") } }, sizeTwo)
        val first = result.moves.first()

        assertEquals(setOf("B1", "B2") to "new-1", first.nodes to first.to)
        assertEquals(listOf("new-1"), first.created)
        assertEquals(-62440.0, first.delta)
    }

    @Test
    fun `never moves a group holding a pinned atom`() {
        val result = GreedyOptimizer().optimize(
            heavyNeighbor { group("p2") { atoms("B1", "B2") } }.copy(constraints = listOf(Constraint.Pinned(setOf("B2")))),
            sizeTwo,
        )

        assertEquals(false, result.moves.any { "p2" in it.nodes || "B2" in it.nodes })
    }

    @Test
    fun `resumes from a checkpoint to the same moves as an uninterrupted run`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 2,
            crossEdges = 2, siblingEdges = 2)
        val whole = GreedyOptimizer().optimize(planted.problem, StructureCost())
        val file = kotlin.io.path.createTempFile("checkpoint", ".tsv").toFile()
        Checkpoint.save(file, whole.moves.take(2).map { it.move })

        val resumed = GreedyOptimizer(resumeFrom = Checkpoint.load(file)).optimize(planted.problem, StructureCost())

        assertTrue(whole.moves.size > 2) { "the run needs more than two moves to test resuming" }
        assertEquals(whole.moves.map { it.move }, resumed.moves.map { it.move })
        assertEquals(whole.endCost, resumed.endCost, 1e-9 * abs(whole.endCost))
        file.delete()
    }

    @Test
    fun `chooses the same moves on several threads as on one`() {
        for (seed in 1L..3L) {
            val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 5, scrambled = 10,
                seed = seed, crossEdges = 3, sizeSpread = 2, siblingEdges = 2)
            val cost = StructureCost(dependencyWeight = 20.0)

            val one = GreedyOptimizer(threads = 1).optimize(planted.problem, cost)
            val four = GreedyOptimizer(threads = 4).optimize(planted.problem, cost)

            assertEquals(one.moves.map { it.move }, four.moves.map { it.move })
            assertEquals(one.endCost, four.endCost, 1e-9 * abs(one.endCost))
        }
    }

    @Test
    fun `verifies the incremental cost against a recount every few moves`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 3)

        val result = GreedyOptimizer(verifyEvery = 1).optimize(planted.problem, StructureCost())

        assertTrue(result.moves.isNotEmpty())
    }

    /**
     * The planted layout need not be the optimum: the default cost may merge planted packages and modules, since the
     * edges between them cross modules and every group costs a node. What must hold: atoms planted together end
     * together, and the result is no dearer than the planted layout.
     */
    @Test
    fun `reunites scrambled atoms with their planted packages`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 5, scrambled = 8, seed = 7)

        val result = GreedyOptimizer().optimize(planted.problem, StructureCost())

        val split = planted.ideal.entries.groupBy({ it.value }, { it.key })
            .filterValues { atoms -> atoms.map { result.atoms.getValue(it) }.toSet().size > 1 }
        assertEquals(emptyMap<String, List<String>>(), split)
        val plantedCost = Layout(planted.problem.copy(atoms = planted.ideal), StructureCost()).total
        // The incremental total drifts by float noise, so equal costs may differ in the last digits.
        assertTrue(result.endCost <= plantedCost + 1e-9 * abs(plantedCost)) { "${result.endCost} > planted $plantedCost" }
    }
}
