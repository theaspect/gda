package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Enums gathering the knowledge of other modules, and how to split them (F12, D181). */
class GatheringEnumsTest {
    private val kinds = listOf("PRINT", "SCAN", "COPY", "FAX", "STAPLE", "FOLD")

    /** `PRINT` → `Import`, as a case class is named. */
    private fun camel(constant: String) = constant.lowercase().replaceFirstChar { it.uppercase() }

    private fun uses(from: String, vararg constants: String) = named(from, "run", *constants)

    /** A case class holds its constant as its identity: read in its constructor (passed to a base, a property set). */
    private fun holds(from: String, constant: String) = named(from, "<init>", constant)

    private fun named(from: String, member: String, vararg constants: String) =
        constants.map { Reference(from, member, "core.Kind", it, ReferenceKind.CALL) }

    private fun core(vararg users: Reference) = ":core" to Bytecode(
        setOf("core.Kind") + users.map { it.fromClass }, users.toList(), enumConstants = mapOf("core.Kind" to kinds),
    )

    private fun module(name: String, refs: List<Reference>) = name to Bytecode(refs.map { it.fromClass }.toSet(), refs)

    private fun strategy(bytecode: Map<String, Bytecode>) = GatheringEnums.find(bytecode).single().strategy

    @Test
    fun `a case whose classes spread over modules, switched over there, splits into beans`() {
        // Each kind has its handler in :app and its API in :api, named after it; a dispatcher in :app switches over all.
        val app = kinds.flatMap { holds("app.${camel(it)}Handler", it) } + uses("app.Dispatcher", *kinds.toTypedArray())
        val api = kinds.flatMap { holds("api.${camel(it)}Api", it) }
        val bytecode = mapOf(core(), module(":app", app), module(":api", api))

        val finding = GatheringEnums.find(bytecode).single()

        assertEquals(GatheringEnums.Strategy.BEANS, finding.strategy)
        assertEquals(setOf("app.PrintHandler", "api.PrintApi"), finding.cases["PRINT"])
        assertEquals(setOf("app.Dispatcher"), finding.shared)
        assertTrue("**beans**" in GatheringEnums.section(bytecode))

        // 27 commits to the enum's file, each rerunning the two modules above :core: what the split stops.
        val withSource = bytecode + (":core" to bytecode.getValue(":core").copy(sources = mapOf("core.Kind" to "core/Kind.kt")))
        val dependsOn = mapOf(":core" to emptySet(), ":app" to setOf(":core"), ":api" to setOf(":core"))
        val section = GatheringEnums.section(withSource, changes = { mapOf("core/Kind.kt" to 27) }, dependsOn = dependsOn)
        assertTrue("| 27 | 2 |" in section, section)
    }

    @Test
    fun `cases each living in one module, the modules several, split into an enum per module`() {
        val x = listOf("PRINT", "SCAN", "COPY").flatMap { holds("x.${camel(it)}Job", it) }
        val y = listOf("FAX", "STAPLE", "FOLD").flatMap { holds("y.${camel(it)}Job", it) }

        assertEquals(GatheringEnums.Strategy.ENUMS, strategy(mapOf(core(), module(":x", x), module(":y", y))))
    }

    @Test
    fun `cases kept in its module and switched over in two places want a sealed interface`() {
        val inside = kinds.flatMap { holds("core.${camel(it)}Case", it) } +
            uses("core.SwitchOne", *kinds.toTypedArray()) + uses("core.SwitchTwo", *kinds.toTypedArray())

        assertEquals(GatheringEnums.Strategy.SEALED, strategy(mapOf(core(*inside.toTypedArray()))))
    }

    @Test
    fun `a vocabulary, or constants used together, is a normal enum`() {
        // Named where used, in other modules too, but no class of a case's own: a vocabulary.
        val vocabulary = uses("app.Report", "PRINT") + uses("app.Screen", "SCAN") + uses("web.Page", "COPY", "STAPLE")
        assertEquals(GatheringEnums.Strategy.KEEP, strategy(mapOf(core(), module(":app", vocabulary))))

        // A state machine: every user names most states.
        val machine = uses("app.Flow", "PRINT", "SCAN", "COPY") + uses("app.Report", "FAX", "STAPLE", "FOLD", "PRINT")
        assertEquals(GatheringEnums.Strategy.KEEP, strategy(mapOf(core(), module(":app", machine))))
        assertEquals("", GatheringEnums.section(mapOf(core(), module(":app", machine))))
    }

    @Test
    fun `classes only comparing with a constant, or passing it on, are its features, not its cases (R153)`() {
        // `require(kind == PRINT)` in a method: named after the case, but not its implementation.
        val guards = kinds.flatMap { uses("app.${camel(it)}ExportController", it) + uses("app.${camel(it)}Report", it) }

        assertEquals(GatheringEnums.Strategy.KEEP, strategy(mapOf(core(), module(":app", guards))))
    }

    @Test
    fun `cases already subclasses of one base move the enum next to them, or drop the tag at home (R153)`() {
        // Each controller passes its constant to one base: the dispatch exists already.
        val controllers = kinds.map { "app.${camel(it)}Controller" }
        val app = kinds.flatMap { holds("app.${camel(it)}Controller", it) }
        val shapes = controllers.map { VariantShapes.ClassShape(it, listOf("app.BaseController"), 0) }
        val moved = mapOf(core(), ":app" to Bytecode(controllers.toSet(), app, classShapes = shapes))
        assertEquals(GatheringEnums.Strategy.MOVE, strategy(moved))
        assertTrue("**move**" in GatheringEnums.section(moved))

        // A value hierarchy beside its tag: the base sealed, the tag dropped.
        val values = kinds.map { "core.${camel(it)}Response" }
        val home = Bytecode(
            setOf("core.Kind") + values, kinds.flatMap { holds("core.${camel(it)}Response", it) },
            enumConstants = mapOf("core.Kind" to kinds), classShapes = values.map { VariantShapes.ClassShape(it, listOf("core.Response"), 0) },
        )
        assertEquals(GatheringEnums.Strategy.UNTAG, strategy(mapOf(":core" to home)))
    }
}
