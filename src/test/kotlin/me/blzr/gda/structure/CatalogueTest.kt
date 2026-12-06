package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

class Street(val name: String)
class Address(val street: Street)
class Customer(val address: Address)

/** Walks a chain of getters, and holds a body its sibling copies. */
abstract class Report {
    abstract fun title(): String
}

class ShopReport : Report() {
    override fun title() = "shop"
    fun streetOf(c: Customer) = c.address.street.name
    fun total(values: List<Int>): Int {
        var sum = 0
        for (v in values) if (v > 0) sum += v * 2 else sum -= v
        return sum + values.size
    }
}

class ItemReport : Report() {
    override fun title() = "item"
    fun total(values: List<Int>): Int {
        var sum = 0
        for (v in values) if (v > 0) sum += v * 2 else sum -= v
        return sum + values.size
    }
}

/** The rest of the catalogue (F6). */
class CatalogueTest {
    private fun read(cls: Class<*>) = Catalogue.read(ClassNode().also {
        ClassReader(cls.getResourceAsStream("/${cls.name.replace('.', '/')}.class")!!.readBytes()).accept(it, 0)
    })!!

    @Test
    fun `reads a getter chain`() {
        assertEquals(mapOf("Customer.getAddress > Address.getStreet > Street.getName" to 1), read(ShopReport::class.java).chains)
    }

    @Test
    fun `finds the same body in two classes sharing a supertype`() {
        val shop = ShopReport::class.java.name
        val item = ItemReport::class.java.name
        val report = Report::class.java.name
        val bytecode = mapOf(
            ":app" to Bytecode(
                setOf(shop, item, report),
                listOf(Reference(shop, "", report, "", ReferenceKind.INHERIT), Reference(item, "", report, "", ReferenceKind.INHERIT)),
                shapes = mapOf(report to setOf("abstract")),
                catalogue = listOf(read(ShopReport::class.java), read(ItemReport::class.java)),
            ),
        )
        val duplicate = Catalogue.duplicates(bytecode).single()
        assertEquals("total" to report, duplicate.member to duplicate.common)
        assertEquals(emptyList<Catalogue.Single>(), Catalogue.singles(bytecode), "two implementations")
        val section = Catalogue.section(bytecode)
        assertTrue("| `total` | `ItemReport`, `ShopReport` | `Report` |" in section, section)
    }

    @Test
    fun `finds parameters met together and single implementations`() {
        val parameters = (1..4).associate { "x.Service$it#${if (it % 2 == 0) "run" else "load"}(I)V" to listOf("shopId:java.lang.String", "from:java.time.LocalDate", "to:java.time.LocalDate", "n$it:int") }
        val clumps = Catalogue.clumps(mapOf(":app" to Bytecode(emptySet(), emptyList(), parameters = parameters)))
        assertEquals(listOf("from: LocalDate", "shopId: String", "to: LocalDate"), clumps.single().parameters)
        val overrides = parameters.mapKeys { it.key.replace("load", "run") }
        assertEquals(emptyList<Catalogue.Clump>(), Catalogue.clumps(mapOf(":app" to Bytecode(emptySet(), emptyList(), parameters = overrides))), "one method's overrides")
        val single = mapOf(":app" to Bytecode(setOf("x.Api", "x.Impl"), listOf(Reference("x.Impl", "", "x.Api", "", ReferenceKind.INHERIT)), shapes = mapOf("x.Api" to setOf("interface"))))
        assertEquals(listOf(Catalogue.Single("x.Api", "x.Impl", 0)), Catalogue.singles(single))
    }
}
