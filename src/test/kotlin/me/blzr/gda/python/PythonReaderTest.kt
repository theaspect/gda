package me.blzr.gda.python

import me.blzr.gda.structure.ReferenceKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File

/** The Python reader on the `python-shop` fixture, parsed by the machine's Python (skipped without one). */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PythonReaderTest {
    private val dir = File("src/test/resources/fixtures/python-shop")
    private lateinit var read: me.blzr.gda.structure.StructureCache.Read

    @BeforeAll
    fun parse() {
        assumeTrue(pythonAvailable(), "no python on the PATH")
        read = PythonReader.read(dir, SystemPython())
    }

    private fun refs(from: String) = read.bytecode.values.flatMap { it.references }.filter { it.fromClass == from }

    @Test
    fun `knows a Python project from a Gradle build`() {
        assertTrue(PythonReader.isPythonProject(dir))
        assertFalse(PythonReader.isPythonProject(File("src/test/resources/fixtures/structure")))
    }

    @Test
    fun `a module per subpackage of the root package, through a package holding only subpackages`() {
        assertEquals(listOf(":shop", ":shop.core", ":shop.orders", ":shop.plugins.csv", ":shop.web"), read.projects.map { it.path })
        // The pass-through package's __init__ stays with the module above it.
        assertEquals(setOf("shop.__init__", "shop.__main__", "shop.plugins.__init__"), read.bytecode.getValue(":shop").classes)
        assertEquals(setOf("shop.core.__init__", "shop.core.base", "shop.core.ids", "shop.core.money"), read.bytecode.getValue(":shop.core").classes)
    }

    @Test
    fun `resolves absolute, relative and re-exported imports to the modules defining the names`() {
        val app = refs("shop.web.app").map { it.toClass to it.toMember }.toSet()
        // `from shop.orders import Order` goes through the package's __init__ to the module defining Order.
        assertTrue("shop.orders.order" to "Order" in app, "$app")
        // `import shop.core.money` then `shop.core.money.Money(...)`: the member from the attribute chain.
        assertTrue("shop.core.money" to "Money" in app, "$app")
        // `from shop.plugins.csv import export` imports a module: `export.write` is its member.
        assertTrue("shop.plugins.csv.export" to "write" in app, "$app")

        val order = refs("shop.orders.order")
        assertEquals(ReferenceKind.INHERIT, order.single { it.toClass == "shop.core.base" }.kind)
        // Money is used twice: a parameter's annotation and a call.
        assertEquals(2, order.single { it.toClass == "shop.core.money" }.count)
        // `from ..core import ids`, then `ids.new_id()`.
        assertEquals("new_id", order.single { it.toClass == "shop.core.ids" }.toMember)
        // An import under TYPE_CHECKING is a reference too, of its own kind: the type checker needs the module (PY7).
        assertEquals(ReferenceKind.TYPE_ONLY, refs("shop.orders.repo").single { it.toClass == "shop.orders.order" }.kind)
        // An import inside a function is deferred (PY7): `from shop.orders import repo`, then `repo.OrderRepo`.
        val deferred = refs("shop.core.ids").single { it.toClass == "shop.orders.repo" }
        assertEquals(ReferenceKind.DEFERRED, deferred.kind)
        assertEquals("OrderRepo", deferred.toMember)
    }

    @Test
    fun `module dependencies are the imports between modules, deferred ones too`() {
        assertEquals(setOf(":shop.core", ":shop.orders", ":shop.plugins.csv"), read.dependsOn.getValue(":shop.web"))
        // orders/receipt.py uses web/format.py's price (PY16c's fixture): a dependency up, and the cycle grows.
        assertEquals(setOf(":shop.core", ":shop.web"), read.dependsOn.getValue(":shop.orders"))
        assertEquals(setOf(":shop.orders"), read.dependsOn.getValue(":shop.core"))
    }

    @Test
    fun `the module cycle at the start, each dependency's imports by kind (PY8)`() {
        val cycle = me.blzr.gda.structure.ModuleCycles.find(read.bytecode).single()
        assertEquals(listOf(":shop.core", ":shop.orders", ":shop.web"), cycle.modules)
        val back = cycle.arcs.single { it.from == ":shop.core" }
        assertEquals(mapOf(ReferenceKind.DEFERRED to 1), back.byKind)
        val section = me.blzr.gda.structure.ModuleCycles.section(listOf(cycle))
        assertTrue("5 dependencies; 1 held by deferred or type-only imports alone." in section, section)
    }

    @Test
    fun `references come from the top-level function using them, so a file splits into its halves (PY16)`() {
        // report.py: total and doubled (RATE) use Money; label and _upper (SUFFIX) share nothing with them.
        val money = refs("shop.orders.report").single { it.toClass == "shop.core.money" }
        assertEquals("total", money.fromMember)
        val split = me.blzr.gda.structure.Cohesion.find(read.bytecode, minMethods = 2).single { it.cls == "shop.orders.report" }
        assertEquals(setOf(setOf("_upper", "label"), setOf("doubled", "total")), split.groups.map { it.methods.toSet() }.toSet())
        // A module-level table of the file's functions references them from its own name (PY20), so neither half looks
        // unused, and the table joins no halves.
        assertEquals(setOf("label", "total"), refs("shop.orders.report").filter { it.fromMember == "ACTIONS" && it.toClass == "shop.orders.report" }.map { it.toMember }.toSet())
    }

    @Test
    fun `a function alone importing a layer up is a part of its own (PY16b)`() {
        // ids.py: last_order_id imports the order repository (orders, a layer above core); new_id imports nothing of ours.
        val layers = listOf(listOf(":shop.core"), listOf(":shop.orders"), listOf(":shop.web"))
        val splits = me.blzr.gda.structure.ImportSplits.find(read.bytecode, layers)
        assertEquals(listOf(setOf("new_id"), setOf("last_order_id")), splits["shop.core.ids"]?.groups)
        assertEquals(listOf(":shop.orders"), splits["shop.core.ids"]?.to)
        // Without a layer order nothing goes up.
        assertTrue(me.blzr.gda.structure.ImportSplits.find(read.bytecode, emptyList()).isEmpty())
        // PY21: of last_order_id's statements, the import (line 12) and the return (15) reach orders; line 14 reads the
        // file's PREFIX, which stays: a split of the function, not a move of it whole.
        val moduleOf = read.bytecode.flatMap { (module, b) -> b.classes.map { it to module } }.toMap()
        val phase = me.blzr.gda.structure.SplitPhase.find(splits, read.statements, moduleOf::get).single()
        assertEquals(listOf(12..12, 15..15), phase.upLines)
        assertEquals(listOf(14..14), phase.otherLines)
        assertEquals(setOf("PREFIX"), phase.stays)
        assertTrue("| `shop.core.ids` | `last_order_id` | :shop.orders | 12, 15 | 14 | `PREFIX` |" in me.blzr.gda.structure.SplitPhase.section(listOf(phase)))
    }

    @Test
    fun `a file's members a lower layer uses are a part of their own, with what they use (PY16c)`() {
        // web/format.py: price (with _symbol and its table) is used by orders/receipt.py, a layer below; page by no one.
        val layers = listOf(listOf(":shop.core"), listOf(":shop.orders"), listOf(":shop.web"))
        val split = me.blzr.gda.structure.UserSplits.find(read.bytecode, layers)["shop.web.format"]
        // The table the price reads goes with the module-level code building it: the merge and the function it calls (PY20).
        assertEquals(listOf(setOf("page"), setOf("price", "_symbol", "SYMBOLS", "CURRENCY", "_extra", "_loaded")), split?.groups?.map { g -> g - setOf("NAMES", "LABELS") })
        // A name left behind reading the part's private merge joins it; so does one the receipt reads with the price.
        assertEquals(setOf("NAMES", "LABELS"), split!!.groups[1].intersect(setOf("NAMES", "LABELS")))
        assertEquals(setOf(":shop.orders"), split?.users)
        // The same layer or one above is no reason: with web below orders, nothing splits.
        val flipped = listOf(listOf(":shop.core"), listOf(":shop.web"), listOf(":shop.orders"))
        assertTrue("shop.web.format" !in me.blzr.gda.structure.UserSplits.find(read.bytecode, flipped))
    }

    @Test
    fun `an import repeated in two functions counts each use once`() {
        val format = refs("shop.web.admin").filter { it.toClass == "shop.web.format" }
        assertEquals(mapOf("page" to 1, "price" to 1), format.associate { it.toMember to it.count })
    }

    @Test
    fun `a command line kept as data reaches what the command table's entry reaches (PY22)`() {
        // orders/jobs.py names ("report", "total"); web/commands.py's GROUPS["report"]["total"] looks up report.total.
        val job = refs("shop.orders.jobs").single { it.toClass == "shop.orders.report" }
        assertEquals("JOBS" to "total", job.fromMember to job.toMember)
        assertEquals(ReferenceKind.COMMAND, job.kind)
        // The table's own wiring (its helper) is not copied, and no entry shows as a member of its own.
        assertTrue(refs("shop.orders.jobs").none { it.toClass == "shop.web.commands" })
        assertTrue(read.bytecode.values.flatMap { it.references }.none { it.fromMember.startsWith("@") })
    }

    @Test
    fun `a function looked up by name is a reference to it (PY18)`() {
        // web/commands.py: _run(name) does getattr(report, name); the table calls _run("total").
        val byName = refs("shop.web.commands").filter { it.toClass == "shop.orders.report" && it.toMember == "total" }
        assertEquals(setOf("COMMANDS", "GROUPS"), byName.map { it.fromMember }.toSet())
    }

    @Test
    fun `a module named in a string where a file imports modules by name is a deferred reference (PY13)`() {
        // shop/plugins/__init__.py: NAMES = ["csv.export"], then importlib.import_module(f"{__name__}.{name}").
        val dynamic = refs("shop.plugins.__init__").single { it.toClass == "shop.plugins.csv.export" }
        assertEquals(ReferenceKind.DEFERRED, dynamic.kind)
        // A file without such a call names modules in strings for other reasons: none.
        assertTrue(refs("shop.web.app").none { it.kind == ReferenceKind.DEFERRED })
    }

    @Test
    fun `the dependencies going up a layer order, by kind (DM6)`() {
        val layers = listOf(listOf(":shop.core"), listOf(":shop.orders"), listOf(":shop.web"))
        val upward = me.blzr.gda.structure.Layering.find(read.bytecode, layers)
        // `ids.py` imports the order repository inside a function: the ground reaching up, deferred.
        val ground = upward.single { it.from == ":shop.core" }
        assertEquals(":shop.orders", ground.to)
        assertEquals(mapOf(ReferenceKind.DEFERRED to 1), ground.byKind)
        // The plugin is in no layer: above them all, so the web module's use of it goes up too.
        assertEquals(setOf(":shop.core" to ":shop.orders", ":shop.orders" to ":shop.web", ":shop.web" to ":shop.plugins.csv"), upward.map { it.from to it.to }.toSet())
        val section = me.blzr.gda.structure.Layering.section(upward, layers)
        assertTrue("| `:shop.web` (2) | `:shop.plugins.csv` (none) |" in section, section)
    }

    @Test
    fun `entry points and sources keyed as the history keys them`() {
        assertEquals(setOf("shop.__main__"), read.bytecode.getValue(":shop").mains)
        assertEquals("shop/core/money.py", read.bytecode.getValue(":shop.core").sources["shop.core.money"])
    }

    @Test
    fun `a test belongs to the module it is named after, its other uses hold their modules`() {
        // test_order.py tests shop.orders.order and also uses Money: Money is held where it is.
        assertEquals(setOf("shop.core.money"), read.testUses.getValue(":shop.orders").keys)
        // test_money.py uses only its own module: nothing held.
        assertFalse(":shop.core" in read.testUses)
        assertEquals(setOf(":shop.orders", ":shop.core"), read.testProjects)
    }

    @Test
    fun `configured modules override the subpackage rule, a single file as a module of its own (D151)`() {
        val configured = PythonReader.read(dir, SystemPython(), modules = mapOf("money" to listOf("shop.core.money"), "shopfront" to listOf("shop.web", "shop.__main__")))
        assertEquals(listOf(":money", ":shop", ":shop.core", ":shop.orders", ":shop.plugins.csv", ":shopfront"), configured.projects.map { it.path })
        assertEquals(setOf("shop.core.money"), configured.bytecode.getValue(":money").classes)
        assertEquals(setOf("shop.__main__", "shop.web.__init__", "shop.web.admin", "shop.web.app", "shop.web.commands", "shop.web.format"), configured.bytecode.getValue(":shopfront").classes)
        assertTrue(":money" in configured.dependsOn.getValue(":shopfront"))
    }

    private fun pythonAvailable(): Boolean = try {
        ProcessBuilder("python", "--version").redirectErrorStream(true).start().waitFor() == 0
    } catch (_: Exception) {
        false
    }
}
