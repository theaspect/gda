package me.blzr.gda.structure

import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.Member
import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Package cycles within a module: packages that can only move out together. */
class PackageCyclesTest {
    @Test
    fun `finds packages referencing each other in a loop inside one module`() {
        // In m1: a → b → c → a is a cycle, d only uses a. A loop through m2 doesn't count.
        val problem = problem(levels = listOf("class", "module", "project")) {
            group("m1") { atoms("x.a.A", "x.b.B", "x.c.C", "x.d.D") }
            group("m2") { atoms("y.e.E") }
        }.copy(
            edges = listOf("x.a.A" to "x.b.B", "x.b.B" to "x.c.C", "x.c.C" to "x.a.A", "x.d.D" to "x.a.A", "x.d.D" to "y.e.E", "y.e.E" to "x.d.D")
                .map { (from, to) -> Edge(Member(from), Member(to)) },
        )

        val cycles = PackageCycles.find(problem) { if (it.startsWith("x.")) "m1" else "m2" }

        assertEquals(listOf("m1" to listOf("x.a", "x.b", "x.c")), cycles)
    }
}
