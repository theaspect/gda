package me.blzr.gda.optimize

import kotlin.math.abs
import kotlin.math.max

/** [atoms] maps every atom to the group it ends in; [groups] is the final hierarchy. */
data class Result(
    val startCost: Double,
    val endCost: Double,
    val moves: List<ScoredMove>,
    val atoms: Map<String, String>,
    val groups: List<Group>,
)

fun interface Optimizer {
    fun optimize(problem: Problem, cost: CostFunction): Result
}

/**
 * Greedy local search from the current structure: apply the allowed candidate with the most negative delta, repeat
 * until none improves or [maxMoves] are made. Ties go to the first candidate, in the order of [generators].
 */
class GreedyOptimizer(
    private val generators: List<MoveGenerator> = listOf(AtomMoves, GroupMoves, ClusterMoves),
    private val maxMoves: Int = 10_000,
) : Optimizer {
    override fun optimize(problem: Problem, cost: CostFunction): Result {
        val layout = Layout(problem, cost)
        require(layout.satisfiesConstraints()) { "The starting layout already breaks a constraint" }
        val startCost = layout.total
        val moves = mutableListOf<ScoredMove>()
        while (moves.size < maxMoves) {
            val move = bestMove(layout) ?: break
            moves += layout.apply(move)
        }
        return Result(startCost, layout.total, moves, layout.assignment(), layout.groups())
    }

    private fun bestMove(layout: Layout): Relocate? {
        // Floating-point noise must not count as an improvement, or the search could cycle.
        var bestDelta = -1e-9 * max(1.0, abs(layout.total))
        var best: Relocate? = null
        for (move in generators.flatMap { it.candidates(layout) }) {
            val delta = layout.delta(move)
            if (delta >= bestDelta) continue
            if (!layout.allows(move)) continue
            best = move
            bestDelta = delta
        }
        return best
    }
}
