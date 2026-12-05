package me.blzr.gda.optimize.experiments

import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.optimize.GreedyOptimizer
import me.blzr.gda.optimize.Layout
import me.blzr.gda.optimize.PlantedPartition
import me.blzr.gda.optimize.Result
import me.blzr.gda.optimize.SizeMeasure
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.Locale

/**
 * Experiments on whether the cost merges planted packages and modules (.claude/specs/60-research/10-JOURNAL.md).
 * Each prints Markdown rows, aggregated over seeds. Run with `./gradlew experiment`.
 *
 * The base problem: 3 modules × 3 packages × 5 atoms; every atom references every other atom of its package; each
 * package references one atom of the next package; 8 atoms scrambled.
 */
@Tag("experiment")
class MergingExperiment {
    private val seeds = 1L..5L

    /** The level-and-size edge cost as E001–E005 ran it; their results only reproduce with these settings. */
    private fun edgeCost(
        levelBase: Double,
        sizeBase: Double,
        lambda: Double,
        nodeWeight: Double,
        sizeMeasure: SizeMeasure = SizeMeasure.LCA,
    ) = StructureCost(levelBase, sizeBase, lambda, nodeWeight, sizeMeasure, edgeWeight = 1.0, modularityWeight = 0.0)

    /** The defaults of D042, before modularity. */
    private val d042 = edgeCost(2.0, 1.05, 1.0, 1.0)

    /** Modularity alone at one resolution, as E006 and E007 started from. */
    private val modularity = StructureCost(lambda = 0.0, nodeWeight = 0.0, resolution = 1.0, resolutionBase = 1.0)

    /** The generator's knobs: edges from each package to others, and how much package sizes vary. */
    private data class Shape(val crossEdges: Int = 1, val sizeSpread: Int = 0, val siblingEdges: Int = 0)

    @Test
    fun `E001 merging across sizeBase, nodeWeight and lambda`() {
        val configs = listOf(1.0, 1.02, 1.05, 1.1, 1.2, 1.3).flatMap { sizeBase ->
            listOf(0.0, 1.0).flatMap { nodeWeight ->
                listOf(0.0, 1.0).map { lambda -> edgeCost(10.0, sizeBase, lambda, nodeWeight) }
            }
        }
        table(configs.map { Shape() to it })
    }

    @Test
    fun `E002 merging across levelBase and sizeBase`() {
        val configs = listOf(2.0, 3.0, 5.0, 10.0).flatMap { levelBase ->
            listOf(1.0, 1.02, 1.05, 1.1, 1.2).map { sizeBase -> edgeCost(levelBase, sizeBase, 1.0, 1.0) }
        }
        table(configs.map { Shape() to it })
    }

    @Test
    fun `E003 other densities and package sizes`() {
        val shapes = listOf(1, 3, 5).flatMap { cross -> listOf(0, 3).map { Shape(cross, it) } }
        val costs = listOf(2.0 to 1.05, 2.0 to 1.1, 3.0 to 1.05, 10.0 to 1.05)
            .map { (levelBase, sizeBase) -> edgeCost(levelBase, sizeBase, 1.0, 1.0) }
        table(shapes.flatMap { shape -> costs.map { shape to it } })
    }

    @Test
    fun `E004 joined size against LCA size`() {
        val configs = listOf(2.0, 3.0, 5.0, 10.0).flatMap { levelBase ->
            listOf(1.02, 1.05, 1.1, 1.2).flatMap { sizeBase ->
                SizeMeasure.entries.map { edgeCost(levelBase, sizeBase, 1.0, 1.0, it) }
            }
        }
        table(configs.map { Shape() to it })
    }

