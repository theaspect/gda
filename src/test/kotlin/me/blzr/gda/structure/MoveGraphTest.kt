package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The net moves drawn on the module graph (Q26). */
class MoveGraphTest {
    @Test
    fun `draws the touched modules by repository, their dependencies and each move`() {
        val net = listOf(Triple(":app", ":lib", listOf("a.X", "a.Y")), Triple("other:api", ":lib", listOf("o.Z")))
        val arcs = mapOf((":app" to ":lib") to 7, ("other:api" to ":lib") to 2, (":app" to ":unrelated") to 1)

        val text = MoveReport.graphSection(net, arcs, mapOf("other:api" to "other"))

        assertTrue("```mermaid" in text, text)
        assertTrue("  subgraph other_repo[\"repository other\"]" in text, text)
        assertTrue("m0 -->|7| m1" in text, text)
        assertTrue("m0 -.->|\"2 classes\"| m1" in text, text)
        assertEquals(false, ":unrelated" in text)
    }
}
