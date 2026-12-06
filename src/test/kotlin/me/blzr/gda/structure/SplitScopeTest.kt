package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What splitting a class makes change (D102). */
class SplitScopeTest {
    @Test
    fun `finds a test's own class by name, else by the class most of its references go to`() {
        assertEquals("a.Pipeline", SplitScope.ownClass("a.PipelineExportSpec", mapOf("a.Pipeline" to 1, "a.Pipe" to 9)))
        // A spec named after a group of methods: its class is the one it mostly calls.
        assertEquals("a.OrderDesk", SplitScope.ownClass("a.OrderRefundSpec", mapOf("a.OrderDesk" to 6, "a.Clock" to 2)))
        assertEquals(null, SplitScope.ownClass("a.OrderFlowSpec", mapOf("a.OrderDesk" to 3, "a.Store" to 3, "a.Clock" to 3)))
        assertEquals(null, SplitScope.ownClass("a.Helper", mapOf("a.OrderDesk" to 6)))
    }

    @Test
    fun `counts the callers of the leaving methods and the tests touching them`() {
        fun ref(from: String, to: String, member: String) = Reference(from, "run", to, member, ReferenceKind.CALL)
        val code = mapOf(":p" to Bytecode(setOf("a.Big", "a.X", "a.Y"), listOf(ref("a.X", "a.Big", "m1"), ref("a.Y", "a.Big", "m3"), ref("a.X", "a.Big", "m4"))))
        val tests = listOf(
            SplitScope.TestReference("a.BigSpec", "a.Big", "m1"),
            SplitScope.TestReference("a.BigSpec", "a.Big", "m3"),
            SplitScope.TestReference("a.BigReportSpec", "a.Big", "m4"),
            SplitScope.TestReference("a.OtherSpec", "a.Big", "m2"),
        )

        val scope = SplitScope.of("a.Big", listOf(setOf("m1", "m2"), setOf("m3", "m4")), code, tests)

        assertEquals(SplitScope.Scope(callers = 2, testsToChange = 2, testsToSplit = 1), scope)
        assertEquals(4, scope.total)
    }
}
