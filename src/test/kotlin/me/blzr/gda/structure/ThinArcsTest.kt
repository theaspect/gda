package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Thin module dependencies (Q37). */
class ThinArcsTest {
    private fun call(from: String, to: String, member: String) = Reference(from, "run", to, member, ReferenceKind.CALL)

    @Test
    fun `finds a declared dependency held by one member of one class`() {
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("a.Main", "a.Other"), listOf(call("a.Main", "u.Text", "slug"), call("a.Other", "u.Text", "slug"), call("a.Main", "s.Store", "save"), call("a.Main", "s.Store", "load"), call("a.Main", "s.Cache", "get"))),
            ":util" to Bytecode(setOf("u.Text"), emptyList(), sizes = listOf(InlineClasses.Size("u.Text", 3, 30, false))),
            ":store" to Bytecode(setOf("s.Store", "s.Cache"), emptyList()),
        )
        val arcs = ThinArcs.find(bytecode, mapOf(":app" to setOf(":util", ":store")))
        val thin = arcs.single()
        assertEquals(Triple(":app", ":util", setOf("Text.slug")), Triple(thin.from, thin.to, thin.members))
        assertEquals(30, thin.clsInstructions)
        assertTrue("| :app | :util | `Text.slug` | 2 | `Main`, `Other` | 30 |" in ThinArcs.section(arcs))
    }
}