    /**
     * A cost relative to a null model: each group earns its inside edges beyond those expected by chance, with or
     * without the interface term and the edge term. Costs can be negative, so the table shows end − planted.
     */
    @Test
    fun `E006 modularity`() {
        val shapes = listOf(1, 3, 5).flatMap { cross -> listOf(0, 3).map { Shape(cross, it) } }
        val modularityOnly = modularity
        val configs = listOf(
            "default (D042)" to d042,
            "modularity" to modularityOnly,
            "modularity, base 2" to modularityOnly.copy(modularityBase = 2.0),
            "modularity, λ 0.1" to modularityOnly.copy(lambda = 0.1),
            "modularity, λ 1" to modularityOnly.copy(lambda = 1.0),
            "default + modularity" to d042.copy(modularityWeight = 1.0),
        )
        println("| cross edges | size spread | cost | packages | modules | exact | split | end − planted |")
        println("| --- | --- | --- | --- | --- | --- | --- | --- |")
        for (shape in shapes) for ((label, cost) in configs) {
            val runs = seeds.map { run(it, shape, cost) }
            println(
                "| ${shape.crossEdges} | ${shape.sizeSpread} | $label " +
                    "| ${runs.mean { it.packages }} / ${runs.mean { it.plantedPackages }} | ${runs.mean { it.modules }} " +
                    "| ${runs.count { it.exact }}/${runs.size} | ${runs.count { it.split }}/${runs.size} " +
                    "| ${ratio(runs.map { it.difference }.average())} |",
            )
        }
    }

    /**
     * A generator with module structure: packages of a module reference each other [Shape.siblingEdges] times per
     * pair, so modules are communities too. Does modularity recover modules as well as packages, and does a
     * resolution γ > 1 keep small packages apart?
     */
    @Test
    fun `E007 planted modules and resolution`() {
        val shapes = listOf(2, 4).flatMap { sibling ->
            listOf(1, 3).flatMap { cross -> listOf(0, 3).map { Shape(cross, it, sibling) } }
        }
        val configs = listOf(
            "default (D042)" to d042,
            "modularity γ 1" to modularity,
            "modularity γ 1.5" to modularity.copy(resolution = 1.5),
            "modularity γ 2" to modularity.copy(resolution = 2.0),
            "modularity γ 1.5, λ 0.1" to modularity.copy(resolution = 1.5, lambda = 0.1),
            "modularity γ 1.5 → 0.75" to modularity.copy(resolution = 1.5, resolutionBase = 0.5),
            "modularity γ 2 → 1" to modularity.copy(resolution = 2.0, resolutionBase = 0.5),
            "modularity γ 2 → 0.5" to modularity.copy(resolution = 2.0, resolutionBase = 0.25),
            "γ 2 → 0.5, λ 0.1" to modularity.copy(resolution = 2.0, resolutionBase = 0.25, lambda = 0.1),
            "γ 2 → 0.5, λ 1" to modularity.copy(resolution = 2.0, resolutionBase = 0.25, lambda = 1.0),
            "γ 2 → 0.5, node 1" to modularity.copy(resolution = 2.0, resolutionBase = 0.25, nodeWeight = 1.0),
            "default (D043)" to StructureCost(),
        )
        println("| sibling edges | cross edges | size spread | cost | packages | modules | exact packages | exact modules | split |")
        println("| --- | --- | --- | --- | --- | --- | --- | --- | --- |")
        for (shape in shapes) for ((label, cost) in configs) {
            val runs = seeds.map { run(it, shape, cost) }
            println(
                "| ${shape.siblingEdges} | ${shape.crossEdges} | ${shape.sizeSpread} | $label " +
                    "| ${runs.mean { it.packages }} / ${runs.mean { it.plantedPackages }} | ${runs.mean { it.modules }} " +
                    "| ${runs.count { it.exact }}/${runs.size} | ${runs.count { it.exactModules }}/${runs.size} " +
                    "| ${runs.count { it.split }}/${runs.size} |",
            )
        }
    }

