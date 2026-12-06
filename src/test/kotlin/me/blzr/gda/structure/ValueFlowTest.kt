package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/** A class whose calls pass ids of different origins to one method. */
class FlowSample {
    fun entry(id: UUID) = store(id.toString())
    fun row(code: String) = store(code)
    fun viaLocal(code: String): Int {
        val trimmed = code
        return store(trimmed)
    }
    fun fromConstant() = store("XYZ-1")
    fun outer(policyId: String) = row(policyId)
    fun store(policyId: String) = policyId.length
}

/** Value flow along call chains (F10). */
class ValueFlowTest {
    private val name = FlowSample::class.java.name
    private val read = ValueFlow.read(FlowSample::class.java.getResourceAsStream("/${name.replace('.', '/')}.class")!!.readBytes())

    @Test
    fun `follows an argument to a call, a parameter through a local, or a constant`() {
        val intoStore = read.flows.filter { it.toMember == "store" }.map { it.fromMember to it.origin }.toSet()
        assertEquals(
            setOf(
                "entry" to ValueFlow.Origin(ValueFlow.Kind.CALL, "java.util.UUID", "toString"),
                "row" to ValueFlow.Origin(ValueFlow.Kind.PARAMETER, index = 0),
                "viaLocal" to ValueFlow.Origin(ValueFlow.Kind.PARAMETER, index = 0),
                "fromConstant" to ValueFlow.Origin(ValueFlow.Kind.CONSTANT, name = "XYZ-1"),
            ),
            intoStore,
        )
        assertEquals(listOf("policyId:java.lang.String"), read.parameters["$name#store"])
    }

    @Test
    fun `follows a parameter into its callers, up to the entries`() {
        val origins = ValueFlow.resolve(read.flows)(name, "store", 0).keys.map(ValueFlow::describe).toSet()
        assertEquals(setOf("a UUID as text", "input of `FlowSample.outer`", "input of `FlowSample.viaLocal`", "constant \"XYZ-1\""), origins)
    }

    @Test
    fun `reports what a string id holds`() {
        val section = ValueFlow.section(mapOf(":app" to Bytecode(setOf(name), emptyList(), flows = read.flows, parameters = read.parameters)))
        assertTrue("| `policyId` |" in section, section)
        assertTrue("a UUID as text" in section, section)
    }
}
