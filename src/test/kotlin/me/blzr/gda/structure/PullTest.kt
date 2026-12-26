package me.blzr.gda.structure

import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.GreedyOptimizer
import me.blzr.gda.optimize.Member
import me.blzr.gda.optimize.Problem
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * SL6 (D195), the case of disagreement 75 with neutral names: a format's helper calls a core utility a hundred times
 * (constants, a byte reader), and its only caller, in the format's module, calls it five times. Many core packages use
 * the utility too. The helper belongs with its caller: the core holds format-neutral code.
 */
class PullTest {
    private fun ref(from: String, to: String, weight: Int) = Edge(Member(from), Member(to), weight)

    private val users = 12

    /** Read at module depth, as the library was (R164): classes in modules. */
    private val start: Problem = problem(listOf("class", "module", "project")) {
        group(":core") { atoms("core.util.Bytes", *(1..users).map { "core.p$it.User" }.toTypedArray()) }
        group(":fmt") { atoms("fmt.read.Reader", "fmt.util.Helper", *(1..5).map { "fmt.model.Part$it" }.toTypedArray()) }
    }.let { p ->
        p.copy(edges = (1..users).map { ref("core.p$it.User", "core.util.Bytes", 10) } +
            ref("fmt.util.Helper", "core.util.Bytes", 100) + ref("fmt.read.Reader", "fmt.util.Helper", 5) +
            // The format's own model, which its reader builds and which uses the core as any format does.
            (1..5).flatMap { listOf(ref("fmt.read.Reader", "fmt.model.Part$it", 20), ref("fmt.model.Part$it", "core.p$it.User", 3)) })
    }

    /** R164's weights for what a move changes here: a module dependency, a new module. */
    private val cost = StructureCost(dependencyWeight = 100.0, newModuleWeight = 500.0)

    private fun moves(problem: Problem) = GreedyOptimizer().optimize(problem, cost).moves.map { it.nodes to it.to }

    @Test
    fun `a reference to a class used by more packages than the threshold pulls the threshold's share`() {
        val pulled = StructureAdapter.utilityPull(start.edges, 4).associate { (it.from.atom to it.to.atom) to it.pull }

        // Bytes: 13 packages besides its own refer to it, so each reference pulls 4/13 of its weight.
        assertEquals(100.0 * 4 / 13, pulled.getValue("fmt.util.Helper" to "core.util.Bytes"), 1e-9)
        assertEquals(10.0 * 4 / 13, pulled.getValue("core.p1.User" to "core.util.Bytes"), 1e-9)
        // Helper has one user's package: its weight, whole.
        assertEquals(5.0, pulled.getValue("fmt.read.Reader" to "fmt.util.Helper"))
        assertEquals(start.edges, StructureAdapter.utilityPull(start.edges, 0), "0 turns it off")
    }

    @Test
    fun `a class pair's pull saturates at the cap, shared among its edges`() {
        val pulled = StructureAdapter.pairPull(start.edges, 5.0).associate { (it.from.atom to it.to.atom) to it.pull }

        assertEquals(5.0, pulled.getValue("fmt.util.Helper" to "core.util.Bytes"))
        assertEquals(5.0, pulled.getValue("core.p1.User" to "core.util.Bytes"))
        assertEquals(3.0, pulled.getValue("fmt.model.Part1" to "core.p1.User"), "under the cap: whole")
        assertEquals(start.edges, StructureAdapter.pairPull(start.edges, 0.0), "0 turns it off")
    }

    @Test
    fun `the helper stays with its caller once a pair's pull saturates`() {
        assertTrue(setOf("fmt.util.Helper") to ":core" in moves(start), "today's model: the hundred references win")
        val capped = moves(start.copy(edges = StructureAdapter.pairPull(start.edges, StructureAdapter.DEFAULT_PAIR_PULL_CAP)))
        assertFalse(capped.any { "fmt.util.Helper" in it.first }, capped.toString())
    }
}
