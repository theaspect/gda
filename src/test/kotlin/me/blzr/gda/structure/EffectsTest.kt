package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Read and write effects on tables (ED1). */
class EffectsTest {
    private val files = listOf(
        ":model" to "package d\n\n@MappedEntity(\"shop_order\")\ndata class Order(val id: Long)\n",
        ":model" to "package d\n\n@JdbcRepository\ninterface OrderRepository : CrudRepository<Order, Long> {\n" +
            "    @Query(\"UPDATE shop_order SET paid = true WHERE id = :id\")\n    fun markPaid(id: Long)\n\n" +
            "    @Query(\"SELECT * FROM shop_order WHERE paid\")\n    @Join(\"lines\")\n    fun paidOnes(): List<Order>\n}\n",
    )

    private fun call(from: String, member: String) = Reference(from, "run", "d.OrderRepository", member, ReferenceKind.CALL)

    private val bytecode = mapOf(
        ":model" to Bytecode(setOf("d.Order", "d.OrderRepository"), emptyList()),
        // Checkout reads and writes: a writer. Payments writes through an UPDATE query, Stats only counts.
        ":web" to Bytecode(setOf("a.Checkout"), listOf(call("a.Checkout", "findById"), call("a.Checkout", "save"))),
        ":store" to Bytecode(setOf("c.Payments"), listOf(call("c.Payments", "markPaid"), call("c.Payments", "paidOnes"))),
        ":report" to Bytecode(setOf("b.Stats"), listOf(call("b.Stats", "count"), call("b.Stats", "toString"))),
    )

    @Test
    fun `tells the modules writing a table from those only reading it, by method name and SQL verb`() {
        val tables = TableOwnership.find(files)

        val effects = Effects.byTable(Effects.find(bytecode, files, tables), tables).single()

        assertEquals("shop_order", effects.table)
        assertEquals(":model", effects.home)
        assertEquals(mapOf(":web" to setOf("a.Checkout"), ":store" to setOf("c.Payments")), effects.writers)
        assertEquals(mapOf(":report" to setOf("b.Stats")), effects.readers)
        // One crossing read, two crossing writes.
        assertEquals(5, effects.score)
        assertEquals(listOf(":store", ":web"), effects.foreignWriters.sorted())
        assertTrue("| shop_order | :model |" in Effects.section(listOf(effects)))
    }

    @Test
    fun `leaves out another repository's calls, its database being its own whatever its tables are called (D179)`() {
        val tables = TableOwnership.find(files)
        // The sibling repository's job calls a repository of the same name: its copy, on its own database.
        val withSibling = bytecode + ("sibling::jobs" to Bytecode(setOf("e.Worker", "d.OrderRepository"), listOf(call("e.Worker", "save"))))

        val effects = Effects.byTable(Effects.find(withSibling, files, tables, others = setOf("sibling::jobs")), tables).single()

        assertEquals(setOf(":web", ":store"), effects.writers.keys)
    }

    @Test
    fun `names a method's effect by Micronaut and Spring Data's conventions, or none`() {
        assertEquals(true, Effects.writes("saveAll"))
        assertEquals(true, Effects.writes("deleteByOwner"))
        assertEquals(false, Effects.writes("findByOwner"))
        assertEquals(false, Effects.writes("existsById"))
        assertEquals(null, Effects.writes("toString"))
        assertEquals(
            mapOf(("OrderRepository" to "markPaid") to true, ("OrderRepository" to "paidOnes") to false),
            Effects.queryMethods(files),
        )
    }
}
