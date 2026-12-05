package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.Member
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A Kotlin file facade (`FooKt`) folds into the class of the same file (`Foo`): they move together. */
class FacadeFoldingTest {
    @Test
    fun `folds a facade into its class and keeps its members apart`() {
        val bytecode = mapOf(
            ":a" to Bytecode(
                classes = setOf("p.Foo", "p.FooKt", "p.Bar", "p.LoneKt"),
                references = listOf(
                    Reference("p.Bar", "run", "p.FooKt", "helper", ReferenceKind.CALL),
                    Reference("p.FooKt", "helper", "p.Bar", "<init>", ReferenceKind.CALL),
                ),
            ),
        )

        val problem = StructureAdapter.problem(listOf(ProjectInfo(":a", emptyList(), emptyMap())), bytecode, Depth.MODULE, emptySet()).problem

        assertEquals(setOf("p.Foo", "p.Bar", "p.LoneKt"), problem.atoms.keys)
        assertTrue(Edge(Member("p.Bar", "run"), Member("p.Foo", "Kt.helper")) in problem.edges)
        assertTrue(Edge(Member("p.Foo", "Kt.helper"), Member("p.Bar", "<init>")) in problem.edges)
    }
}
