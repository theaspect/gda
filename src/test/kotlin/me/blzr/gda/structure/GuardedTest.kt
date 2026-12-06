package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Types split apart for security (D107). */
class GuardedTest {
    private fun call(from: String, to: String, member: String) = Reference(from, "run", to, member, ReferenceKind.CALL)
    private fun inherit(from: String, to: String) = Reference(from, "", to, "", ReferenceKind.INHERIT)

    // c.StoreApi (read) ← c.StoreWriteApi (write); c.Report only reads through the writing API, c.Sync writes.
    private val code = mapOf(
        ":client" to Bytecode(
            setOf("c.StoreApi", "c.StoreWriteApi"), listOf(inherit("c.StoreWriteApi", "c.StoreApi")),
            shapes = mapOf("c.StoreApi" to setOf("interface"), "c.StoreWriteApi" to setOf("interface")),
            members = mapOf("c.StoreApi" to setOf("get"), "c.StoreWriteApi" to setOf("put")),
        ),
        ":app" to Bytecode(
            setOf("a.Report", "a.Sync"),
            listOf(call("a.Report", "c.StoreWriteApi", "get"), call("a.Sync", "c.StoreWriteApi", "get"), call("a.Sync", "c.StoreWriteApi", "put")),
        ),
    )
    private val guarded = Guarded(listOf("*WriteApi"))

    @Test
    fun `matches a simple name, a nested class's own name, or a full name`() {
        assertTrue(guarded.of("c.StoreWriteApi"))
        assertTrue(guarded.of("c.Client\$StoreWriteApi"))
        assertFalse(guarded.of("c.StoreApi"))
        assertTrue(Guarded(listOf("c.*Write*")).of("c.StoreWriteApi"))
        assertFalse(Guarded(listOf("x.*Write*")).of("c.StoreWriteApi"))
    }

    @Test
    fun `narrows a writing API used only to read to its read API`() {
        val narrowings = NarrowTypes.find(code)
        assertEquals(listOf(NarrowTypes.Narrowing("a.Report", "c.StoreWriteApi", "c.StoreApi", setOf("get"))), narrowings)
        val section = guarded.section(code, narrowings)
        assertTrue("| `Report` | `StoreWriteApi` | `StoreApi` | get |" in section, section)
    }

    @Test
    fun `lists who holds a guarded type, by module`() {
        assertEquals(mapOf(":app" to mapOf("a.Report" to sortedSetOf("c.StoreWriteApi"), "a.Sync" to sortedSetOf("c.StoreWriteApi"))), guarded.holders(code))
    }
}
