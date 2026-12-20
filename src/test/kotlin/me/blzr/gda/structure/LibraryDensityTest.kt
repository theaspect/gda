package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Library use density (Q95). */
class LibraryDensityTest {
    private fun ref(from: String, member: String, to: String, toMember: String, count: Int = 1) =
        Reference(from, member, to, toMember, ReferenceKind.CALL, count = count)

    @Test
    fun `tells a heavy library one method calls from one spread over the code`() {
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("a.Report", "a.Export"), listOf(
                ref("a.Report", "render", "poi.Sheet", "cell", 5), ref("a.Export", "write", "poi.Sheet", "row", 5),
                ref("a.Report", "hash", "big.Digest", "sha", 2),
            )),
            ":lib" to Bytecode(setOf("l.Book"), listOf(ref("l.Book", "open", "poi.Workbook", "create", 10))),
        )
        val classArtifact = mapOf("poi.Sheet" to "module:g:poi:1", "poi.Workbook" to "module:g:poi:1", "big.Digest" to "module:g:big:1")
        val uses = LibraryDensity.uses(bytecode, classArtifact, mapOf("g:poi" to 3_000_000L, "g:big" to 9_000_000L)).associateBy { it.library }

        val big = uses.getValue("g:big")
        assertEquals(1.0, big.effectiveUsers, 1e-9)
        assertEquals(setOf("Digest.sha"), big.members)
        assertTrue(big.replaceable())
        val poi = uses.getValue("g:poi")
        assertEquals(3, poi.classes)
        // 5, 5 and 10 calls over 20: 1 / (0.0625 + 0.0625 + 0.25) = 2.67 effective users.
        assertEquals(2.6667, poi.effectiveUsers, 1e-3)
        assertEquals(false, poi.replaceable())
        val section = LibraryDensity.section(uses.values.toList())
        assertTrue("| `g:big` | 9.0 | 1 class, 1 method in :app | `Digest.sha` | 2 | 9.0 | replace those members" in section, section)
        assertTrue("kept anyway: `g:poi`" in LibraryDensity.section(uses.values.toList(), keptBy = { if (it == "g:big") "g:poi" else null }))
    }

    @Test
    fun `a library only named as a type is listed apart, not weighed by calls (SB3)`() {
        val bytecode = mapOf(":app" to Bytecode(setOf("a.Report"), (1..40).map { ref("a.Report", "m$it", "ann.NotNull", "") }))
        val uses = LibraryDensity.uses(bytecode, mapOf("ann.NotNull" to "module:g:ann:1"), mapOf("g:ann" to 30_000L))

        val section = LibraryDensity.section(uses)

        assertTrue("| `g:ann` |" !in section, section)
        assertTrue("no member called: `g:ann` (1 class)." in section, section)
    }
}
