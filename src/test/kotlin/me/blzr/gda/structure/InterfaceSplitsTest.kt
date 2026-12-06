package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Interfaces split by their clients (Q64). */
class InterfaceSplitsTest {
    private fun use(from: String, member: String) = Reference(from, "run", "c.Store", member, ReferenceKind.CALL)

    @Test
    fun `groups an interface's methods by the clients using them`() {
        val code = mapOf(
            ":p" to Bytecode(
                setOf("c.Store", "r.Reader", "r.Report", "w.Writer"),
                listOf(use("r.Reader", "get"), use("r.Reader", "find"), use("r.Report", "find"), use("w.Writer", "save"), use("w.Writer", "delete")),
                shapes = mapOf("c.Store" to setOf("interface")),
            ),
        )

        assertEquals(mapOf("c.Store" to listOf(setOf("get", "find"), setOf("save", "delete"))), InterfaceSplits.find(code))
    }

    @Test
    fun `leaves an interface every client uses whole`() {
        val code = mapOf(
            ":p" to Bytecode(
                setOf("c.Store", "a.A"),
                listOf(use("a.A", "get"), use("a.A", "save"), use("a.A", "find"), use("a.A", "delete")),
                shapes = mapOf("c.Store" to setOf("interface")),
            ),
        )

        assertEquals(emptyMap<String, List<Set<String>>>(), InterfaceSplits.find(code))
    }
}
