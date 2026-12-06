package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Core classes split by vendor (M1b). */
class VendorSplitsTest {
    private fun ref(fromMember: String, to: String) = Reference("c.Export", fromMember, to, "x", ReferenceKind.CALL)

    private val code = mapOf(
        ":core" to Bytecode(
            setOf("c.Export"),
            listOf(
                ref("acmeRows", "acme.Field"), ref("acmeHeader", "acme.Field"),
                ref("zetaRows", "zeta.Field"), ref("zetaHeader", "zeta.Field"),
                ref("write", "c.Sheet"), ref("both", "acme.Field"), ref("both", "zeta.Field"), ref("lonely", "acme.Other"),
            ),
        ),
    )
    private val vendorOf = { cls: String -> setOfNotNull(cls.substringBefore('.').takeIf { it in setOf("acme", "zeta") }) }

    @Test
    fun `gives each vendor its methods, the rest staying the core`() {
        val split = VendorSplits.find(code, vendorOf).getValue("c.Export")

        assertEquals(listOf(null, "acme", "zeta"), split.vendors)
        assertEquals(setOf("acmeRows", "acmeHeader", "lonely"), split.groups[1])
        assertEquals(setOf("zetaRows", "zetaHeader"), split.groups[2])
        assertEquals(setOf("write", "both"), split.groups[0])
    }

    @Test
    fun `labels a vendor's part with its vendor`() {
        val split = VendorSplits.find(code, vendorOf).getValue("c.Export")
        val problem = StructureAdapter.problem(
            listOf(me.blzr.gda.model.ProjectInfo(":core", emptyList(), emptyMap())), code, Depth.MODULE, emptySet(),
            vendors = Vendors(sortedMapOf("acme" to listOf("acme"), "zeta" to listOf("zeta"))),
            splits = mapOf("c.Export" to split.groups), splitVendors = mapOf("c.Export" to split.vendors),
        ).problem

        assertEquals(setOf("acme"), problem.labels!!.atomLabels["c.Export#2"])
        assertEquals(setOf("zeta"), problem.labels!!.atomLabels["c.Export#3"])
        assertTrue("c.Export" !in problem.labels!!.atomLabels)
    }
}
