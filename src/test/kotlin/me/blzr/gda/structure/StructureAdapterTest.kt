package me.blzr.gda.structure

import me.blzr.gda.extractor.DependencyExtractor
import me.blzr.gda.model.BuildModel
import me.blzr.gda.optimize.Constraint
import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.ExternalUse
import me.blzr.gda.optimize.Member
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.Timeout
import java.io.File
import java.util.concurrent.TimeUnit

/** Compiles and reads the `structure` fixture; its layout is described in its settings.gradle.kts. */
@Timeout(value = 3, unit = TimeUnit.MINUTES)
class StructureAdapterTest {
    @Test
    fun `reports each project's class directories`() {
        val core = build.projects.single { it.path == ":core" }

        assertTrue(core.classesDirs.any { it.invariantSeparatorsPath.endsWith("core/build/classes/java/main") })
    }

    @Test
    fun `keeps the included project and the projects it depends on`() {
        assertEquals(listOf(":core"), StructureAdapter.selectProjects(build, ":core").map { it.path })
        assertEquals(listOf(":app", ":core"), StructureAdapter.selectProjects(build, ":app").map { it.path })
    }

    @Test
    fun `makes top-level classes atoms in their modules, nested classes folded in`() {
        val problem = structure(Depth.MODULE).problem

        assertEquals(
            mapOf(
                "app.Main" to ":app", "app.Service" to ":app",
                "core.AppOnly" to ":core", "core.Model" to ":core", "core.Repo" to ":core",
                "core.Limits" to ":core", "core.Tag" to ":core", "core.Unused" to ":core",
            ),
            problem.atoms.toSortedMap(),
        )
    }

    @Test
    fun `turns references between the project's classes into weighted member edges`() {
        val edges = structure(Depth.MODULE).problem.edges

        assertTrue(Edge(Member("app.Service", "run"), Member("core.AppOnly", "format")) in edges)
        assertTrue(Edge(Member("app.Service", "run"), Member("core.Repo", "find")) in edges)
        assertTrue(Edge(Member("app.Main", "run"), Member("app.Service", "<init>")) in edges)
        // The nested Repo.Entry's method creates a Model: its member carries the nested name.
        assertTrue(Edge(Member("core.Repo", "Entry.wrap"), Member("core.Model", "<init>")) in edges)
        // Main implements java.lang.Runnable: a class outside the projects, dropped (Q24).
        assertTrue(edges.none { it.to.atom.startsWith("java.") })
    }

    @Test
    fun `sees a class used only as a generic type argument`() {
        val edges = structure(Depth.MODULE).problem.edges

        assertTrue(edges.any { it.from == Member("app.Service", "tags") && it.to.atom == "core.Tag" })
    }

    @Test
    fun `finds the classes no entry point reaches`() {
        val problem = structure(Depth.MODULE).problem

        val findings = DeadCode.find(problem, bytecode, EntryPoints(), pinned = emptySet())

        assertEquals(mapOf("app.Main" to "main"), findings.roots)
        assertEquals(setOf("core.Unused"), findings.unreachable)
        // Limits.MAX is inlined into Service: unreachable in bytecode, but known to hold only constants.
        assertEquals(setOf("core.Limits"), findings.constantsOnly)
    }

    @Test
    fun `counts a class another project uses as an entry point`() {
        val findings = DeadCode.find(structure(Depth.MODULE).problem, bytecode, EntryPoints(), pinned = setOf("core.Unused"))

        assertEquals(emptySet<String>(), findings.unreachable)
    }

    @Test
    fun `reads each class's source file under its source root`() {
        val sources = bytecode.values.flatMap { it.sources.entries }.associate { it.key to it.value }

        assertEquals("core/Repo.java", sources["core.Repo"])
        assertEquals("app/Service.java", sources["app.Service"])
    }

    @Test
    fun `reads each class's shape`() {
        val shapes = bytecode.values.flatMap { it.shapes.entries }.associate { it.key to it.value }

        assertEquals(setOf<String>(), shapes["core.Repo"])
        assertTrue("interface" !in shapes.getValue("app.Main"))
    }

