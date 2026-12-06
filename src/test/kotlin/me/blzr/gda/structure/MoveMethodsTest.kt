package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Move-method candidates (Q35). */
class MoveMethodsTest {
    private fun call(from: String, fromMember: String, to: String, member: String) = Reference(from, fromMember, to, member, ReferenceKind.CALL)

    @Test
    fun `finds a method one class calls and that mostly uses that class`() {
        val bytecode = mapOf(
            ":lib" to Bytecode(
                setOf("x.Util"),
                listOf(call("x.Util", "total", "y.Order", "items"), call("x.Util", "total", "y.Order", "discount"), call("x.Util", "other", "x.Util", "total")),
            ),
            ":app" to Bytecode(setOf("y.Order"), listOf(call("y.Order", "checkout", "x.Util", "total"), call("y.Order", "print", "x.Util", "format"))),
        )
        val found = MoveMethods.find(bytecode)
        assertEquals(listOf(MoveMethods.Candidate("x.Util", "total", "y.Order", 1, 2, 0)), found)
        assertTrue("| `Util.total` | `Order` | 1 | 2 / 0 | :lib → :app |" in MoveMethods.section(bytecode))
    }
}
