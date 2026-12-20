package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Configuration keys (S2). */
class ConfigKeysTest {
    private val yaml = listOf(
        "shop:", "  bucket: files", "  retries: 3", "  old-flag: true", "  mailer: m.local", "micronaut:", "  server:", "    port: 8080",
        "pricing:", "  tax:", "    rate: 0.2",
    ).joinToString("\n")
    private val code = mapOf(
        ":app:a/Store.kt" to listOf(
            "class Store(@Value(\"\${shop.bucket}\") val bucket: String, @Property(name = \"shop.retries\") val retries: Int)",
            "@ConfigurationProperties(\"pricing\") class Pricing",
            // As Kotlin sources write it: a backslash before the dollar.
            "@Client(\"http://\\" + "\${shop.mailer}/x\") interface Mailer",
            "class Mail(@Value(\"\${mail.host}\") val host: String, @Value(\"\${mail.port:25}\") val port: Int)",
            "class Jobs(@Property(name = \"mail.ttl\") private val ttl: java.time.Duration?, x: Int)",
        ).joinToString("\n"),
    )

    @Test
    fun `finds unread settings in the code's namespaces and keys read with no definition`() {
        val defined = ConfigKeys.defined(":app:application.yml", yaml)
        assertTrue(ConfigKeys.Defined("micronaut.server.port", ":app:application.yml") in defined)
        val result = ConfigKeys.compare(ConfigKeys.reads(code), defined)
        assertEquals(listOf("shop.old-flag"), result.unread.map { it.key }, "framework keys and prefixed ones aside")
        assertEquals(listOf("mail.host"), result.undefined.map { it.key }, "a key with a default aside")
        assertTrue("| `shop.old-flag` | :app:application.yml |" in ConfigKeys.section(result))
    }

    @Test
    fun `an example in a comment is no read, an address in a string is (SB2)`() {
        val source = listOf(
            "/** Reads settings (`@Property(name = \"a.b\")`). */",
            "// @Value(\"\${c.d}\")",
            "class Mailer(@Value(\"http://\${mail.host}/x\") val url: String) // a trailing @Property(name = \"e.f\")",
            "val quote = '\"'; val s = \"it's // not a comment\"",
        ).joinToString("\n")

        val keys = ConfigKeys.reads(mapOf(":app:a/Mailer.kt" to source)).map { it.key }

        assertEquals(listOf("mail.host"), keys.distinct())
    }
}
