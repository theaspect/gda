package me.blzr.gda.optimize

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

private fun Duration.rounded() = toString(DurationUnit.SECONDS, 1)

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
    /** Receives a line after each move, and every [progressEvery] while a step scans its candidates. */
    private val progress: (String) -> Unit = {},
    private val progressEvery: Duration = 10.seconds,
) : Optimizer {
    override fun optimize(problem: Problem, cost: CostFunction): Result {
        val start = TimeSource.Monotonic.markNow()
        val layout = Layout(problem, cost)
        require(layout.satisfiesConstraints()) { "The starting layout already breaks a constraint" }
        val startCost = layout.total
        val moves = mutableListOf<ScoredMove>()
        while (moves.size < maxMoves) {
            val stepStart = TimeSource.Monotonic.markNow()
            val move = bestMove(layout, moves.size + 1) ?: break
            moves += layout.apply(move)
            progress(
                "move ${moves.size}/$maxMoves: delta ${"%.1f".format(Locale.ROOT, moves.last().delta)}, " +
                    "cost ${"%.1f".format(Locale.ROOT, layout.total)}, step ${stepStart.elapsedNow().rounded()}, " +
                    "total ${start.elapsedNow().rounded()}",
            )
        }
        return Result(startCost, layout.total, moves, layout.assignment(), layout.groups())
    }

    private fun bestMove(layout: Layout, step: Int): Relocate? {
        // Floating-point noise must not count as an improvement, or the search could cycle.
        var bestDelta = -1e-9 * max(1.0, abs(layout.total))
        var best: Relocate? = null
        val candidates = generators.flatMap { it.candidates(layout) }
        var lastReport = TimeSource.Monotonic.markNow()
        for ((i, move) in candidates.withIndex()) {
            if (lastReport.elapsedNow() >= progressEvery) {
                progress("move $step: scanned ${i}/${candidates.size} candidates")
                lastReport = TimeSource.Monotonic.markNow()
            }
            val delta = layout.delta(move)
            if (delta >= bestDelta) continue
            if (!layout.allows(move)) continue
            best = move
            bestDelta = delta
        }
        return best
    }
}
