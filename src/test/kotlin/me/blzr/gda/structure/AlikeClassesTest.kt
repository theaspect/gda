package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

/** Three statistics classes, each its own way, sharing two fields. */
class ShopImportStats(val total: Int, val failed: Int, val skipped: Int)
class ItemImportStats(val total: Int, val failed: Int, val warnings: List<String>)
class OrderImportStats(val total: Int, val failed: Int, private val shopRepository: Any? = null, private val log: Any? = null)

/** Alike classes and role interfaces (F11, F4). */
class AlikeClassesTest {
    private fun fields(cls: Class<*>) = AlikeClasses.read(ClassNode().also {
        ClassReader(cls.getResourceAsStream("/${cls.name.replace('.', '/')}.class")!!.readBytes()).accept(it, 0)
    })!!

    @Test
    fun `reads a class's fields and supertypes`() {
        val read = fields(ItemImportStats::class.java)
        assertEquals(listOf("total" to "int", "failed" to "int", "warnings" to "List"), read.fields)
        assertEquals(emptyList<String>(), read.supertypes)
        assertEquals("Stats", AlikeClasses.suffix("ShopImportStats", 1))
        assertEquals("ImportStats", AlikeClasses.suffix("ShopImportStats", 2))
    }

    @Test
    fun `groups classes by suffix with their shared fields`() {
        val all = listOf(ShopImportStats::class.java, ItemImportStats::class.java, OrderImportStats::class.java).map(::fields)
        val group = AlikeClasses.groups(all, emptyMap()).single()
        assertEquals("ImportStats", group.suffix)
        assertEquals(listOf("failed" to "int", "total" to "int"), group.shared)
        assertEquals(emptyMap<String, Int>(), group.common)
        // A common interface declaring a getter leaves its field out.
        val params = all.map { it.copy(supertypes = listOf("x.Counted")) }
        assertEquals(emptyList<AlikeClasses.Group>(), AlikeClasses.groups(params, mapOf("x.Counted" to setOf("getTotal"))), "one shared field left")
    }

    @Test
    fun `finds an id field many classes declare, with readers needing only it`() {
        val holders = (1..5).map { AlikeClasses.Fields("x.Holder$it", emptyList(), listOf("shopId" to "String", "other$it" to "int")) }
        val references = listOf(
            Reference("x.Reader", "run", "x.Holder1", "getShopId", ReferenceKind.CALL),
            Reference("x.Reader", "run", "x.Holder2", "getShopId", ReferenceKind.CALL),
            Reference("x.Busy", "run", "x.Holder1", "getShopId", ReferenceKind.CALL),
            Reference("x.Busy", "run", "x.Holder1", "getOther1", ReferenceKind.CALL),
        )
        val role = AlikeClasses.roles(holders, emptyMap(), references).single()
        assertEquals("shopId" to "String", role.field)
        assertEquals(1, role.readers)
        val typed = holders.map { it.copy(supertypes = listOf("x.HasShopId")) }
        assertEquals(emptyList<AlikeClasses.Role>(), AlikeClasses.roles(typed, mapOf("x.HasShopId" to setOf("getShopId")), references))
        val section = AlikeClasses.section(mapOf(":app" to Bytecode(emptySet(), references, fields = holders)))
        assertTrue("| `shopId: String` | 5 | 1 |" in section, section)
    }
}
