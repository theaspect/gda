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
                DeclaredDependencies.Finding(":app", ":unused", "declared, unused", "api"),
                DeclaredDependencies.Finding(":app", ":core", "used, not declared", "1 references"),
            ),
            DeclaredDependencies.compare(declared, DeclaredDependencies.used(bytecode)),
        )
    }
}
