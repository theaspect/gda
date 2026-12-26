package me.blzr.gda.structure

import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.Layout
import me.blzr.gda.optimize.Member
import me.blzr.gda.optimize.Relocate
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * D199, disagreement 83 with neutral names: `app`'s service uses `ctx`'s context, whose supertypes sit in `util`.
 * Compiling the service needs them, so `app` depends on `util` wherever the context goes.
 */
class CompileSupertypesTest {
    private fun ref(from: String, to: String, weight: Int = 1) = Edge(Member(from), Member(to), weight)

    private val supertypes = setOf(
        "com.example.ctx.OrderView" to "com.example.ctx.Context",
        "com.example.ctx.Context" to "com.example.util.IdHolder",
        "com.example.ctx.OrderView" to "java.io.Serializable",
    )
    private val atoms = setOf("com.example.ctx.OrderView", "com.example.ctx.Context", "com.example.util.IdHolder", "com.example.app.Service")
    private val direct = listOf(
        ref("com.example.app.Service", "com.example.ctx.OrderView", 3),
        ref("com.example.ctx.OrderView", "com.example.ctx.Context"),
        ref("com.example.ctx.Context", "com.example.util.IdHolder"),
    )

    @Test
    fun `a user of a class gets an edge to each of its ancestors in the build, with no pull`() {
        val implied = StructureAdapter.compileSupertypes(direct, supertypes, atoms)

        assertEquals(
            listOf(
                Edge(Member("com.example.app.Service"), Member("com.example.ctx.Context"), 1, 0.0, compileOnly = true),
                Edge(Member("com.example.app.Service"), Member("com.example.util.IdHolder"), 1, 0.0, compileOnly = true),
                // The subclass refers to its parent's parent through the parent.
                Edge(Member("com.example.ctx.OrderView"), Member("com.example.util.IdHolder"), 1, 0.0, compileOnly = true),
            ),
            implied,
        )
    }

    @Test
    fun `moving a class away from its supertype keeps its users depending on the supertype's module`() {
        // R180's shape: the context leaves util for shared, which app uses already and which uses util; its supertype stays.
        val atoms = setOf("com.example.util.OrderView", "com.example.util.IdHolder", "com.example.shared.Other", "com.example.app.Service")
        val supertypes = setOf("com.example.util.OrderView" to "com.example.util.IdHolder")
        val direct = listOf(
            ref("com.example.app.Service", "com.example.util.OrderView"),
            ref("com.example.app.Service", "com.example.shared.Other"),
            ref("com.example.util.OrderView", "com.example.util.IdHolder"),
            ref("com.example.shared.Other", "com.example.util.IdHolder"),
        )
        val start = problem(listOf("class", "module", "project")) {
            group("util") { atoms("com.example.util.OrderView", "com.example.util.IdHolder") }
            group("shared") { atoms("com.example.shared.Other") }
            group("app") { atoms("com.example.app.Service") }
        }
        val cost = StructureCost(dependencyWeight = 100.0)
        val move = Relocate.atom("com.example.util.OrderView", "shared")

        // Direct references only: app → util looks gone.
        assertEquals(-100.0, Layout(start.copy(edges = direct), cost).breakdownDelta(move).getOrDefault("dependency", 0.0))
        // Compiling Service still takes IdHolder: app → util stays.
        val withCompile = start.copy(edges = direct + StructureAdapter.compileSupertypes(direct, supertypes, atoms))
        assertEquals(0.0, Layout(withCompile, cost).breakdownDelta(move).getOrDefault("dependency", 0.0))
    }
}
