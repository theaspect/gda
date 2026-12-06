package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Vendor labels from class and module names. */
class VendorsTest {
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
}
