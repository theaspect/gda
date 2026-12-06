package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Type aliases and value classes (F9), read from source text. */
class TypeAliasesTest {
    private val files = mapOf(
        ":lib" to listOf(
            "lib/Ids.kt" to listOf(
                "typealias ShopId = String",
                "typealias ItemId = String",
                "/* typealias Ghost = String */",
                "@JvmInline value class Price(val cents: Long)",
            ),
            "lib/Store.kt" to listOf(
                "class Store(val shopId: ShopId, val parentShopId: String) {",
                "  fun move(from: ShopId, item: ItemId, to: ShopId, note: String = listOf(1, 2).toString()): Int = 0",
                "  fun find(shopId: String, orderNo: String) = 0",
                "}",
            ),
        ),
        ":app" to listOf(
            "app/Ids.kt" to listOf("typealias ShopId = String", "typealias ItemId = UUID"),
            "app/Use.kt" to listOf("fun use(orderNo: String, shopId: String) = Unit"),
        ),
    )

    private val source = run {
        val aliases = mutableListOf<TypeAliases.Alias>()
        val declarations = mutableListOf<TypeAliases.Declaration>()
        val signatures = mutableListOf<TypeAliases.Signature>()
        for ((project, of) in files) for ((path, lines) in of) {
            val text = Regex("""(?s)/\*.*?\*/""").replace(lines.joinToString("\n"), " ")
            TypeAliases.read(project, path, text, aliases, declarations, signatures)
        }
        TypeAliases.Source(aliases, declarations, signatures)
    }

    @Test
    fun `reads aliases, value classes and declarations`() {
        assertEquals(listOf("ShopId", "ItemId", "Price", "ShopId", "ItemId"), source.aliases.map { it.name })
        assertTrue(source.aliases.single { it.name == "Price" }.valueClass)
        assertTrue(TypeAliases.Declaration(":lib", "parentShopId", "String") in source.declarations)
        assertEquals(listOf("from" to "ShopId", "item" to "ItemId", "to" to "ShopId", "note" to "String"), source.signatures.first().parameters)
    }

    @Test
    fun `finds raw declarations where an alias exists`() {
        val m = TypeAliases.migrations(source).single { it.alias.name == "ShopId" }
        // `shopId: ShopId` in the constructor; raw: `parentShopId`, `find`'s and `use`'s `shopId`.
        assertEquals(1 to 3, m.typed to m.raw)
        assertEquals(setOf(":app", ":lib"), m.rawModules)
    }

    @Test
    fun `finds new candidates, mixups and duplicates`() {
        assertEquals(emptyList<TypeAliases.Candidate>(), TypeAliases.candidates(source), "two raw orderNo are below the minimum")
        assertEquals(listOf(TypeAliases.Mixup("ItemId", "ShopId", "String", 1, "Store.move")), TypeAliases.mixups(source.copy(aliases = source.aliases.filter { it.project == ":lib" })))
        val duplicates = TypeAliases.duplicates(source)
        assertEquals(setOf("ItemId", "ShopId"), duplicates.keys)
        val section = TypeAliases.section(source)
        assertTrue("| `ShopId` | :lib (`Ids.kt`), :app (`Ids.kt`) | `String` | merge |" in section, section)
        assertTrue("`ItemId` | :lib (`Ids.kt`), :app (`Ids.kt`) | `String`, `UUID` | several concepts" in section, section)
    }

    @Test
    fun `reads another repository's aliases as duplicates`(@org.junit.jupiter.api.io.TempDir dir: java.io.File) {
        java.io.File(dir, "core/src/main/kotlin/x").apply { mkdirs() }.resolve("Ids.kt").writeText("package x\n\ntypealias ShopId = String\n")
        val others = TypeAliases.aliasesIn(dir, "other")
        assertEquals(listOf(TypeAliases.Alias("other:core", "core/src/main/kotlin/x/Ids.kt", "ShopId", "String")), others)
        assertEquals(3, TypeAliases.duplicates(source, others).getValue("ShopId").size)
    }
}
