package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Vendor module trees (F12). */
class VendorTreesTest {
    private val sync = (1..6).map { "x.acme.sync.Sync$it" }
    private val links = (1..4).map { "x.acme.links.Link$it" }
    private val odd = listOf("x.acme.misc.One", "x.acme.more.Two")
    private val bytecode = mapOf(
        ":acme" to Bytecode((sync + odd).toSet(), emptyList()),
        ":app" to Bytecode((links + "x.app.Main").toSet(), listOf(Reference("x.app.Main", "run", "x.acme.sync.Sync1", "go", ReferenceKind.CALL))),
    )
    private val vendorOf = { cls: String -> if (".acme." in cls) setOf("acme") else emptySet() }

    @Test
    fun `groups a vendor's classes by function with where they live and who uses them`() {
        val functions = VendorTrees.functions(bytecode, vendorOf).getValue("acme")
        assertEquals(listOf("sync" to 6, "links" to 4, "other" to 2), functions.map { it.function to it.classes.size })
        assertEquals(setOf(":app"), functions.first().users)
        assertEquals(setOf(":app"), functions[1].modules)
        assertTrue("| `sync` | 6 | :acme | :app |" in VendorTrees.section(bytecode, vendorOf))
    }
}
