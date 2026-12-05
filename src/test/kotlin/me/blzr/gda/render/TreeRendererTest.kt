package me.blzr.gda.render

import me.blzr.gda.model.Component
import me.blzr.gda.model.ConfigurationGraph
import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TreeRendererTest {
    @Test
    fun `merges configurations and tags each edge with the ones that hold it`() {
        val project = project(
            ":app",
            graph("compileClasspath", direct = listOf(a), edges = mapOf(a to listOf(b))),
            graph("runtimeClasspath", direct = listOf(a, lib), edges = mapOf(a to listOf(b), lib to listOf(c))),
        )

        assertRendered(
            """
            :app
            +--- g:a:1  [compile, runtime]
            |    \--- g:b:1  [compile, runtime]
            \--- project :lib  [runtime]
                 \--- g:c:1  [runtime]
            """,
            project,
        )
    }

    @Test
    fun `prints a repeated subtree once and marks the repeat`() {
        val project = project(
            ":app",
            graph("runtimeClasspath", direct = listOf(a, b), edges = mapOf(a to listOf(b), b to listOf(c))),
        )

        assertRendered(
            """
            :app
            +--- g:a:1  [runtime]
            |    \--- g:b:1  [runtime]
            |         \--- g:c:1  [runtime]
            \--- g:b:1 (*)  [runtime]
            """,
            project,
        )
    }

    @Test
    fun `marks a cycle instead of following it`() {
        val project = project(
            ":app",
            graph("runtimeClasspath", direct = listOf(a), edges = mapOf(a to listOf(b), b to listOf(a))),
        )

        assertRendered(
            """
            :app
            \--- g:a:1  [runtime]
                 \--- g:b:1  [runtime]
                      \--- g:a:1 (cycle)  [runtime]
            """,
            project,
        )
    }

    @Test
    fun `marks a dependency back on the project itself as a cycle`() {
        val project = project(
            ":lib",
            graph("testRuntimeClasspath", direct = listOf(a), edges = mapOf(a to listOf(lib))),
        )

        assertRendered(
            """
            :lib
            \--- g:a:1  [testRuntime]
                 \--- project :lib (cycle)  [testRuntime]
            """,
            project,
        )
    }

    @Test
    fun `says so when a project has no dependencies`() {
        assertRendered(
            """
            :
            (no dependencies)
            """,
            project(":"),
        )
    }

    @Test
    fun `shortens classpath configuration names only`() {
        assertEquals("compile", shortName("compileClasspath"))
        assertEquals("testRuntime", shortName("testRuntimeClasspath"))
        assertEquals("annotationProcessor", shortName("annotationProcessor"))
    }

    private fun assertRendered(expected: String, project: ProjectInfo) {
        assertEquals(expected.trimIndent() + "\n", TreeRenderer().render(project))
    }

    private companion object {
        val a = Component.External("g", "a", "1")
        val b = Component.External("g", "b", "1")
        val c = Component.External("g", "c", "1")
        val lib = Component.Project(":lib")

        fun project(path: String, vararg graphs: ConfigurationGraph) = ProjectInfo(path, graphs.toList(), emptyMap())

        fun graph(name: String, direct: List<Component>, edges: Map<Component, List<Component>>) =
            ConfigurationGraph(name, direct, edges)
    }
}
