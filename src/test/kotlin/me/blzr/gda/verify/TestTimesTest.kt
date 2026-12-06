package me.blzr.gda.verify

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Test times per module from JUnit reports (Q55). */
class TestTimesTest {
    @TempDir
    lateinit var dir: File

    private fun report(module: String, name: String, tests: Int, failures: Int, time: String) {
        val results = File(dir, "${module}build/test-results/test").apply { mkdirs() }
        File(results, "TEST-$name.xml").writeText(
            """<?xml version="1.0" encoding="UTF-8"?>
            |<testsuite name="$name" tests="$tests" skipped="0" failures="$failures" errors="0" timestamp="2026-12-06T00:00:00" hostname="h" time="$time">
            |  <properties/>
            |</testsuite>
            |""".trimMargin(),
        )
    }

    @Test
    fun `sums each module's suites, the root and nested modules by their paths`() {
        report("lib/", "a.LibTest", 3, 0, "1.5")
        report("lib/", "a.OtherTest", 2, 1, "0.5")
        report("app/web/", "w.WebSpec", 4, 0, "10.25")
        report("", "r.RootTest", 1, 0, "0.1")
        File(dir, "lib/src/test/resources/build/test-results/test").mkdirs()

        val modules = TestTimes.read(dir)

        assertEquals(setOf(":", ":app:web", ":lib"), modules.keys)
        assertEquals(TestTimes.Module(2, 5, 1, 0, 2.0), modules[":lib"])
        assertEquals(10.25, modules.getValue(":app:web").seconds)
        val values = TestTimes.values(modules)
        assertEquals(10.0, values["total.tests"])
        assertEquals(1.0, values["total.failed"])
    }

    @Test
    fun `writes a properties file that reads back, module paths and all`() {
        val values = mapOf(":app:web.tests" to 4.0, "total.seconds" to 1.5)
        val properties = java.util.Properties().apply { load(java.io.StringReader(TestTimes.propertiesText(values))) }

        assertEquals("4.0", properties.getProperty(":app:web.tests"))
        assertEquals("1.5", properties.getProperty("total.seconds"))
    }

    @Test
    fun `compares with a baseline, module by module`() {
        val table = TestTimes.table(mapOf(":lib.tests" to 5.0, ":lib.failed" to 0.0, ":lib.seconds" to 2.0), mapOf(":lib.tests" to 6.0, ":lib.failed" to 0.0, ":lib.seconds" to 2.5))

        assertTrue("| :lib | 5 → 6 | 0 → 0 | 2 → 2.5 |" in table, table)
    }
}
