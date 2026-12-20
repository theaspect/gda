package me.blzr.gda.structure

import me.blzr.gda.structure.VariantShapes.Shape
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Each way of spelling "one of these kinds", judged for a change into every other (F13, D182). */
class VariantShapesTest {
    private fun stateless(cls: String, vararg supertypes: String) = VariantShapes.ClassShape(cls, supertypes.toList(), 0)
    private fun stateful(cls: String, vararg supertypes: String) = VariantShapes.ClassShape(cls, supertypes.toList(), 1)
    private fun ref(from: String, to: String) = Reference(from, "run", to, "", ReferenceKind.CALL)
    private fun typeSwitch(cls: String, vararg cases: String) = RepeatedSwitches.Site(cls, "run", "", RepeatedSwitches.Kind.TYPE, cases.toSet())

    private fun moves(bytecode: Map<String, Bytecode>) = VariantShapes.find(bytecode).map { it.root to (it.now to it.to) }.toSet()

    @Test
    fun `a sealed type of stateless objects becomes an enum`() {
        val core = Bytecode(
            setOf("s.Mode"), emptyList(),
            classShapes = listOf(stateless("s.Mode\$On", "s.Mode"), stateless("s.Mode\$Off", "s.Mode"), stateless("s.Mode\$Auto", "s.Mode")),
            sealed = mapOf("s.Mode" to listOf("s.Mode\$On", "s.Mode\$Off", "s.Mode\$Auto")),
        )

        assertEquals(setOf("s.Mode" to (Shape.SEALED to Shape.ENUM)), moves(mapOf(":core" to core)))
    }

    @Test
    fun `a sealed type whose cases each bring their own module, never switched on, opens into beans`() {
        val core = Bytecode(
            setOf("s.Store", "s.Disk", "s.Cloud"), listOf(ref("s.Disk", "x.Files"), ref("s.Cloud", "y.Bucket")),
            classShapes = listOf(stateful("s.Disk", "s.Store"), stateful("s.Cloud", "s.Store")),
            sealed = mapOf("s.Store" to listOf("s.Disk", "s.Cloud")),
        )
        val bytecode = mapOf(":core" to core, ":files" to Bytecode(setOf("x.Files"), emptyList()), ":cloud" to Bytecode(setOf("y.Bucket"), emptyList()))

        assertEquals(setOf("s.Store" to (Shape.SEALED to Shape.BEANS)), moves(bytecode))
    }

    @Test
    fun `stateless implementations in one module become an enum, tested ones a sealed type`() {
        val core = Bytecode(
            setOf("i.Rule", "i.Upper", "i.Lower", "i.Trim", "i.Shape", "i.Circle", "i.Square", "i.Line", "i.Draw"), emptyList(),
            shapes = mapOf("i.Rule" to setOf("interface"), "i.Shape" to setOf("interface")),
            classShapes = listOf(stateless("i.Upper", "i.Rule"), stateless("i.Lower", "i.Rule"), stateless("i.Trim", "i.Rule"),
                stateful("i.Circle", "i.Shape"), stateful("i.Square", "i.Shape"), stateful("i.Line", "i.Shape")),
            switches = listOf(typeSwitch("i.Draw", "i.Circle", "i.Square"), typeSwitch("i.Draw", "i.Square", "i.Line").copy(member = "size")),
        )

        assertEquals(setOf("i.Rule" to (Shape.BEANS to Shape.ENUM), "i.Shape" to (Shape.BEANS to Shape.SEALED)), moves(mapOf(":core" to core)))
    }

    @Test
    fun `enums sharing an interface, in one module and named together, become one enum`() {
        val core = Bytecode(
            setOf("i.Code", "i.Http", "i.Db", "i.Report"), listOf(ref("i.Report", "i.Http"), ref("i.Report", "i.Db")),
            shapes = mapOf("i.Code" to setOf("interface")),
            classShapes = listOf(stateless("i.Http", "i.Code"), stateless("i.Db", "i.Code")),
            enums = setOf("i.Http", "i.Db"),
        )

        assertEquals(setOf("i.Code" to (Shape.ENUMS to Shape.ENUM)), moves(mapOf(":core" to core)))
    }

    @Test
    fun `cases passing values to their base, or objects holding properties, hold state (R153)`() {
        // Subclasses created per use, each passing a path to the base; objects whose properties load files.
        val sealedCore = Bytecode(
            setOf("s.Outcome"), emptyList(),
            classShapes = listOf("s.Outcome\$Missing", "s.Outcome\$Invalid", "s.Outcome\$Late")
                .map { VariantShapes.ClassShape(it, listOf("s.Outcome"), 0, noArgs = false) },
            sealed = mapOf("s.Outcome" to listOf("s.Outcome\$Missing", "s.Outcome\$Invalid", "s.Outcome\$Late")),
        )
        val objects = Bytecode(
            setOf("k.Glossary", "k.Colors", "k.Sizes", "k.Blank"), emptyList(),
            shapes = mapOf("k.Glossary" to setOf("interface")),
            classShapes = listOf("k.Colors", "k.Sizes", "k.Blank").map { VariantShapes.ClassShape(it, listOf("k.Glossary"), 0, statics = 1) },
        )

        assertTrue(VariantShapes.find(mapOf(":core" to sealedCore, ":dsl" to objects)).isEmpty())
    }

    @Test
    fun `stateless implementations with long bodies are strategies, not constants`() {
        // Like a search's move generators: objects without state, each a page of logic.
        val core = Bytecode(
            setOf("g.Generator", "g.Atoms", "g.Groups", "g.Clusters"), emptyList(),
            shapes = mapOf("g.Generator" to setOf("interface")),
            classShapes = listOf("g.Atoms", "g.Groups", "g.Clusters").map { VariantShapes.ClassShape(it, listOf("g.Generator"), 0, 1, 400) },
        )

        assertTrue(VariantShapes.find(mapOf(":core" to core)).isEmpty())
    }

    @Test
    fun `stateful implementations spread over modules, never tested by type, stay beans`() {
        val bytecode = mapOf(
            ":core" to Bytecode(setOf("i.Sink"), emptyList(), shapes = mapOf("i.Sink" to setOf("interface"))),
            ":a" to Bytecode(setOf("a.FileSink"), emptyList(), classShapes = listOf(stateful("a.FileSink", "i.Sink"))),
            ":b" to Bytecode(setOf("b.DbSink", "b.LogSink"), emptyList(), classShapes = listOf(stateful("b.DbSink", "i.Sink"), stateful("b.LogSink", "i.Sink"))),
        )

        assertTrue(VariantShapes.find(bytecode).isEmpty())
        assertEquals("", VariantShapes.section(bytecode))
    }
}
