package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Plain counts of a layout, each checked by hand. */
class MetricsTest {
    // app → lib → base; app holds an entry point E, lib holds an entry point F (foreign to app).
    // other, a planned consumer, takes L in lib (published: base only); base's B can't load in it.
    private val problem = problem(levels = listOf("class", "module", "project")) {
        group("app") { atoms("E", "A") }
        group("lib") { atoms("L", "F") }
        group("base") { atoms("B", "B2") }
        group("other") { }
        edge("A", "L")
        edge("E", "L")
        edge("L", "B")
    }.copy(
        applications = Applications(
            1, setOf("app", "other"), entryPoints = setOf("E", "F"), consumers = setOf("other"),
            consumerModules = mapOf("other" to setOf("base")), consumerForbidden = mapOf("other" to setOf("B")),
        ),
        externalUses = listOf(ExternalUse("other", "L")),
        // A change to B reruns base's, lib's and app's suites (3); to L, lib's and app's (2); to A, app's (1).
        changes = Changes(1, mapOf("B" to 1, "L" to 2, "A" to 1), testGroups = setOf("app", "lib", "base")),
        // lib: alpha 3, beta 1 commits: 1 of 4 foreign. app: alpha 4.
        teams = Teams(1, mapOf("L" to mapOf("alpha" to 3.0), "F" to mapOf("beta" to 1.0), "A" to mapOf("alpha" to 4.0))),
    )

    @Test
    fun `counts modules, dependencies, depth, reruns, dragged classes, consumers and teams`() {
        val metrics = Metrics.compute(Layout(problem, StructureCost()), 1)

        assertEquals(3.0, metrics["modules"])
        assertEquals(2.0, metrics["moduleArcs"])
        assertEquals(2.0, metrics["maxDepth"])
        assertEquals((1 * 3 + 2 * 2 + 1 * 1) / 4.0, metrics["suitesPerChange"])
        assertEquals(4.0, metrics["appDragged"])
        assertEquals(1.0, metrics["appForeignEntries"])
        assertEquals(0.0, metrics["appArcs"])
        assertEquals(4.0, metrics["consumer.other.classes"])
        assertEquals(2.0, metrics["consumer.other.outside"])
        assertEquals(1.0, metrics["consumer.other.cantLoad"])
        assertEquals(0.0, metrics["consumer.other.applications"])
        assertEquals(100.0 * 1 / 8, metrics["teamForeignShare"])
    }

    @Test
    fun `follows a move`() {
        val layout = Layout(problem, StructureCost())
        // B2 leaves base for app: base shrinks, app drags one class fewer.
        layout.apply(Relocate.atom("B2", "app"))

        val metrics = Metrics.compute(layout, 1)

        assertEquals(3.0, metrics["appDragged"])
        assertEquals(3.0, metrics["consumer.other.classes"])
    }

    @Test
    fun `tables two sets of metrics with the change`() {
        val table = Metrics.table(mapOf("moduleArcs" to 5.0), mapOf("moduleArcs" to 4.0))

        assertEquals(true, "| moduleArcs | 5 | 4 | -1 | module dependencies the class references imply |" in table)
    }

    @Test
    fun `counts packages, their dependencies and cycles, upward references and forbidden imports (SB6)`() {
        // One module, p1 ⇄ p2 (A ⇄ C), p3 → p1 (D → A); layers p1 < p2, p3. Up: A → C (weight 2). p2 forbids x, which C uses.
        val packages = problem {
            group("m1") {
                group("p1") { atoms("A", "B") }
                group("p2") { atoms("C") }
                group("p3") { atoms("D") }
            }
            edge("A", "C", weight = 2)
            edge("C", "A")
            edge("D", "A")
        }.copy(
            layers = Layers(1, mapOf("p1" to 0, "p2" to 1, "p3" to 1)),
            forbiddenImports = ForbiddenImports(1, mapOf("p2" to setOf("x")), mapOf("C" to setOf("x"))),
        )

        val metrics = Metrics.compute(Layout(packages, StructureCost()), moduleLevel = 2)

        assertEquals(1.0, metrics["modules"])
        assertEquals(0.0, metrics["moduleArcs"])
        assertEquals(3.0, metrics["packages"])
        assertEquals(3.0, metrics["packageArcs"])
        assertEquals(2.0, metrics["packageCycleArcs"])
        assertEquals(2.0, metrics["upwardReferences"])
        assertEquals(1.0, metrics["forbiddenImports"])
        // At module depth no package is read.
        assertEquals(null, Metrics.compute(Layout(problem, StructureCost()), moduleLevel = 1)["packages"])
    }
}
