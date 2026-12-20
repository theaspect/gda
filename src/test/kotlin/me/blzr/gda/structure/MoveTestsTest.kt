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
            "Tests (Q4): 1 own test class moves with them (`ServiceSpec`); 2 other test classes use them: :app 1, :lib 1 " +
                "(each module's tests need :core); test fixtures use them: `ServiceFake` (:lib): the fixtures' module must see :core, or the fixtures move too.",
            tests.line(listOf("a.Service", "a.Service^"), ":core"),
        )
        assertEquals(null, tests.line(listOf("a.Unused"), ":core"))
        // A spec whose call sits in its file's facade (`XSpecKt`) is still the class's own test.
        val facade = MoveTests(mapOf(":app" to listOf(
            SplitScope.TestReference("a.EngineSpec", "a.Other", "x"), SplitScope.TestReference("a.EngineSpecKt", "a.Engine", "<init>"),
        )), emptyMap())
        assertEquals("Tests (Q4): 1 own test class moves with them (`EngineSpec`).", facade.line(listOf("a.Engine"), ":core"))
        // Moving into :app, its own tests there need nothing.
        assertEquals(true, tests.line(listOf("a.Service"), ":app")!!.contains("1 other test class uses them: :lib 1 (each module's tests need :app)"))
    }

    @Test
    fun `a split part's tests are those touching its members (PY19)`() {
        val refs = mapOf(":app" to listOf(
            SplitScope.TestReference("t.PageTest", "a.Page", "draw"), SplitScope.TestReference("t.CatalogTest", "a.Page", "change"),
        ))
        val tests = MoveTests(refs, emptyMap(), splits = mapOf("a.Page" to listOf(setOf("draw"), setOf("change"))))
        assertEquals("Tests (Q4): 1 other test class uses them: :app 1 (each module's tests need :core).", tests.line(listOf("a.Page#2"), ":core"))
        // The rest keeps its own test (named after it) and no other.
        assertEquals("Tests (Q4): 1 own test class moves with them (`PageTest`).", tests.line(listOf("a.Page"), ":core"))
        // Unsplit, the file's every test.
        assertEquals(true, MoveTests(refs, emptyMap()).line(listOf("a.Page"), ":core")!!.contains("1 other test class uses them: :app 1"))
    }
}
