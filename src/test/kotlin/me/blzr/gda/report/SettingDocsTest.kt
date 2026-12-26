package me.blzr.gda.report

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SettingDocsTest {
    private val doc = """
        | Key | Default | Meaning |
        | --- | --- | --- |
        | `closed` | none | Modules nothing moves into (D184). |
        | `consumer.<name>.services` | none | Services a consumer needs (SL1, D186; R163 amended D186). |
        | `levelBase`, `sizeBase` | 2, 1.05 | The level costs (D042). |
        | `depth` | module | No decision here. |
        | `consumer.<name> = class,…` | The classes it takes. |
        | `consumer.<name>.modules = :a,:b` | The modules it may take (D068). |
        | `vendor.class.<class> = <vendor>` | A label by name (D100). |
    """.trimIndent()

    @Test
    fun `finds each key's decisions, cost keys and named keys included`() {
        val rows = SettingDocs.rows(doc)

        assertEquals(listOf("D184"), SettingDocs.decisions("closed", rows))
        assertEquals(listOf("D186"), SettingDocs.decisions("consumer.render.services", rows))
        assertEquals(listOf("D042"), SettingDocs.decisions("cost.sizeBase", rows))
        assertEquals(emptyList<String>(), SettingDocs.decisions("depth", rows))
        assertEquals(emptyList<String>(), SettingDocs.decisions("consumer.render", rows))
        // The consumer's name is one segment: `consumer.<name>` doesn't swallow `.modules`; a class name holds dots.
        assertEquals(listOf("D068"), SettingDocs.decisions("consumer.render.modules", rows))
        assertEquals(listOf("D100"), SettingDocs.decisions("vendor.class.a.b.C", rows))
    }

    @Test
    fun `puts the decisions on a comment line before the key, so the block stays a valid properties file`() {
        val lines = SettingDocs.annotate(listOf("closed = :examples", "depth = module"), doc)

        assertEquals(listOf("# D184", "closed = :examples", "depth = module"), lines)
        assertEquals(listOf("depth = module"), SettingDocs.annotate(listOf("depth = module"), null))
    }
}
