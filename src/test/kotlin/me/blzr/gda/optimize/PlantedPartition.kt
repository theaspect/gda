package me.blzr.gda.optimize

import kotlin.random.Random

/**
 * A seeded problem with a known ideal layout: every atom references every other atom of its package, and each package
 * references one atom of the next package. Then [scrambled] atoms are moved to a random other package.
 *
 * Levels are class / package / module / project; atoms are named `a<n>`, packages `m<i>p<j>`.
 */
class PlantedPartition(
    modules: Int,
    packagesPerModule: Int,
    atomsPerPackage: Int,
    scrambled: Int,
    seed: Long,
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
        val atomsOf = packages.associateWith { pkg ->
            List(atomsPerPackage) { "a${packages.indexOf(pkg) * atomsPerPackage + it}" }
        }
        ideal = atomsOf.flatMap { (pkg, atoms) -> atoms.map { it to pkg } }.toMap()

        val edges = mutableListOf<Edge>()
        for (atoms in atomsOf.values) {
            for (from in atoms) for (to in atoms) {
                if (from != to) edges += Edge(Member(from, "m${random.nextInt(3)}"), Member(to, "m${random.nextInt(3)}"))
            }
        }
        for ((i, pkg) in packages.withIndex()) {
            val next = packages[(i + 1) % packages.size]
            if (next != pkg) edges += Edge(Member(atomsOf.getValue(pkg).random(random)), Member(atomsOf.getValue(next).random(random)))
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
