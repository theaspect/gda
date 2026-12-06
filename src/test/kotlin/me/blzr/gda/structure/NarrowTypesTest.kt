package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Depending on an interface instead of a class (Q65). */
class NarrowTypesTest {
    private fun call(from: String, to: String, member: String) = Reference(from, "run", to, member, ReferenceKind.CALL)
    private fun inherit(from: String, to: String) = Reference(from, "", to, "", ReferenceKind.INHERIT)

    // d.Named (getName) ← d.Party (getName, getId) ← d.Client (concrete, in :dom). :app uses Client's name only.
    private val code = mapOf(
        ":api" to Bytecode(setOf("d.Named", "d.Party"), listOf(inherit("d.Party", "d.Named")), shapes = mapOf("d.Named" to setOf("interface"), "d.Party" to setOf("interface")),
            members = mapOf("d.Named" to setOf("getName"), "d.Party" to setOf("getName", "getId"))),
        ":dom" to Bytecode(setOf("d.Client"), listOf(inherit("d.Client", "d.Party"))),
        ":app" to Bytecode(setOf("a.Label", "a.Make"), listOf(call("a.Label", "d.Client", "getName"), call("a.Make", "d.Client", "<init>"))),
    )

    @Test
    fun `narrows a reference to the smallest interface declaring what it uses`() {
        assertEquals(listOf(NarrowTypes.Narrowing("a.Label", "d.Client", "d.Named", setOf("getName"))), NarrowTypes.find(code))
    }

    @Test
    fun `finds the module dependency that goes once every reference is narrowed`() {
        val moduleOf = { cls: String -> code.entries.firstOrNull { cls in it.value.classes }?.key }
        val onlyLabel = code + (":app" to Bytecode(setOf("a.Label"), listOf(call("a.Label", "d.Client", "getName"))))
        val removals = NarrowTypes.removals(onlyLabel, NarrowTypes.find(onlyLabel), moduleOf)

        assertEquals(listOf(":app" to ":dom"), removals.map { it.from to it.to })
        // With a class creating Client in :app, the dependency stays.
        assertEquals(emptyList<NarrowTypes.Removal>(), NarrowTypes.removals(code, NarrowTypes.find(code), moduleOf).filter { it.from == ":app" && it.to == ":dom" })
    }
}
