package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.random.Random

/** Costs worked out by hand; level costs are 10 for a package, 100 for a module, 1000 for the project. */
class LayoutTest {
    /** A and B share package p1 of module m1; C sits alone in p2 of m2. */
    private val twoModules = problem {
        group("m1") { group("p1") { atoms("A", "B") } }
        group("m2") { group("p2") { atoms("C") } }
        edge("A.foo", "B.bar")
        edge("A.foo", "C.bar", weight = 3)
    }

    @Test
    fun `charges each edge by the level of its LCA`() {
        // A → B inside p1: 10 × 1; A → C across modules: 1000 × 3.
        assertEquals(3010.0, Layout(twoModules, ExponentialCost(sizeBase = 1.0, lambda = 0.0)).total)
    }

    @Test
    fun `multiplies by the size factor of the LCA`() {
        // p1 holds 2 atoms: 10 × 2² × 1; the root holds 3: 1000 × 2³ × 3.
        assertEquals(24040.0, Layout(twoModules, ExponentialCost(sizeBase = 2.0, lambda = 0.0)).total)
    }

    @Test
    fun `charges every element seen from outside its group`() {
        // Edges 3010; atoms B and C expose one member each: 1 + 1; C is exposed by p2: 10 and by m2: 100.
        assertEquals(3122.0, Layout(twoModules, ExponentialCost(sizeBase = 1.0, lambda = 1.0)).total)
    }

    @Test
    fun `counts members for an atom and atoms for a group`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("C") } }
            edge("A", "C.x")
            edge("A", "C.y")
        }

        // Edges 2 × 1000; C exposes 2 members: 2; p2 and m2 expose the one atom C: 10 + 100.
        assertEquals(2112.0, Layout(problem, ExponentialCost(sizeBase = 1.0, lambda = 1.0)).total)
    }

    @Test
    fun `costs nothing for an edge inside one atom`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            edge("A.foo", "A.bar", weight = 5)
        }

        assertEquals(0.0, Layout(problem, ExponentialCost()).total)
    }

    @Test
    fun `keeps the incremental cost equal to the cost from scratch`() {
        val problem = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 1)
            .problem
        val layout = Layout(problem, ExponentialCost())
        val targets = problem.groups.filter { it.level == 1 }.map { it.id }
        val random = Random(2)

        repeat(200) {
            layout.apply(Move(problem.atoms.keys.random(random), targets.random(random)))
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * layout.total)
        }
    }

    @Test
    fun `leaves the layout unchanged when computing a delta`() {
        val layout = Layout(twoModules, ExponentialCost())
        val total = layout.total

        layout.delta(Move("C", "p1"))

        assertEquals(total, layout.total)
        assertEquals(twoModules.atoms, layout.assignment())
    }

    @Test
    fun `rejects an atom outside a level-1 group`() {
        assertThrows<IllegalArgumentException> {
            Problem(
                levels = listOf(Level("class", ExposureUnit.MEMBER), Level("package", ExposureUnit.ATOM),
                    Level("project", ExposureUnit.ATOM)),
                groups = listOf(Group(ROOT, 2, null), Group("p1", 1, ROOT)),
                atoms = mapOf("A" to ROOT),
                edges = emptyList(),
            )
        }
    }
}
