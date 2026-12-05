package me.blzr.gda.optimize.experiments

import me.blzr.gda.optimize.ExponentialCost
import me.blzr.gda.optimize.GreedyOptimizer
import me.blzr.gda.optimize.Layout
import me.blzr.gda.optimize.PlantedPartition
import me.blzr.gda.optimize.Result
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * Experiments E001 and E002 of the research journal (.claude/specs/60-research/10-JOURNAL.md): does the cost merge
 * planted packages and modules, and which parameters stop it? Each prints one Markdown row per configuration,
 * aggregated over seeds. Run with `./gradlew experiment`.
 *
 * The problem: 3 modules × 3 packages × 5 atoms; every atom references every other atom of its package; each package
 * references one atom of the next package; 8 atoms scrambled.
 */
@Tag("experiment")
class MergingExperiment {
    private val seeds = 1L..5L

    @Test
    fun `E001 merging across sizeBase, nodeWeight and lambda`() {
        val configs = listOf(1.0, 1.02, 1.05, 1.1, 1.2, 1.3).flatMap { sizeBase ->
            listOf(0.0, 1.0).flatMap { nodeWeight ->
                listOf(0.0, 1.0).map { lambda -> ExponentialCost(10.0, sizeBase, lambda, nodeWeight) }
            }
        }
        table(configs)
    }

    @Test
    fun `E002 merging across levelBase and sizeBase`() {
        val configs = listOf(2.0, 3.0, 5.0, 10.0).flatMap { levelBase ->
            listOf(1.0, 1.02, 1.05, 1.1, 1.2).map { sizeBase -> ExponentialCost(levelBase, sizeBase, 1.0, 1.0) }
        }
        table(configs)
    }

    private fun table(configs: List<ExponentialCost>) {
        println("| levelBase | sizeBase | nodeWeight | λ | packages (of 9) | modules (of 3) | exact packages | split | end / planted |")
        println("| --- | --- | --- | --- | --- | --- | --- | --- | --- |")
        for (cost in configs) {
            val runs = seeds.map { run(it, cost) }
            println(
                "| ${cost.levelBase} | ${cost.sizeBase} | ${cost.nodeWeight} | ${cost.lambda} " +
                    "| ${runs.mean { it.packages }} | ${runs.mean { it.modules }} " +
                    "| ${runs.count { it.exact }}/${runs.size} | ${runs.count { it.split }}/${runs.size} " +
                    "| ${"%.2f".format(Locale.ROOT, runs.map { it.ratio }.average())} |",
            )
        }
    }

    private data class Run(val packages: Int, val modules: Int, val exact: Boolean, val split: Boolean, val ratio: Double)

    private fun run(seed: Long, cost: ExponentialCost): Run {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 5, scrambled = 8, seed = seed)
        val result = GreedyOptimizer().optimize(planted.problem, cost)
        val plantedCost = Layout(planted.problem.copy(atoms = planted.ideal), cost).total
        val plantedPackages = partition(planted.ideal)
        val finalPackages = partition(result.atoms)
        return Run(
            packages = finalPackages.size,
            modules = modules(result),
            exact = finalPackages == plantedPackages,
            split = plantedPackages.any { together -> together.map { result.atoms.getValue(it) }.toSet().size > 1 },
            ratio = result.endCost / plantedCost,
        )
    }

    private fun partition(atoms: Map<String, String>): Set<Set<String>> =
        atoms.entries.groupBy({ it.value }, { it.key }).values.map { it.toSet() }.toSet()

    private fun modules(result: Result): Int {
        val parent = result.groups.associate { it.id to it.parent }
        return result.atoms.values.map { parent.getValue(it) }.toSet().size
    }

    private fun <T> List<T>.mean(selector: (T) -> Int) = "%.1f".format(Locale.ROOT, map(selector).average())
}
