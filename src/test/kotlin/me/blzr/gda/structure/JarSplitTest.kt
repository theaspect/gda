package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Splitting a library jar (D119), on a miniature client jar built from the fixture classes. */
class JarSplitTest {
    private val root = "me/blzr/gda/jarfixture"
    private val names = listOf("ShopClient") + listOf(
        "ItemTag", "ItemSpec", "Money", "CreateItemRequest", "CreateItemResponse", "ListItemsRequest", "ListItemsResponse",
        "OrderNote", "CreateOrderRequest", "CreateOrderResponse",
    ).map { "model/$it" }

    private fun jar(dir: File): File = File(dir, "shop.jar").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for (n in names) {
                zip.putNextEntry(ZipEntry("$root/$n.class"))
                zip.write(javaClass.getResourceAsStream("/$root/$n.class")!!.readBytes())
                zip.closeEntry()
            }
        }
    }

    @Test
    fun `names resources and families`() {
        assertEquals("TrainingJob", JarSplit.resource("ListTrainingJobs"))
        assertEquals("Model", JarSplit.resource("DescribeModel"))
        assertEquals("Training", JarSplit.family("TrainingJob"))
    }

    @Test
    fun `splits a family's exclusive classes from the shared core`(@TempDir dir: File) {
        val read = JarSplit.read(jar(dir))
        assertEquals(setOf("CreateItem", "ListItems", "CreateOrder"), JarSplit.operations(read))
        val split = JarSplit.split(read, root)
        assertEquals(setOf("$root/ShopClient"), split.client)
        val item = split.families.single { it.name == "Item" }
        assertTrue("$root/model/ItemTag" in item.exclusive, "${item.exclusive}")
        assertTrue("$root/model/Money" in split.core, "both families reach it: shared")
        val report = JarSplit.report(split, "shop.jar", setOf("CreateOrder"))
        assertTrue("Operations used: `CreateOrder`." in report, report)
        assertTrue("The core and the families used (Order)" in report, report)
        JarSplit.writeLists(split, File(dir, "lists"))
        assertTrue("$root/model/ItemTag.class" in File(dir, "lists/family-item.txt").readLines())
        assertTrue(File(dir, "lists/families.tsv").readLines().any { it.startsWith("item\tCreateItem,ListItems") })
    }
}
