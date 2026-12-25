package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The survey before a first run (Q25), on a small build with a real git history. */
class SurveyTest {
    @TempDir
    lateinit var dir: File

    private fun git(vararg args: String, env: Map<String, String> = emptyMap()) {
        val process = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).apply { environment().putAll(env) }.start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
    }

    private fun write(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun commit(name: String, email: String, vararg files: Pair<String, String>) {
        files.forEach { (path, text) -> write(path, text) }
        git("add", "-A")
        val who = mapOf("GIT_AUTHOR_NAME" to name, "GIT_AUTHOR_EMAIL" to email, "GIT_COMMITTER_NAME" to name, "GIT_COMMITTER_EMAIL" to email)
        git("commit", "-q", "-m", "change", env = who)
    }

    private fun kotlin(pkg: String, cls: String) = "package $pkg\nclass $cls\n"

    @Test
    fun `reads a Groovy include continued on the next line after a comma (R155)`() {
        write("settings.gradle", "rootProject.name = 'x'\ninclude 'alpha', 'beta',\n        'gamma', 'delta'\ninclude 'omega'\n")

        assertEquals(listOf(":alpha", ":beta", ":gamma", ":delta", ":omega"), Survey.projects(dir))
    }

    @Test
    fun `proposes committers, teams, layers, vendors and generated code from sources and history`() {
        write(
            "settings.gradle.kts",
            "// the projects to include in the build\ninclude(\n  \":lib-core\",\n  \":lib-acme\",\n)\ninclude(\":app\")\n" +
                "dependencyResolutionManagement { repositories { maven { content { includeGroupByRegex(\"org\\\\.example.*\") } } } }\n",
        )
        write("lib-core/build.gradle.kts", "plugins { kotlin(\"jvm\") }\n")
        write("lib-acme/build.gradle.kts", "dependencies { implementation(project(\":lib-core\")) }\n")
        write("app/build.gradle.kts", "plugins { application }\ndependencies { implementation(project(\":lib-acme\")) }\n")
        git("init", "-q")
        repeat(5) { i ->
            commit("Ann Example", "ann@example.com", "lib-core/src/main/kotlin/com/example/core/C$i.kt" to kotlin("com.example.core", "C$i"))
            commit("Bob", "bob@example.com", "app/src/main/kotlin/com/example/app/acmeflow/A$i.kt" to kotlin("com.example.app.acmeflow", "A$i"))
        }
        // Ann under her no-reply login, and generated code in the vendor's module.
        commit("Ann Example", "123+annexample@users.noreply.github.com", "lib-core/src/main/kotlin/com/example/core/D.kt" to kotlin("com.example.core", "D"))
        commit("Ann Example", "ann@example.com", "lib-acme/src/main/kotlin/com/example/acme/openapi/Api.kt" to kotlin("com.example.acme.openapi", "Api"))
        commit("Ann Example", "ann@example.com", "lib-acme/src/main/kotlin/com/example/acme/openapi/Api.kt" to "package com.example.acme.openapi\nimport com.example.core.C0\nclass Api(val log: C0)\n")

        val result = Survey.read(dir, 3650)

        assertEquals(listOf(":lib-core", ":lib-acme", ":app"), result.projects)
        val ann = result.authors.single { it.name == "Ann Example" }
        assertEquals(setOf("ann@example.com", "123+annexample@users.noreply.github.com"), ann.emails)
        assertEquals(8, ann.commits)
        assertEquals(2, result.teams.size)
        assertEquals(mapOf(":lib-core" to 1, ":lib-acme" to 2, ":app" to 3), result.layers)
        assertEquals(setOf(":app"), result.applications)
        assertEquals("acme", result.vendors.single().word)
        assertEquals(mapOf(":app" to 5), result.vendors.single().elsewhere)
        assertEquals(mapOf(":lib-acme" to 1), result.generated)
        // The generated file edited by hand, importing the project's own package (Q24).
        val edits = result.generatedEdits.single()
        assertEquals(":lib-acme", edits.module)
        assertEquals(2, edits.handCommits)
        assertEquals(mapOf("com.example.core" to 1), edits.imports)
        assertTrue("vendor.acme = acme" in Survey.report(result, 3650))
    }
}