    /** Why recovery degrades at sizeBase 1.2: the moves of every run that missed the planted layout. */
    @Test
    fun `E005 the moves where sizeBase 1·2 misses`() {
        for (levelBase in listOf(3.0, 5.0)) for (measure in SizeMeasure.entries) {
            val cost = edgeCost(levelBase, 1.2, 1.0, 1.0, measure)
            for (seed in seeds) {
                val planted = planted(seed, Shape())
                val result = GreedyOptimizer().optimize(planted.problem, cost)
                val plantedCost = Layout(planted.problem.copy(atoms = planted.ideal), cost).total
                val exact = partition(result.atoms) == partition(planted.ideal)
                println("levelBase $levelBase, $measure, seed $seed: exact $exact, end / planted ${ratio(result.endCost / plantedCost)}")
                if (exact) continue
                for (move in result.moves) {
                    val what = if (move.level == 0) "${move.nodes.size} atom(s)" else "group ${move.nodes.joinToString()}"
                    val into = if (move.created.isEmpty()) move.to else "new ${move.to}"
                    println("    $what → $into, removed ${move.removed}, delta ${ratio(move.delta)}")
                }
                println("    final modules: ${modules(result)}, packages: ${partition(result.atoms).size}")
            }
        }
    }

    private fun table(configs: List<Pair<Shape, StructureCost>>) {
        println("| cross edges | size spread | levelBase | sizeBase | size | nodeWeight | λ | packages | modules | exact | split | end / planted |")
        println("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")
        for ((shape, cost) in configs) {
            val runs = seeds.map { run(it, shape, cost) }
            println(
                "| ${shape.crossEdges} | ${shape.sizeSpread} | ${cost.levelBase} | ${cost.sizeBase} | ${cost.sizeMeasure} " +
                    "| ${cost.nodeWeight} | ${cost.lambda} " +
                    "| ${runs.mean { it.packages }} / ${runs.mean { it.plantedPackages }} | ${runs.mean { it.modules }} " +
                    "| ${runs.count { it.exact }}/${runs.size} | ${runs.count { it.split }}/${runs.size} " +
                    "| ${ratio(runs.map { it.ratio }.average())} |",
            )
        }
    }

    private data class Run(
        val packages: Int,
        val plantedPackages: Int,
        val modules: Int,
        val exact: Boolean,
        val split: Boolean,
        val ratio: Double,
        val difference: Double,
        val exactModules: Boolean,
    )

    private fun planted(seed: Long, shape: Shape) = PlantedPartition(
        modules = 3, packagesPerModule = 3, atomsPerPackage = 5, scrambled = 8, seed = seed,
        crossEdges = shape.crossEdges, sizeSpread = shape.sizeSpread, siblingEdges = shape.siblingEdges,
    )

    private fun run(seed: Long, shape: Shape, cost: StructureCost): Run {
        val planted = planted(seed, shape)
        val result = GreedyOptimizer().optimize(planted.problem, cost)
        val plantedCost = Layout(planted.problem.copy(atoms = planted.ideal), cost).total
        val plantedPackages = partition(planted.ideal)
        val finalPackages = partition(result.atoms)
        return Run(
            packages = finalPackages.size,
            plantedPackages = plantedPackages.size,
            modules = modules(result),
            exact = finalPackages == plantedPackages,
            split = plantedPackages.any { together -> together.map { result.atoms.getValue(it) }.toSet().size > 1 },
            ratio = result.endCost / plantedCost,
            difference = result.endCost - plantedCost,
            exactModules = modulePartition(result.atoms, result.groups.associate { it.id to it.parent }) ==
                modulePartition(planted.ideal, planted.problem.groups.associate { it.id to it.parent }),
        )
    }

    private fun modulePartition(atoms: Map<String, String>, parent: Map<String, String?>): Set<Set<String>> =
        partition(atoms.mapValues { (_, pkg) -> parent.getValue(pkg)!! })

    private fun partition(atoms: Map<String, String>): Set<Set<String>> =
        atoms.entries.groupBy({ it.value }, { it.key }).values.map { it.toSet() }.toSet()

    private fun modules(result: Result): Int {
        val parent = result.groups.associate { it.id to it.parent }
        return result.atoms.values.map { parent.getValue(it) }.toSet().size
    }

    private fun ratio(value: Double) = "%.2f".format(Locale.ROOT, value)

    private fun <T> List<T>.mean(selector: (T) -> Int) = "%.1f".format(Locale.ROOT, map(selector).average())
}
