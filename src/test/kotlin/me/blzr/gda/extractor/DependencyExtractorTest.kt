package me.blzr.gda.extractor

import me.blzr.gda.model.BuildModel
import me.blzr.gda.model.Component
import me.blzr.gda.model.ConfigurationGraph
import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.util.concurrent.TimeUnit

/** Runs [DependencyExtractor] against the `dep-tree` fixture; its layout is described in its settings.gradle.kts. */
@Timeout(value = 3, unit = TimeUnit.MINUTES)
class DependencyExtractorTest {
    @Test
    fun `takes the root name from Gradle and finds every project`() {
        assertEquals("dep-tree", build.rootName)
        assertEquals(listOf(":", ":app", ":lib"), build.projects.map { it.path })
    }

    @Test
    fun `resolves every configuration without failures`() {
        assertEquals(emptyList<ProjectInfo>(), build.projects.filter { it.failures.isNotEmpty() })
    }

    @Test
    fun `lists declared dependencies as direct`() {
        assertEquals(listOf(alpha, lib), graph(":app", "runtimeClasspath").direct)
    }

    @Test
    fun `follows transitive dependencies to full depth`() {
        val graph = graph(":app", "runtimeClasspath")

        assertEquals(listOf(beta), graph.edges[alpha])
        assertEquals(listOf(gamma), graph.edges[beta])
        assertEquals(emptyList<Component>(), graph.edges[gamma])
    }

    @Test
    fun `keeps edges through project dependencies`() {
        assertEquals(listOf(gamma), graph(":app", "runtimeClasspath").edges[lib])
    }

    @Test
    fun `records a component reached by two paths once`() {
        assertEquals(setOf(alpha, beta, gamma, lib), graph(":app", "runtimeClasspath").all)
    }

    @Test
    fun `extracts only the requested configurations`() {
        val filtered = DependencyExtractor().extract(fixtureDir, listOf("compileClasspath"))

        val names = filtered.projects.flatMap { project -> project.configurations.map { it.name } }.toSet()
        assertEquals(setOf("compileClasspath"), names)
    }

    @Test
    fun `reads a Groovy DSL build script`() {
        // :lib's build script is build.gradle; :app's is build.gradle.kts.
        val graph = graph(":lib", "runtimeClasspath")

        assertEquals(listOf(gamma), graph.direct)
        assertEquals(setOf(gamma), graph.all)
    }

    @Test
    fun `returns no graphs for a configuration name the build doesn't have`() {
        val filtered = DependencyExtractor().extract(fixtureDir, listOf("noSuchConfiguration"))

        assertEquals(listOf(":", ":app", ":lib"), filtered.projects.map { it.path })
        assertEquals(emptyList<ProjectInfo>(), filtered.projects.filter { it.configurations.isNotEmpty() })
        assertEquals(emptyList<ProjectInfo>(), filtered.projects.filter { it.failures.isNotEmpty() })
    }

    @Test
    fun `rejects an invalid configuration name before running Gradle`() {
        assertThrows<IllegalArgumentException> {
            DependencyExtractor().extract(fixtureDir, listOf("compile Classpath"))
        }
    }

    private fun graph(projectPath: String, configuration: String): ConfigurationGraph {
        val project = build.projects.single { it.path == projectPath }
        return project.configurations.single { it.name == configuration }
    }

    private companion object {
        val alpha = Component.External("com.example", "alpha", "1.0")
        val beta = Component.External("com.example", "beta", "1.0")
        val gamma = Component.External("com.example", "gamma", "1.0")
        val lib = Component.Project(":lib")

        val fixtureDir: File by lazy {
            val url = DependencyExtractorTest::class.java.getResource("/fixtures/dep-tree")
                ?: error("Fixture dep-tree is missing from the test classpath")
            File(url.toURI())
        }

        // One Gradle run shared by the tests that read the full model.
        val build: BuildModel by lazy { DependencyExtractor().extract(fixtureDir) }
    }
}
