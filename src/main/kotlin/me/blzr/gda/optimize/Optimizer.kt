package me.blzr.gda.optimize

import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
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
 *
 * With [threads] > 1 each step's candidates are split into slices evaluated on separate copies of the layout (a delta
 * mutates and restores its layout); the chosen move is the same as a single thread would choose, ties included (Q40).
 */
class GreedyOptimizer(
    private val generators: List<MoveGenerator> = GENERATORS,
    private val maxMoves: Int = 10_000,
    /** Receives a line after each move, and every [progressEvery] while a step scans its candidates. */
    private val progress: (String) -> Unit = {},
    private val progressEvery: Duration = 10.seconds,
    /** Moves made before the search, to resume an interrupted run from its checkpoint. */
    private val resumeFrom: List<Relocate> = emptyList(),
    /** Called after each move with every move so far, to save a checkpoint. */
    private val onMove: (List<Relocate>) -> Unit = {},
    /** Every this many moves, recompute the cost from scratch and stop if the counters drifted; 0 never. */
    private val verifyEvery: Int = 0,
    private val threads: Int = 1,
    /** The least a move must gain to be made (D156): a break-even move is no recommendation. */
    private val minGain: Double = 0.0,
) : Optimizer {
    companion object {
        /** The move generators a search uses, in order. */
        val GENERATORS: List<MoveGenerator> = listOf(AtomMoves, GroupMoves, ClusterMoves, PackageMoves, ConsumerMoves, EffectMoves, FeatureMoves)
    }

    override fun optimize(problem: Problem, cost: CostFunction): Result {
        val start = TimeSource.Monotonic.markNow()
        val layout = Layout(problem, cost)
        require(layout.satisfiesConstraints()) { "The starting layout already breaks a constraint: a cycle ${layout.cycle()}" }
        val startCost = layout.total
        // The workers' own layouts, kept in step with the main one.
        val workers = List(maxOf(threads, 1) - 1) { Layout(problem, cost) }
        val pool = if (workers.isEmpty()) null else Executors.newFixedThreadPool(workers.size + 1)
        try {
            val moves = mutableListOf<ScoredMove>()
            for (move in resumeFrom) {
                moves += layout.apply(move)
                workers.forEach { it.apply(move) }
            }
            if (resumeFrom.isNotEmpty()) progress("resumed after ${resumeFrom.size} moves, cost ${"%.1f".format(Locale.ROOT, layout.total)}")
            while (moves.size < maxMoves) {
                val stepStart = TimeSource.Monotonic.markNow()
                val move = bestMove(layout, workers, pool, moves.size + 1) ?: break
                moves += layout.apply(move)
                workers.forEach { it.apply(move) }
                check(layout.total.isFinite()) { "The cost became ${layout.total} after move ${moves.size}: $move" }
                check(moves.last().delta < 0) { "Move ${moves.size} did not lower the cost: ${moves.last().delta}" }
                if (verifyEvery > 0 && moves.size % verifyEvery == 0) {
                    val fromScratch = layout.costFromScratch()
                    check(abs(fromScratch - layout.total) <= 1e-6 * max(1.0, abs(fromScratch))) {
                        "The incremental cost ${layout.total} drifted from ${fromScratch} after move ${moves.size}"
                    }
                }
                onMove(moves.map { it.move })
                progress(
                    "move ${moves.size}/$maxMoves: delta ${"%.1f".format(Locale.ROOT, moves.last().delta)}, " +
                        "cost ${"%.1f".format(Locale.ROOT, layout.total)}, step ${stepStart.elapsedNow().rounded()}, " +
                        "total ${start.elapsedNow().rounded()}",
                )
            }
            return Result(startCost, layout.total, moves, layout.assignment(), layout.groups())
        } finally {
            pool?.shutdownNow()
        }
    }

    /** The best allowed candidate among [from] until [until], scanned on [layout]: its index and delta. */
    private fun scan(layout: Layout, candidates: List<Relocate>, from: Int, until: Int, threshold: Double, scanned: AtomicInteger): Pair<Int, Double>? {
        var bestDelta = threshold
        var best = -1
        for (i in from until until) {
            val move = candidates[i]
            val delta = layout.delta(move)
            scanned.incrementAndGet()
            if (delta >= bestDelta) continue
            if (!layout.allows(move)) continue
            best = i
            bestDelta = delta
        }
        return if (best < 0) null else best to bestDelta
    }

    private fun bestMove(layout: Layout, workers: List<Layout>, pool: ExecutorService?, step: Int): Relocate? {
        // Floating-point noise must not count as an improvement, or the search could cycle.
        val threshold = -max(1e-9 * max(1.0, abs(layout.total)), minGain)
        val candidates = generators.flatMap { it.candidates(layout) }
        val scanned = AtomicInteger()
        val layouts = listOf(layout) + workers
        val slice = (candidates.size + layouts.size - 1) / layouts.size
        val found: List<Pair<Int, Double>?> = if (pool == null) {
            listOf(scan(layout, candidates, 0, candidates.size, threshold, scanned))
        } else {
            val futures = layouts.mapIndexed { i, own ->
                pool.submit<Pair<Int, Double>?> {
                    scan(own, candidates, minOf(i * slice, candidates.size), minOf((i + 1) * slice, candidates.size), threshold, scanned)
                }
            }
            var lastReport = TimeSource.Monotonic.markNow()
            futures.map { future ->
                while (true) {
                    try {
                        return@map future.get(1, TimeUnit.SECONDS)
                    } catch (e: TimeoutException) {
                        if (lastReport.elapsedNow() >= progressEvery) {
                            progress("move $step: scanned ${scanned.get()}/${candidates.size} candidates")
                            lastReport = TimeSource.Monotonic.markNow()
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        }
        // The lowest delta wins; on a tie the earliest candidate, as a single thread would choose.
        val best = found.filterNotNull().minWithOrNull(compareBy<Pair<Int, Double>> { it.second }.thenBy { it.first })
        return best?.let { candidates[it.first] }
    }
}
