package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Declared project dependencies, from the build files, against the ones the main bytecode uses. */
class DeclaredDependenciesTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `reads declarations from Kotlin and Groovy build files and compares them with uses`() {
        File(dir, "app").mkdirs()
        File(dir, "app/build.gradle.kts").writeText(
            "dependencies {\n    implementation(project(\":lib\"))\n    api(project(\":unused\"))\n" +
                "    runtimeOnly(project(\":plugin\"))\n    testImplementation(project(\":testing\"))\n}\n",
        )
        File(dir, "lib").mkdirs()
        File(dir, "lib/build.gradle").writeText("dependencies {\n    api project(':core')\n}\n")
        val declared = DeclaredDependencies.declared(dir, listOf(":app", ":lib"))

        assertEquals(
            mapOf(":app" to mapOf(":lib" to setOf("implementation"), ":unused" to setOf("api"), ":plugin" to setOf("runtimeOnly")),
                ":lib" to mapOf(":core" to setOf("api"))),
            declared,
        )
        // app uses lib and, through lib's api, core; lib uses core.
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("a.App"), listOf(
                Reference("a.App", "run", "l.Lib", "go", ReferenceKind.CALL), Reference("a.App", "run", "c.Core", "x", ReferenceKind.CALL))),
            ":lib" to Bytecode(setOf("l.Lib"), listOf(Reference("l.Lib", "go", "c.Core", "x", ReferenceKind.CALL))),
            ":core" to Bytecode(setOf("c.Core"), emptyList()),
        )

        assertEquals(
            listOf(
                DeclaredDependencies.Finding(":app", ":unused", "declared, unused", "api; no import: delete the declaration"),
                DeclaredDependencies.Finding(":app", ":core", "used, not declared", "1 references"),
            ),
            DeclaredDependencies.compare(declared, DeclaredDependencies.used(bytecode)),
        )
        // On the runtime classpath though no class uses them (Q86): the unused api and the runtimeOnly plugin.
        assertEquals(setOf(":app" to ":unused", ":app" to ":plugin"), DeclaredDependencies.stale(declared, DeclaredDependencies.used(bytecode)))
    }

    @Test
    fun `tells a declaration used through its api exports from a stale one`() {
        // :app declares :api and :dead and uses neither; :api exports :facade, which exports :client, the one :app uses.
        val declared = mapOf(
            ":app" to mapOf(":api" to setOf("implementation"), ":dead" to setOf("implementation")),
            ":api" to mapOf(":facade" to setOf("api"), ":other" to setOf("implementation")),
            ":facade" to mapOf(":client" to setOf("api")),
        )
        val used = mapOf(":app" to mapOf(":client" to 3), ":api" to mapOf(":facade" to 1, ":other" to 1), ":facade" to mapOf(":client" to 1))
        assertEquals(mapOf((":app" to ":api") to setOf(":facade", ":client")), DeclaredDependencies.reexported(declared, used))
        assertEquals(setOf(":app" to ":api", ":app" to ":dead"), DeclaredDependencies.stale(declared, used), "stale() alone doesn't tell")
    }

    @Test
    fun `tells an unused import, and an inlined constant, apart from no import`() {
        // :app declares :lib and :consts; its bytecode uses neither, but a source file imports from both.
        File(dir, "app/src/main/kotlin/a").mkdirs()
        File(dir, "app/src/main/kotlin/a/App.kt").writeText(
            listOf("package a", "", "import l.Lib", "import k.Limits.MAX as Top", "import l.more.*", "", "class App").joinToString("\n"),
        )
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("a.App"), emptyList()),
            ":lib" to Bytecode(setOf("l.Lib", "l.more.Other"), emptyList()),
            ":consts" to Bytecode(setOf("k.Limits"), emptyList(), constantHolders = setOf("k.Limits")),
        )
        val imports = DeclaredDependencies.imports(dir, bytecode, listOf(":app"))

        assertEquals(listOf("l.Lib" to false, "k.Limits" to false, "l.more.Other" to false), imports.map { it.imported to it.used })
        val findings = DeclaredDependencies.compare(mapOf(":app" to mapOf(":lib" to setOf("implementation"), ":consts" to setOf("implementation"))), emptyMap(), imports)
        assertEquals(
            listOf(
                "implementation; imports inlined constants (Limits): needed to compile",
                "implementation; 2 unused import(s) in App.kt: remove them, then the declaration",
            ),
            findings.map { it.detail },
        )
    }
}
