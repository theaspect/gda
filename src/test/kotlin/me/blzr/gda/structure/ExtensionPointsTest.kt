package me.blzr.gda.structure

import me.blzr.gda.optimize.Labels
import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Toward a vendor-neutral core (Q34). */
class ExtensionPointsTest {
    @Test
    fun `finds core classes that know two vendors or more`() {
        val p = problem {
            group("core") { group("pc") { atoms("Export", "Plain") } }
            group("acme") { group("pa") { atoms("AcmeField") } }
            group("zeta") { group("pz") { atoms("ZetaField") } }
            edge("Export", "AcmeField", weight = 3)
            edge("Export", "ZetaField")
            edge("Plain", "AcmeField")
        }.copy(labels = Labels(2, atomLabels = mapOf("AcmeField" to setOf("acme"), "ZetaField" to setOf("zeta")), groupLabels = emptyMap()))

        assertEquals(
            listOf(ExtensionPoints.Switch("Export", "core", mapOf("acme" to 3, "zeta" to 1))),
            ExtensionPoints.switches(p) { "core" },
        )
    }

    @Test
    fun `finds core contracts whose vendor implementations stub methods`() {
        val sources = mapOf(
            "a.AcmeExporter" to "class AcmeExporter : Exporter {\n    override fun export() = run {}\n    override fun report(): String = TODO()\n}\n",
            "z.ZetaExporter" to "class ZetaExporter : Exporter {\n    override fun export() {}\n    override fun report(): String {\n        throw UnsupportedOperationException()\n    }\n}\n",
            "c.CoreExporter" to "class CoreExporter : Exporter { override fun report(): String = TODO() }",
        )
        val wide = ExtensionPoints.wide(
            mapOf("c.Exporter" to setOf("a.AcmeExporter", "z.ZetaExporter", "c.CoreExporter")),
            { cls -> when { cls.startsWith("a.") -> setOf("acme"); cls.startsWith("z.") -> setOf("zeta"); else -> emptySet() } },
            sources::get,
        )

        assertEquals(listOf(ExtensionPoints.Wide("c.Exporter", mapOf("a.AcmeExporter" to listOf("report"), "z.ZetaExporter" to listOf("report")))), wide)
    }
}
