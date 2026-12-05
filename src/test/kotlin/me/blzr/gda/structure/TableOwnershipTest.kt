package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Tables, read from entities, repositories and queries in the sources. */
class TableOwnershipTest {
    @Test
    fun `finds each table's entity module and the modules reaching it`() {
        val files = listOf(
            "model" to "package d\n\n@MappedEntity(\"shop_order\")\ndata class Order(val id: Long)\n\n@MappedEntity\ndata class Invoice(val id: Long)\n",
            "store" to "package a\n\n@JdbcRepository\ninterface OrderRepository : CrudRepository<Order, Long> {\n" +
                "    @Query(\"SELECT * FROM shop_order o JOIN invoice i ON i.id = o.id\")\n    fun odd(): List<Order>\n}\n",
            "web" to "package b\n\ninterface InvoiceRepository : PagedCrudRepository<Invoice, Long>\n",
        )

        val tables = TableOwnership.find(files)

        assertEquals(
            listOf(
                TableOwnership.Table("invoice", "Invoice", "model", setOf("web"), setOf("store")),
                TableOwnership.Table("shop_order", "Order", "model", setOf("store"), setOf("store")),
            ),
            tables,
        )
    }
}
