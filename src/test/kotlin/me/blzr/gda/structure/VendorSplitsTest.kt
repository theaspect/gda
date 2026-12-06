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
    fun `leaves interfaces and generated members alone`() {
        val api = mapOf(":api" to Bytecode(setOf("c.Export"), code.getValue(":core").references, shapes = mapOf("c.Export" to setOf("interface"))))
        assertEquals(emptyMap<String, VendorSplits.Split>(), VendorSplits.find(api, vendorOf))
        val intercepted = mapOf(":core" to Bytecode(setOf("c.Export"), listOf(
            Reference("c.Export", "Intercepted.acmeRows", "acme.Field", "x", ReferenceKind.CALL), Reference("c.Export", "Intercepted.acmeHeader", "acme.Field", "x", ReferenceKind.CALL),
        )))
        assertEquals(emptyMap<String, VendorSplits.Split>(), VendorSplits.find(intercepted, vendorOf))
    }

    @Test
    fun `gives a vendor part a contract the core calls instead`() {
        // c.Pipeline (core) calls the acme methods of c.Export; with contracts, it calls c.Export#2^ instead.
        val withCaller = mapOf(
            ":core" to Bytecode(
                setOf("c.Export", "c.Pipeline"),
                code.getValue(":core").references + Reference("c.Pipeline", "run", "c.Export", "acmeRows", ReferenceKind.CALL),
            ),
        )
        val split = VendorSplits.find(withCaller, vendorOf).getValue("c.Export")
        val problem = StructureAdapter.problem(
            listOf(me.blzr.gda.model.ProjectInfo(":core", emptyList(), emptyMap())), withCaller, Depth.MODULE, emptySet(),
            vendors = Vendors(sortedMapOf("acme" to listOf("acme"), "zeta" to listOf("zeta"))),
            splits = mapOf("c.Export" to split.groups), splitVendors = mapOf("c.Export" to split.vendors), contracts = true,
        ).problem

        assertTrue(problem.edges.any { it.from.atom == "c.Pipeline" && it.to.atom == "c.Export#2^" })
        assertTrue(problem.edges.any { it.from.atom == "c.Export#2" && it.to.atom == "c.Export#2^" })
        assertTrue("c.Export#2^" in problem.splits!!.parts.getValue("c.Export"))
        assertEquals(1, problem.splits!!.scope["c.Export"])
        // Reaching the contract reaches its implementation: not dead code.
        val dead = DeadCode.find(problem, withCaller, EntryPoints(), pinned = setOf("c.Pipeline"))
        assertTrue("c.Export#2" !in dead.unreachable, dead.unreachable.toString())
    }

    @Test
    fun `gives an interface no contract, and labels no contract with a vendor`() {
        val withCaller = mapOf(
            ":core" to Bytecode(
                setOf("c.Export", "c.Pipeline", "acme.Api"),
                code.getValue(":core").references + Reference("c.Pipeline", "run", "c.Export", "acmeRows", ReferenceKind.CALL) +
                    Reference("c.Pipeline", "run", "acme.Api", "fetch", ReferenceKind.CALL),
                shapes = mapOf("acme.Api" to setOf("interface")),
            ),
        )
        val split = VendorSplits.find(withCaller, vendorOf).getValue("c.Export")
        val problem = StructureAdapter.problem(
            listOf(me.blzr.gda.model.ProjectInfo(":core", emptyList(), emptyMap())), withCaller, Depth.MODULE, emptySet(),
            vendors = Vendors(sortedMapOf("acme" to listOf("acme"), "zeta" to listOf("zeta"))),
            splits = mapOf("c.Export" to split.groups), splitVendors = mapOf("c.Export" to split.vendors), contracts = true,
        ).problem

        assertTrue(problem.edges.none { it.to.atom == "acme.Api^" })
        assertTrue(problem.labels!!.atomLabels.keys.none { it.endsWith("^") })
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
