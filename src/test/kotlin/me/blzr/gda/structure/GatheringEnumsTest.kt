package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Enums gathering the knowledge of other modules, and how to split them (F12, D181). */
class GatheringEnumsTest {
    private val kinds = listOf("IMPORT", "EXPORT", "CLEANUP", "ANALYZE", "DERIVE", "FILTER")

    /** `IMPORT` → `Import`, as a case class is named. */
    private fun camel(constant: String) = constant.lowercase().replaceFirstChar { it.uppercase() }

    private fun uses(from: String, vararg constants: String) = constants.map { Reference(from, "run", "core.Kind", it, ReferenceKind.CALL) }

    private fun core(vararg users: Reference) = ":core" to Bytecode(
        setOf("core.Kind") + users.map { it.fromClass }, users.toList(), enumConstants = mapOf("core.Kind" to kinds),
    )

    private fun module(name: String, refs: List<Reference>) = name to Bytecode(refs.map { it.fromClass }.toSet(), refs)

    private fun strategy(bytecode: Map<String, Bytecode>) = GatheringEnums.find(bytecode).single().strategy

    @Test
    fun `a case whose classes spread over modules, switched over there, splits into beans`() {
        // Each kind has its handler in :app and its API in :api, named after it; a dispatcher in :app switches over all.
        val app = kinds.flatMap { uses("app.${camel(it)}Handler", it) } + uses("app.Dispatcher", *kinds.toTypedArray())
        val api = kinds.flatMap { uses("api.${camel(it)}Api", it) }
        val bytecode = mapOf(core(), module(":app", app), module(":api", api))

        val finding = GatheringEnums.find(bytecode).single()

        assertEquals(GatheringEnums.Strategy.BEANS, finding.strategy)
        assertEquals(setOf("app.ImportHandler", "api.ImportApi"), finding.cases["IMPORT"])
        assertEquals(setOf("app.Dispatcher"), finding.shared)
        assertTrue("**beans**" in GatheringEnums.section(bytecode))
    }

    @Test
    fun `cases each living in one module, the modules several, split into an enum per module`() {
        val x = listOf("IMPORT", "EXPORT", "CLEANUP").flatMap { uses("x.${camel(it)}Job", it) }
        val y = listOf("ANALYZE", "DERIVE", "FILTER").flatMap { uses("y.${camel(it)}Job", it) }

        assertEquals(GatheringEnums.Strategy.ENUMS, strategy(mapOf(core(), module(":x", x), module(":y", y))))
    }

    @Test
    fun `cases kept in its module and switched over in two places want a sealed interface`() {
        val inside = kinds.flatMap { uses("core.${camel(it)}Case", it) } +
            uses("core.SwitchOne", *kinds.toTypedArray()) + uses("core.SwitchTwo", *kinds.toTypedArray())

        assertEquals(GatheringEnums.Strategy.SEALED, strategy(mapOf(core(*inside.toTypedArray()))))
    }

    @Test
    fun `a vocabulary, or constants used together, is a normal enum`() {
        // Named where used, in other modules too, but no class of a case's own: a vocabulary.
        val vocabulary = uses("app.Report", "IMPORT") + uses("app.Screen", "EXPORT") + uses("web.Page", "CLEANUP", "DERIVE")
        assertEquals(GatheringEnums.Strategy.KEEP, strategy(mapOf(core(), module(":app", vocabulary))))

        // A state machine: every user names most states.
        val machine = uses("app.Flow", "IMPORT", "EXPORT", "CLEANUP") + uses("app.Report", "ANALYZE", "DERIVE", "FILTER", "IMPORT")
        assertEquals(GatheringEnums.Strategy.KEEP, strategy(mapOf(core(), module(":app", machine))))
        assertEquals("", GatheringEnums.section(mapOf(core(), module(":app", machine))))
    }
}
