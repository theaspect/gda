package me.blzr.gda.history

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Each change metric's parser, on the git output it reads. */
class ChangeHistoryTest {
    @Test
    fun `counts the commits touching each main source file, by its path under the source root`() {
        val log = listOf(
            "@", "", "lib/src/main/kotlin/com/x/Foo.kt", "lib/src/test/kotlin/com/x/FooTest.kt",
            "@", "", "lib/src/main/kotlin/com/x/Foo.kt", "app/src/main/java/com/y/Bar.java", "README.md",
        ).joinToString("\n")

        assertEquals(mapOf("com/x/Foo.kt" to 2, "com/y/Bar.java" to 1), CommitCount.count(log))
    }

    @Test
    fun `keys a Python src layout's file by its path under src, tests and Gradle source sets aside`() {
        assertEquals("shop/core/money.py", Git.sourceKey("src/shop/core/money.py"))
        assertEquals("shop/core/money.py", Git.sourceKey("svc/src/shop/core/money.py"))
        assertEquals(null, Git.sourceKey("tests/test_money.py"))
        assertEquals("com/x/Foo.kt", Git.sourceKey("lib/src/main/kotlin/com/x/Foo.kt"))
        assertEquals(null, Git.sourceKey("lib/src/test/python/x.py"))
    }

    @Test
    fun `keys a flat layout's Python file by its path when it is under one of the project's packages (PY9)`() {
        try {
            Git.pythonPackages = setOf("shop")
            assertEquals("shop/core/money.py", Git.sourceKey("shop/core/money.py"))
            assertEquals(null, Git.sourceKey("scripts/release.py"))
            assertEquals(null, Git.sourceKey("tests/test_money.py"))
        } finally {
            Git.pythonPackages = emptySet()
        }
    }

    @Test
    fun `sums the lines added and removed in each main source file`() {
        val log = listOf(
            "10\t2\tlib/src/main/kotlin/com/x/Foo.kt",
            "1\t1\tlib/src/test/kotlin/com/x/FooTest.kt",
            "",
            "3\t0\tlib/src/main/kotlin/com/x/Foo.kt",
            "-\t-\tlib/src/main/kotlin/com/x/logo.png",
            "5\t5\tapp/src/main/java/com/y/Bar.java",
        ).joinToString("\n")

        assertEquals(mapOf("com/x/Foo.kt" to 15, "com/y/Bar.java" to 10), LineChurn.count(log))
    }

    @Test
    fun `counts each file's commits by team, matching authors by name or email`() {
        val log = listOf(
            "${TeamOwnership.COMMIT}Ann Lee\tann@example.com", "", "lib/src/main/kotlin/com/x/Foo.kt",
            "${TeamOwnership.COMMIT}Someone\tbob@example.com", "", "lib/src/main/kotlin/com/x/Foo.kt", "lib/src/main/kotlin/com/x/Bar.kt",
            "${TeamOwnership.COMMIT}Stranger\twho@example.com", "", "lib/src/main/kotlin/com/x/Foo.kt",
        ).joinToString("\n")
        val teams = mapOf("alpha" to listOf("ann lee"), "beta" to listOf("BOB@example.com"))

        assertEquals(
            mapOf("com/x/Foo.kt" to mapOf("alpha" to 1, "beta" to 1), "com/x/Bar.kt" to mapOf("beta" to 1)),
            TeamOwnership.count(log, teams),
        )
    }

    @Test
    fun `counts the commits changing each pair of files, skipping commits that touch too many`() {
        val log = listOf(
            "@", "", "a/src/main/kotlin/x/A.kt", "b/src/main/kotlin/y/B.kt", "a/src/test/kotlin/x/ATest.kt",
            "@", "", "a/src/main/kotlin/x/A.kt", "b/src/main/kotlin/y/B.kt", "c/src/main/kotlin/z/C.kt",
            "@", "", "a/src/main/kotlin/x/A.kt", "b/src/main/kotlin/y/B.kt", "c/src/main/kotlin/z/C.kt", "d/src/main/kotlin/w/D.kt",
            "@", "", "a/src/main/kotlin/x/A.kt",
        ).joinToString("\n")

        assertEquals(
            mapOf(("x/A.kt" to "y/B.kt") to 2, ("x/A.kt" to "z/C.kt") to 1, ("y/B.kt" to "z/C.kt") to 1),
            CoChange.count(log, maxFiles = 3),
        )
    }

    /** The parsers above get prepared text; this runs real git, which caught an invalid `--format` once. */
    @Test
    fun `reads gda's own history through git`() {
        val repository = java.io.File(".").absoluteFile

        val commits = CommitCount.read(repository, 3650)
        val churn = LineChurn.read(repository, 3650)

        assertEquals(true, (commits["me/blzr/gda/optimize/Layout.kt"] ?: 0) > 0)
        assertEquals(true, (churn["me/blzr/gda/optimize/Layout.kt"] ?: 0) > 0)
    }

    @Test
    fun `finds a metric by name, and none is off`() {
        assertEquals(LineChurn, ChangeMetrics.named("churn"))
        assertEquals(emptyMap<String, Int>(), ChangeMetrics.named("none").read(java.io.File("."), 30))
    }

    @Test
    fun `reads tasks and fixes from commit subjects`() {
        val log = listOf(
            "\u0001ABC-12 add export", "a/src/main/kotlin/x/A.kt", "b/src/main/kotlin/y/B.kt",
            "\u0001ABC-12 fix export of empty rows", "a/src/main/kotlin/x/A.kt",
            "\u0001Bump a library", "build.gradle.kts",
            "\u0001Revert ABC-9", "b/src/main/kotlin/y/B.kt",
        ).joinToString("\n")
        val commits = CommitMessages.parse(log)

        assertEquals(
            mapOf("ABC-12" to setOf("x/A.kt", "y/B.kt"), "ABC-9" to setOf("y/B.kt")),
            CommitMessages.tasks(commits, Regex(me.blzr.gda.cli.RunConfig.DEFAULT_TASK_PATTERN)),
        )
        assertEquals(
            mapOf("x/A.kt" to 1, "y/B.kt" to 1),
            CommitMessages.fixes(commits, Regex(me.blzr.gda.cli.RunConfig.DEFAULT_FIX_PATTERN)),
        )
    }

    @Test
    fun `counts each file's commits by author and finds modules one person knows`() {
        val log = listOf(
            "\u0001ann@x.com", "a/src/main/kotlin/x/A.kt", "b/src/main/kotlin/y/B.kt",
            "\u0001Ann@X.com", "a/src/main/kotlin/x/A.kt",
            "\u0001bob@x.com", "b/src/main/kotlin/y/B.kt",
        ).joinToString("\n")
        val byFile = Authors.count(log)

        assertEquals(mapOf("x/A.kt" to mapOf("ann@x.com" to 2), "y/B.kt" to mapOf("ann@x.com" to 1, "bob@x.com" to 1)), byFile)
        val section = Authors.section(byFile) { if (it.startsWith("x/")) ":a" else ":b" }
        assertEquals(true, "| :a | 2 | 1 | 100 % | 1 |" in section)
        assertEquals(true, "| :b | 2 | 2 | 50 % | 2 |" in section)
    }

    @Test
    fun `tells a git work tree from a copy without one (SB7)`(@TempDir copy: File) {
        assertTrue(Git.isRepository(File(".").absoluteFile))
        assertFalse(Git.isRepository(copy))
    }
}