    @Test
    fun `groups classes by package inside modules at package depth`() {
        val problem = structure(Depth.PACKAGE).problem

        assertEquals(":core/core", problem.atoms["core.Repo"])
        assertEquals(":core", problem.groups.single { it.id == ":core/core" }.parent)
    }

    @Test
    fun `keeps the module graph acyclic and frozen projects in place`() {
        val constraints = structure(Depth.MODULE, frozen = setOf(":core")).problem.constraints

        assertTrue(Constraint.AcyclicAt(1) in constraints)
        assertTrue(Constraint.Frozen(setOf(":core")) in constraints)
    }

    @Test
    fun `models a planned consumer as a frozen application module using the classes it takes`() {
        val projects = StructureAdapter.selectProjects(build, ":app")
        val problem = StructureAdapter.problem(projects, bytecode, Depth.MODULE, emptySet(), consumers = mapOf("other" to listOf("core.*"))).problem

        val consumer = "${StructureAdapter.CONSUMER}other"
        assertEquals(1, problem.groups.single { it.id == consumer }.level)
        assertTrue(problem.atoms.keys.filter { it.startsWith("core.") }.all { ExternalUse(consumer, it) in problem.externalUses })
        assertTrue(consumer in problem.applications!!.groups)
        assertTrue(problem.constraints.filterIsInstance<Constraint.Frozen>().single().groups.contains(consumer))
        assertThrows<IllegalArgumentException> {
            StructureAdapter.problem(projects, bytecode, Depth.MODULE, emptySet(), consumers = mapOf("other" to listOf("nowhere.*")))
        }
    }

    @Test
    fun `turns files changed together into class pairs, a file pair weighing its commits once`() {
        val projects = StructureAdapter.selectProjects(build, ":app")
        val problem = StructureAdapter.problem(
            projects, bytecode, Depth.MODULE, emptySet(), coChange = mapOf(("app/Service.java" to "core/Repo.java") to 4),
        ).problem

        assertEquals(mapOf(("app.Service" to "core.Repo") to 4.0), problem.coChanges!!.pairs)
    }

    @Test
    fun `matches a consumer's classes by name, nested classes, or package`() {
        assertTrue(StructureAdapter.matches("a.b.C", "a.b.*"))
        assertTrue(StructureAdapter.matches("a.b.c.D", "a.b.*"))
        assertTrue(StructureAdapter.matches("a.B\$Inner", "a.B"))
        assertFalse(StructureAdapter.matches("a.BC", "a.B"))
        assertFalse(StructureAdapter.matches("a.bc.D", "a.b.*"))
    }

    @Test
    fun `folds a class generated for another, named with a leading dollar, into it`() {
        assertEquals("com.x.Repo", BytecodeReader.topLevel("com/x/\$Repo\$Definition"))
        assertEquals("Definition", BytecodeReader.memberOf("com/x/\$Repo\$Definition", ""))
        assertEquals("com.x.Outer", BytecodeReader.topLevel("com/x/Outer\$Inner"))
        assertEquals("Inner.run", BytecodeReader.memberOf("com/x/Outer\$Inner", "run"))
    }

    private fun structure(depth: Depth, frozen: Set<String> = emptySet()): Structure {
        val projects = StructureAdapter.selectProjects(build, ":app")
        return StructureAdapter.problem(projects, bytecode, depth, frozen)
    }

    private companion object {
        val fixtureDir: File by lazy {
            val url = StructureAdapterTest::class.java.getResource("/fixtures/structure")
                ?: error("Fixture structure is missing from the test classpath")
            File(url.toURI())
        }

        // One extraction and one compilation shared by the tests.
        val build: BuildModel by lazy {
            DependencyExtractor().extract(fixtureDir, listOf("compileClasspath")).also { build ->
                DependencyExtractor().compile(fixtureDir, build.projects.filter { it.classesDirs.isNotEmpty() }.map { it.path })
            }
        }

        val bytecode: Map<String, Bytecode> by lazy {
            build.projects.associate { it.path to BytecodeReader.read(it.classesDirs) }
        }
    }
}
