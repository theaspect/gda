package me.blzr.gda.optimize

import kotlin.math.pow

/**
 * The cost of a non-empty group: `W × edge(level, size) + exposure(level, exposed) + node(level)`, summed over every
 * group and atom.
 */
interface CostFunction {
    /** f: the cost of one unit of edge weight whose LCA is a group at [level] holding [size] atoms. */
    fun edge(level: Int, size: Int): Double

    /** h: the cost of a group at [level] with [exposed] elements referenced from outside it. */
    fun exposure(level: Int, exposed: Int): Double

    /** The price of one non-empty group, or of one atom at level 0 (D031, D036). */
    fun node(level: Int): Double
}

/**
 * Exponential in both level and size (D023); the interface term is linear in `exposed` (D027); a node costs
 * `nodeWeight × levelBase^level` (D031).
 */
data class ExponentialCost(
    val levelBase: Double = 10.0,
    val sizeBase: Double = 1.02,
    val lambda: Double = 1.0,
    val nodeWeight: Double = 1.0,
) : CostFunction {
    override fun edge(level: Int, size: Int): Double {
        if (level == 0) return 0.0
        return levelBase.pow(level) * sizeBase.pow(size)
    }

    override fun exposure(level: Int, exposed: Int) = lambda * levelBase.pow(level) * exposed

    override fun node(level: Int) = nodeWeight * levelBase.pow(level)
}
