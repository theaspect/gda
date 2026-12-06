package me.blzr.gda.structure

import me.blzr.gda.optimize.Changes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The moved classes' churn in each move's section (G4). */
class ChurnTest {
    @Test
    fun `tells stable moved classes from churning ones`() {
        val changes = Changes(1, mapOf("a.B" to 3), emptySet())
        assertTrue("stable, safe to move" in MoveReport.churn(listOf("a.A"), changes).last())
        assertTrue("3 commits touched the moved classes in the history window (1 of 2 untouched)" in MoveReport.churn(listOf("a.A", "a.B"), changes).last())
        assertEquals(emptyList<String>(), MoveReport.churn(listOf("a.A"), null))
    }
}
