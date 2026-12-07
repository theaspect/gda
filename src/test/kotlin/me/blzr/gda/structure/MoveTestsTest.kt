package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The tests a move carries or leaves (Q4). */
class MoveTestsTest {
    @Test
    fun `tells own tests, other tests per module and fixtures apart`() {
        val refs = mapOf(
            ":app" to listOf(
                SplitScope.TestReference("a.ServiceSpec", "a.Service", "run"),
                SplitScope.TestReference("a.OtherSpec", "a.Service", "run"),
                SplitScope.TestReference("a.OtherSpec", "a.Other", "go", 5),
            ),
            ":lib" to listOf(
                SplitScope.TestReference("l.ServiceFake", "a.Service", "<init>"),
                SplitScope.TestReference("l.UsesSpec", "a.Service", "run"),
            ),
        )
        val tests = MoveTests(refs, mapOf(":lib" to setOf("l.ServiceFake")))
        assertEquals(
            "Tests (Q4): 1 own test class move with them (`ServiceSpec`); 2 other test classes use them: :app 1, :lib 1 " +
                "(each module's tests need :core); test fixtures use them: `ServiceFake` (:lib): the fixtures' module must see :core, or the fixtures move too.",
            tests.line(listOf("a.Service", "a.Service^"), ":core"),
        )
        assertEquals(null, tests.line(listOf("a.Unused"), ":core"))
    }
}
