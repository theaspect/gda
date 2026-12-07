package me.blzr.gda.structure

import me.blzr.gda.model.Component
import me.blzr.gda.model.ConfigurationGraph
import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** Libraries every module declares weigh nothing (D140). */
class ConventionLibrariesTest {
    private val json = Component.External("g", "json", "1")
    private val okio = Component.External("g", "okio", "1")
    private val big = Component.External("g", "big", "1")

    private fun module(path: String, vararg direct: Component.External) = ProjectInfo(
        path, listOf(ConfigurationGraph("runtimeClasspath", direct.toList(), mapOf(json to listOf(okio)))), emptyMap(),
        classesDirs = listOf(File("x")),
    )

    @Test
    fun `finds the libraries nine in ten code modules declare, with what they bring`() {
        val projects = (1..10).map { module(":m$it", json) } + module(":app", json, big) + ProjectInfo(":root", emptyList(), emptyMap())
        assertEquals(setOf("g:json", "g:okio"), StructureAdapter.conventionLibraries(projects))
        assertEquals(emptySet<String>(), StructureAdapter.conventionLibraries(listOf(module(":a", json), module(":b", big))))
    }
}
