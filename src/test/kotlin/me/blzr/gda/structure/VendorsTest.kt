package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Vendor labels from class and module names. */
class VendorsTest {
    @Test
    fun `corrects names by what the classes refer to`() {
        val vendors = Vendors(mapOf("acme" to listOf("acme"), "zeta" to listOf("zeta")), allowed = setOf("acme" to "zeta"))
        val byName = mapOf(
            "a.AcmeA" to setOf("acme"), "a.AcmeB" to setOf("acme"), "a.AcmeC" to setOf("acme"),
            "z.ZetaA" to setOf("zeta"), "z.ZetaB" to setOf("zeta"), "z.ZetaBridge" to setOf("zeta"),
        )
        val references = mapOf(
            // Neutral name, three of acme's classes and one core class: acme's.
            "c.Structures" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC", "c.Util"),
            // Neutral name, three of acme's among ten others: still the core's.
            "c.Hub" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC") + (1..10).map { "c.U$it" },
            // Two vendors: the core's, stays.
            "c.Both" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC", "z.ZetaA"),
            // Named after zeta, working on two of acme's classes zeta may not use: a bridge, the core's.
            "z.ZetaBridge" to setOf("a.AcmeA", "a.AcmeB", "z.ZetaA"),
            // Named after acme, using zeta's (allowed): stays acme's.
            "a.AcmeC" to setOf("z.ZetaA", "z.ZetaB"),
            // Overridden: left alone.
            "c.Fixed" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC"),
        )
        val changed = vendors.fromContent(byName, references, overridden = { it == "c.Fixed" })
        assertEquals(mapOf("c.Structures" to setOf("acme"), "z.ZetaBridge" to emptySet<String>()), changed)
    }

    @Test
    fun `keeps a registry's members, a base's factory and a small leak as named`() {
        val vendors = Vendors(mapOf("acme" to listOf("acme"), "zeta" to listOf("zeta")))
        val byName = mapOf("a.AcmeA" to setOf("acme"), "a.AcmeB" to setOf("acme"), "a.AcmeC" to setOf("acme"), "a.AcmeUtils" to setOf("acme"),
            "z.ZetaA" to setOf("zeta"), "z.ZetaB" to setOf("zeta"), "c.FirstCfg" to emptySet(), "c.Base" to emptySet())
        val references = mapOf(
            // A customer configuration: a core base three classes extend; its acme references don't make it acme's.
            "c.FirstCfg" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC", "c.Base"),
            // A base whose factory builds its three acme subclasses: they don't count.
            "c.Factory" to setOf("a.AcmeA", "a.AcmeB", "a.AcmeC"),
            // An acme utility touching two zeta fields among many of its own: a leak, still acme's.
            "a.AcmeUtils" to setOf("z.ZetaA", "z.ZetaB", "a.AcmeA", "a.AcmeB", "a.AcmeC") + (1..4).map { "a.AcmeX$it" },
        )
        val supertypes = mapOf("c.FirstCfg" to setOf("c.Base"), "c.SecondCfg" to setOf("c.Base"), "c.ThirdCfg" to setOf("c.Base"),
            "a.AcmeA" to setOf("c.Factory"), "a.AcmeB" to setOf("c.Factory"), "a.AcmeC" to setOf("c.Factory"))
        val byNameAll = byName + (1..4).associate { "a.AcmeX$it" to setOf("acme") }
        assertEquals(emptyMap<String, Set<String>>(), vendors.fromContent(byNameAll, references, overridden = { false }, supertypes = supertypes))
    }

    private val vendors = Vendors(sortedMapOf("acme" to listOf("acme")), mapOf("x.acmeactivity.Bridge" to emptySet()))

    @Test
    fun `labels a class by its package, a package named after the vendor, its name, or its name's start`() {
        assertEquals(setOf("acme"), vendors.ofClass("x.acme.Info"))
        assertEquals(setOf("acme"), vendors.ofClass("x.acmeactivity.Ledger"))
        assertEquals(setOf("acme"), vendors.ofClass("x.core.AcmeClient"))
        assertEquals(setOf("acme"), vendors.ofClass("x.core.AcmeclientFactory"))
        assertEquals(emptySet<String>(), vendors.ofClass("x.core.Info"))
        // An override wins.
        assertEquals(emptySet<String>(), vendors.ofClass("x.acmeactivity.Bridge"))
    }

    @Test
    fun `labels a Python module by a segment of its dotted path`() {
        val vendors = Vendors(mapOf("acme" to listOf("acme")))
        assertEquals(setOf("acme"), vendors.ofModule(":shop.plugins.acme"))
        assertEquals(emptySet<String>(), vendors.ofModule(":shop.core"))
    }
}
