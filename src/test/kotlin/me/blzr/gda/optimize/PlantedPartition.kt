package me.blzr.gda.optimize

import kotlin.random.Random

/**
 * A seeded problem with a known planted layout: every atom references every other atom of its package, and each
 * package references [crossEdges] atoms of other packages: the first in the next package, the rest in random ones,
 * and [siblingEdges] atoms of each other package in its own module, so modules have structure of their own.
 * Then [scrambled] atoms are moved to a random other package.
 *
 * Packages hold [atomsPerPackage] atoms, give or take up to [sizeSpread] (at least 2). Levels are class / package /
 * module / project; atoms are named `a<n>`, packages `m<i>p<j>`.
 */
class PlantedPartition(
    modules: Int,
    packagesPerModule: Int,
    atomsPerPackage: Int,
    scrambled: Int,
    seed: Long,
    crossEdges: Int = 1,
    sizeSpread: Int = 0,
    siblingEdges: Int = 0,
) {
    val ideal: Map<String, String>
    val problem: Problem

    init {
        val random = Random(seed)
        val groups = mutableListOf(Group(ROOT, 3, null))
        val packages = mutableListOf<String>()
        for (m in 0 until modules) {
            groups += Group("m$m", 2, ROOT)
            for (p in 0 until packagesPerModule) {
                packages += "m${m}p$p"
                groups += Group("m${m}p$p", 1, "m$m")
            }
        }
        var next = 0
        val atomsOf = packages.associateWith {
            val size = if (sizeSpread == 0) atomsPerPackage
            else maxOf(2, atomsPerPackage + random.nextInt(-sizeSpread, sizeSpread + 1))
            List(size) { "a${next++}" }
        }
        ideal = atomsOf.flatMap { (pkg, atoms) -> atoms.map { it to pkg } }.toMap()

        val edges = mutableListOf<Edge>()
        for (atoms in atomsOf.values) {
            for (from in atoms) for (to in atoms) {
                if (from != to) edges += Edge(Member(from, "m${random.nextInt(3)}"), Member(to, "m${random.nextInt(3)}"))
            }
        }
        for ((i, pkg) in packages.withIndex()) {
            val nextPackage = packages[(i + 1) % packages.size]
            if (nextPackage != pkg) edges += Edge(Member(atomsOf.getValue(pkg).random(random)), Member(atomsOf.getValue(nextPackage).random(random)))
        }
        for (pkg in packages) repeat(crossEdges - 1) {
            val other = (packages - pkg).random(random)
            edges += Edge(Member(atomsOf.getValue(pkg).random(random)), Member(atomsOf.getValue(other).random(random)))
        }
        val moduleOf = groups.filter { it.level == 1 }.associate { it.id to it.parent }
        for (pkg in packages) for (sibling in packages) {
            if (sibling == pkg || moduleOf[sibling] != moduleOf[pkg]) continue
            repeat(siblingEdges) {
                edges += Edge(Member(atomsOf.getValue(pkg).random(random)), Member(atomsOf.getValue(sibling).random(random)))
            }
        }

        val start = ideal.toMutableMap()
        for (atom in ideal.keys.shuffled(random).take(scrambled)) {
            start[atom] = (packages - ideal.getValue(atom)).random(random)
        }
        problem = Problem(
            levels = listOf(
                Level("class", ExposureUnit.MEMBER),
                Level("package", ExposureUnit.ATOM),
                Level("module", ExposureUnit.ATOM),
                Level("project", ExposureUnit.ATOM),
            ),
            groups = groups,
            atoms = start,
            edges = edges,
        )
    }
}
