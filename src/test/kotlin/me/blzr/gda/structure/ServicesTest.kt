package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import me.blzr.gda.optimize.ExternalUse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ServicesTest {
    @Test
    fun `reads a services file's providers, comments and blank lines aside`() {
        assertEquals(listOf("a.One", "a.Two"), Services.servicesFile("# licence\n\na.One\n  a.Two  # the second\n"))
    }

    @Test
    fun `reads a module-info's provides clauses, several providers each, comments ignored`() {
        val text = """
            /* provides x.Hidden with x.Gone; */
            module m {
                requires a;
                // provides y.Commented with y.Out;
                provides a.Shape with b.Round,
                    b.Square;
                provides a.Other with b.Odd;
            }
        """.trimIndent()

        assertEquals(listOf("a.Shape" to "b.Round", "a.Shape" to "b.Square", "a.Other" to "b.Odd"), Services.moduleInfo(text))
    }

    @Test
    fun `reads the registrations from each project's main sources`(@TempDir root: File) {
        File(root, "plugin/src/main/resources/META-INF/services/a.Shape").apply { parentFile.mkdirs() }.writeText("b.Round\n")
        File(root, "plugin/src/main/jpms/module-info.java").apply { parentFile.mkdirs() }.writeText("module p { provides a.Shape with b.Round; }")
        val projects = listOf(ProjectInfo(":plugin", emptyList(), emptyMap()), ProjectInfo(":absent", emptyList(), emptyMap()))

        assertEquals(listOf(Services.Provider(":plugin", "a.Shape", "b.Round")), Services.read(projects, root))
    }

    private fun call(from: String, to: String, member: String = "") = Reference(from, "run", to, member, ReferenceKind.CALL)

    private val bytecode = mapOf(
        ":core" to Bytecode(
            setOf("core.Shape", "core.Loader", "core.Entry", "core.Plain"),
            listOf(
                call("core.Loader", "java.util.ServiceLoader", "load"),
                call("core.Loader", "core.Shape", "draw"),
                call("core.Entry", "core.Loader", "find"),
                call("core.Plain", "core.Shape", "draw"),
            ),
        ),
        ":plugin" to Bytecode(
            setOf("plugin.Round", "plugin.Helper"),
            listOf(
                Reference("plugin.Round", "", "core.Shape", "", ReferenceKind.INHERIT),
                call("plugin.Round", "plugin.Helper", "help"),
            ),
        ),
    )

    @Test
    fun `finds the classes loading a service, not those only using its interface`() {
        assertEquals(mapOf(":core" to mapOf("core.Loader" to setOf("core.Shape"))), Services.loaders(bytecode, setOf("core.Shape")))
    }

    @Test
    fun `gives a consumer reaching a loader of a service it names the providers, as uses rather than module edges (SL1)`() {
        val projects = listOf(ProjectInfo(":core", emptyList(), emptyMap()), ProjectInfo(":plugin", emptyList(), emptyMap()))
        val structure = StructureAdapter.problem(
            projects, bytecode, Depth.MODULE, emptySet(), dependsOn = mapOf(":plugin" to setOf(":core")),
            consumers = mapOf("drawing" to listOf("core.Entry"), "plain" to listOf("core.Plain"), "optional" to listOf("core.Entry")),
            services = listOf(Services.Provider(":plugin", "core.Shape", "plugin.Round")),
            consumerServices = mapOf("drawing" to setOf("core.Shape"), "plain" to setOf("core.Shape")),
        )
        val drawing = "${StructureAdapter.CONSUMER}drawing"
        val plain = "${StructureAdapter.CONSUMER}plain"

        assertTrue(ExternalUse(drawing, "plugin.Round") in structure.problem.externalUses)
        // Only the interface, no loader: the providers stay off its classpath.
        assertFalse(structure.problem.externalUses.any { it.group == plain && it.atom.startsWith("plugin.") })
        // Reaching the loader without naming the service: a provider is optional (R163), so none.
        assertFalse(structure.problem.externalUses.any { it.group == "${StructureAdapter.CONSUMER}optional" && it.atom.startsWith("plugin.") })
        assertEquals(mapOf(drawing to setOf("plugin.Round")), structure.serviceProviders)
        // The core gains no edge to the plugin: the provider depends on the loader's module, not the reverse.
        assertTrue(structure.problem.edges.none { it.from.atom.startsWith("core.") && it.to.atom.startsWith("plugin.") })
    }
}
