package me.blzr.gda.optimize

import kotlin.math.abs
import kotlin.math.max

/** Move [atom] into the level-1 group [to]. */
data class Move(val atom: String, val to: String)

/** A move the optimizer made, and how much it changed the total cost (negative: cheaper). */
data class ScoredMove(val atom: String, val from: String, val to: String, val delta: Double)

/** [atoms] maps every atom to the group it ends in. */
data class Result(
    val startCost: Double,
    val endCost: Double,
    val moves: List<ScoredMove>,
    val atoms: Map<String, String>,
)

fun interface Optimizer {
    fun optimize(problem: Problem, cost: CostFunction): Result
}

/**
 * Greedy local search from the current structure: apply the allowed move with the most negative delta, repeat until
 * none improves or [maxMoves] are made. Ties go to the first atom, then the first group, in the problem's order.
 */
class GreedyOptimizer(private val maxMoves: Int = 10_000) : Optimizer {
    override fun optimize(problem: Problem, cost: CostFunction): Result {
        val layout = Layout(problem, cost)
        require(layout.satisfiesConstraints()) { "The starting layout already breaks a constraint" }
        val startCost = layout.total
        val moves = mutableListOf<ScoredMove>()
        while (moves.size < maxMoves) {
            val move = bestMove(layout) ?: break
            val from = layout.groupOf(move.atom)
            moves += ScoredMove(move.atom, from, move.to, layout.apply(move))
        }
        return Result(startCost, layout.total, moves, layout.assignment())
    }

    private fun bestMove(layout: Layout): Move? {
        val targets = layout.problem.groups.filter { it.level == 1 }.map { it.id }
        // Floating-point noise must not count as an improvement, or the search could cycle.
        var bestDelta = -1e-9 * max(1.0, abs(layout.total))
        var best: Move? = null
        for (atom in layout.problem.atoms.keys) {
            for (target in targets) {
                if (target == layout.groupOf(atom)) continue
                val move = Move(atom, target)
                val delta = layout.delta(move)
                if (delta >= bestDelta) continue
                if (!layout.allows(move)) continue
                best = move
                bestDelta = delta
            }
        }
        return best
    }
}
