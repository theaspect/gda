package me.blzr.gda.structure

import me.blzr.gda.model.Component
import me.blzr.gda.model.ConfigurationGraph
import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** Another repository's read, renamed and merged with the target's (D087). */
class RepositoryReadsTest {
    private val target = listOf(":lib", ":util", ":app")

    @Test
    fun `names another repository's projects and sources after it, and finds the target's modules it imports`() {
        val lib = Component.External("com.example", "lib", "1.0")
        val graph = ConfigurationGraph(
            "compileClasspath", listOf(lib, Component.Project(":dom")),
            mapOf(lib to listOf(Component.External("org.elsewhere", "util", "2.0"))),
        )
        val read = StructureCache.Read(
            projects = listOf(ProjectInfo(":api", listOf(graph), emptyMap()), ProjectInfo(":dom", emptyList(), emptyMap())),
            bytecode = mapOf(":api" to Bytecode(setOf("o.Api"), emptyList(), sources = mapOf("o.Api" to "o/Api.kt"))),
            dependsOn = mapOf(":api" to setOf(":dom")),
        )
        val other = RepositoryReads.prefixed("other", read, target, "com.example")

        assertEquals(listOf("other:api", "other:dom"), other.projects.map { it.path })
        assertEquals(mapOf("o.Api" to "other:o/Api.kt"), other.bytecode.getValue("other:api").sources)
        // org.elsewhere:util is not the target's :util: another group.
        assertEquals(setOf("other:dom", ":lib"), other.dependsOn.getValue("other:api"))
        assertEquals(setOf(":lib"), RepositoryReads.importedBy(other, target))
    }

    @Test
    fun `finds the imports in a cached read, which keeps only the jars' ids`() {
        val cached = ProjectInfo(":api", emptyList(), emptyMap(), artifacts = mapOf("module:com.example:lib:1.0" to File(""), "module:org.elsewhere:util:2.0" to File("")))

        assertEquals(setOf(":lib"), RepositoryReads.imports(cached, target, "com.example"))
    }

    @Test
    fun `drops library entries for classes one of the builds compiles`() {
        val lib = StructureCache.Read(listOf(ProjectInfo(":lib", emptyList(), emptyMap())), mapOf(":lib" to Bytecode(setOf("a.Lib"), emptyList())), emptyMap())
        val other = StructureCache.Read(
            listOf(ProjectInfo("other:api", emptyList(), emptyMap())), mapOf("other:api" to Bytecode(setOf("o.Api"), emptyList())), emptyMap(),
            StructureCache.LibraryData(classArtifact = mapOf("a.Lib" to "module:com.example:lib:1.0", "z.Json" to "module:z:json:1")),
        )
        val merged = RepositoryReads.merge(lib, listOf(other))

        assertEquals(listOf(":lib", "other:api"), merged.projects.map { it.path })
        assertEquals(mapOf("z.Json" to "module:z:json:1"), merged.libraries.classArtifact)
    }
}
