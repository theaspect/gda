package me.blzr.gda.optimize

import me.blzr.gda.report.MoveReport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * SL5 (D196): a published library's move keeps compatibility. The application `user` needs only `lib`'s `Keep`; moving
 * `Leave` out of `lib` takes it off `user`'s classpath in a major release, but a minor release keeps `lib` depending on
 * `Leave`'s new module, so `user` still carries it.
 */
class CompatibleMovesTest {
    private fun start(compatible: Boolean) = problem(listOf("class", "module", "project")) {
        group("lib") { atoms("Keep", "Leave") }
        group("other") { atoms("Other") }
        group("user") { atoms("U") }
        edge("U", "Keep")
        edge("Other", "Leave")
    }.let { it.copy(applications = Applications(1, setOf("user"), compatible = compatible)) }

    private val cost = StructureCost(draggedWeight = 10.0)

    private val move = Relocate.atom("Leave", "other")

    @Test
    fun `a minor release keeps the moved class on the old module's users`() {
        // Without compatibility user drags Keep alone after the move: 2 → 1 class, -10.
        val major = Layout(start(compatible = false), cost)
        val majorDragged = major.breakdown().getValue("dragged")
        major.apply(move)
        assertEquals(-10.0, major.breakdown().getValue("dragged") - majorDragged)

        // With it, lib → other carries Leave and Other too: 2 → 3 classes, +10.
        val minor = Layout(start(compatible = true), cost)
        val minorDragged = minor.breakdown().getValue("dragged")
        minor.apply(move)
        assertEquals(10.0, minor.breakdown().getValue("dragged") - minorDragged)
        assertEquals(minor.total, Layout(start(compatible = true), cost).also { it.apply(move) }.total, 1e-9)
    }

    @Test
    fun `the incremental cost agrees with the cost from scratch, and an undo restores it`() {
        val layout = Layout(start(compatible = true), cost)
        val before = layout.total
        val delta = layout.delta(move)
        layout.apply(move)
        assertEquals(before + delta, layout.total, 1e-9)
        assertEquals(layout.total, layout.costFromScratch(), 1e-9)
        layout.apply(Relocate.atom("Leave", "lib"))
        assertEquals(before, layout.total, 1e-9)
    }

    @Test
    fun `the report gives the major release's gain beside the minor one's`() {
        val minor = Layout(start(compatible = true), cost)
        val startCost = minor.total
        val result = Result(startCost, minor.total + minor.delta(move), listOf(minor.apply(move)), emptyMap(), emptyList())
        val major = Layout(start(compatible = false), cost)
        val majorGain = major.total - major.total.let { major.apply(move); major.total }

        val line = MoveReport.majorReleaseLine(start(compatible = true), cost, result)!!
        // The two releases differ by Leave and Other on user's classpath: 20 at 10 a class.
        assertEquals(20.0, majorGain - (result.startCost - result.endCost), 1e-9)
        assertTrue("a gain of ${"%.1f".format(java.util.Locale.ROOT, majorGain)} against" in line, line)
        assertNull(MoveReport.majorReleaseLine(start(compatible = false), cost, result))
    }
}
