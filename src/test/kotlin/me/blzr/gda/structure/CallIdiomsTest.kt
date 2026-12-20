package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** Call idioms (F8, F5), built by hand: the reader's filters are covered through the report. */
class CallIdiomsTest {
    private val run = listOf("org.sheet.Row#createCell", "org.sheet.Cell#setValue", "org.sheet.Cell#setStyle").joinToString(CallIdioms.SEPARATOR)

    private fun user(cls: String, calls: Int = 30) = CallIdioms.Idioms(cls, mapOf("org.sheet" to calls), mapOf(run to 4))

    @Test
    fun `names a call's library by its first three package segments`() {
        assertEquals("org.example.sheet", CallIdioms.library("org.example.sheet.usermodel.Row"))
        assertEquals("Row.createCell → Cell.setValue → Cell.setStyle", CallIdioms.shortRun(run))
    }

    @Test
    fun `counts the classes repeating a run`() {
        val idioms = CallIdioms.idioms(listOf(user("a.One"), user("a.Two"), user("a.Three")), 3) { CallIdioms.library(it) == "org.sheet" }
        assertEquals(listOf(3 to 12), idioms.map { it.classes.size to it.count })
    }

    @Test
    fun `reports a library driven by hand, with its wrapper and mirrored pair`() {
        val classes = setOf("a.ShopExportService", "a.ShopImportService", "a.SheetWriter", "a.Other")
        val references = (1..5).map { Reference("a.User$it", "run", "a.SheetWriter", "write", ReferenceKind.CALL) }
        val bytecode = mapOf(
            ":app" to Bytecode(classes, references, idioms = listOf(user("a.ShopExportService"), user("a.ShopImportService"), user("a.SheetWriter"), user("a.Other", 2))),
        )
        val section = CallIdioms.dslSection(bytecode)
        assertTrue("### `org.sheet`: 3 heavy users, 4 callers in 1 module(s), 92 calls" in section, section)
        assertTrue("Wrappers: `SheetWriter` (5 users)" in section, section)
        assertTrue("`ShopExportService`/`ShopImportService`" in section, section)
        assertTrue("Row.createCell → Cell.setValue → Cell.setStyle: 3 classes, 12 times" in section, section)
    }

    @Test
    fun `finds an export and import pair working through a wrapper`() {
        val classes = setOf("a.SheetWriter", "a.ItemExportService", "a.ItemImportService")
        val references = listOf("a.ItemExportService", "a.ItemImportService").map { Reference(it, "run", "a.SheetWriter", "write", ReferenceKind.CALL, count = 25) }
        val bytecode = mapOf(":app" to Bytecode(classes, references, idioms = listOf(user("a.SheetWriter"))))
        val engaged = CallIdioms.engaged(bytecode, bytecode.getValue(":app").idioms, "org.sheet", setOf("a.SheetWriter"))
        assertEquals(setOf("a.ItemExportService", "a.ItemImportService"), engaged)
        assertEquals(listOf("ItemExportService" to "ItemImportService"), CallIdioms.pairs(engaged))
    }

    @Test
    fun `groups export and import classes into stacks by stem`() {
        val classes = listOf("ShopExportService", "ShopImportService", "JobShopExportController", "JobShopImportController", "ExportOrdersService", "ImportOrdersService", "ItemExportService")
            .map { "a.$it" }.toSet()
        assertEquals(
            listOf(CallIdioms.Stack("Shop", setOf("Controller", "Service")), CallIdioms.Stack("Orders", setOf("Service"))),
            CallIdioms.stacks(classes),
        )
    }

    @Test
    fun `reports setup repeated by test classes`() {
        val setup = listOf("a.Uploads#upload", "a.Pipeline#run", "a.Checks#verify").joinToString(CallIdioms.SEPARATOR)
        val tests = (1..4).map { CallIdioms.Idioms("a.Spec$it", mapOf("a" to 3), mapOf(setup to 2)) }
        val section = CallIdioms.testSection(mapOf(":app" to tests), setOf("a.Uploads", "a.Pipeline", "a.Checks"))
        assertTrue("| Uploads.upload → Pipeline.run → Checks.verify | 4 | 8 | :app |" in section, section)
    }

    @Test
    fun `the rotations of one repeated sequence are one idiom (SB4)`() {
        val s = CallIdioms.SEPARATOR
        val keys = listOf("a#x${s}a#x${s}b#y", "b#y${s}a#x${s}a#x", "a#x${s}b#y${s}a#x").map(CallIdioms::rotationKey).toSet()

        assertEquals(1, keys.size)
        assertNotEquals(CallIdioms.rotationKey("a#x${s}b#y${s}c#z"), CallIdioms.rotationKey("a#x${s}c#z${s}b#y"))
    }
}
