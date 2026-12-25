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
    fun `lists apart what only tests use`() {
        val findings = DeadCode.find(structure(Depth.MODULE).problem, bytecode, EntryPoints(), pinned = emptySet(), testUsed = setOf("core.Unused"))

        assertEquals(emptySet<String>(), findings.unreachable)
        assertEquals(setOf("core.Unused"), findings.testOnly)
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
    fun `orders packages by layers at package depth, and makes them the unit of a one-module build (M12)`() {
        val both = StructureAdapter.problem(StructureAdapter.selectProjects(build, ":app"), bytecode, Depth.PACKAGE, emptySet(),
            layers = listOf(listOf("core"), listOf("app"))).problem
        assertEquals(mapOf(":core/core" to 0, ":app/app" to 1), both.layers?.groupLayer)
        assertEquals(1, both.layers?.level)
        assertEquals(null, both.unitLevel, "two modules: the modules stay the unit")

        val one = StructureAdapter.problem(StructureAdapter.selectProjects(build, ":core"), bytecode, Depth.PACKAGE, emptySet()).problem
        assertEquals(1, one.unitLevel)
        assertEquals(null, StructureAdapter.problem(StructureAdapter.selectProjects(build, ":core"), bytecode, Depth.MODULE, emptySet()).problem.unitLevel)
        assertThrows<IllegalArgumentException> {
            StructureAdapter.problem(StructureAdapter.selectProjects(build, ":app"), bytecode, Depth.MODULE, emptySet(), layers = listOf(listOf("core")))
        }
    }

    @Test
    fun `reads imports a package may not make and packages of contracts (M10)`() {
        val projects = StructureAdapter.selectProjects(build, ":app")
        val problem = StructureAdapter.problem(projects, bytecode, Depth.PACKAGE, emptySet(), apiModules = setOf("core"),
            forbid = mapOf("app" to listOf("java.lang.Runnable"))).problem

        val forbidden = problem.forbiddenImports!!
        assertEquals(mapOf(":app/app" to setOf("java.lang.Runnable")), forbidden.groupForbids)
        assertEquals(setOf("java.lang.Runnable"), forbidden.atomUses["app.Main"])
        assertEquals(1, problem.contracts?.level)
        assertEquals(setOf(":core/core"), problem.contracts?.apiGroups)
        assertThrows<IllegalArgumentException> {
            StructureAdapter.problem(projects, bytecode, Depth.PACKAGE, emptySet(), forbid = mapOf("nowhere" to listOf("x")))
        }
    }

    @Test
    fun `maps table effects and entities to atoms for the effects term (ED1c)`() {
        val tables = listOf(TableOwnership.Table("model", "Model", ":core", setOf(":core"), emptySet()))
        val effects = listOf(
            Effects.Effect(":app", "app.Service", "model", false),
            Effects.Effect(":app", "app.Service", "model", true),
            Effects.Effect(":app", "app.Main", "nowhere", true),
        )

        val problem = StructureAdapter.problem(StructureAdapter.selectProjects(build, ":app"), bytecode, Depth.MODULE, emptySet(),
            effects = effects, tables = tables).problem

        val model = problem.resourceEffects!!
        assertEquals(mapOf("model" to "core.Model"), model.entity)
        assertEquals(mapOf("app.Service" to mapOf("model" to true)), model.effects, "a write wins; a table with no entity dropped")
        assertEquals(1, model.level)
    }

    @Test
    fun `keeps the module graph acyclic and frozen projects in place`() {
        val constraints = structure(Depth.MODULE, frozen = setOf(":core")).problem.constraints

        assertTrue(Constraint.AcyclicAt(1) in constraints)
        assertTrue(Constraint.Frozen(setOf(":core")) in constraints)
    }

    @Test
    fun `keeps a closed module's classes in place without pinning what it uses, unlike a frozen one (D184)`() {
        val projects = StructureAdapter.selectProjects(build, ":app")
        fun pins(problem: me.blzr.gda.optimize.Problem) = problem.constraints.filterIsInstance<Constraint.Pinned>().flatMap { it.atoms }.toSet()
        val plain = StructureAdapter.problem(projects, bytecode, Depth.MODULE, emptySet()).problem
        val frozen = StructureAdapter.problem(projects, bytecode, Depth.MODULE, setOf(":app")).problem
        val closed = StructureAdapter.problem(projects, bytecode, Depth.MODULE, emptySet(), closed = setOf(":app")).problem

        assertTrue(pins(frozen).size > pins(plain).size, "a frozen module pins the classes it uses")
        assertEquals(pins(plain), pins(closed), "a closed one pins nothing")
        assertTrue(closed.constraints.filterIsInstance<Constraint.Frozen>().single().groups.contains(":app"))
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

    @Test
    fun `reads another repository with the target, with its references, copies, constants and applications as consumers`() {
        fun info(path: String, deployable: Boolean = false) = me.blzr.gda.model.ProjectInfo(path, emptyList(), emptyMap(), deployable = deployable)
        fun ref(from: String, to: String) = Reference(from, "run", to, "x", ReferenceKind.CALL)
        val projects = listOf(info(":lib"), info(":app", deployable = true), info("other:api", deployable = true), info("other:dom"))
        val code = mapOf(
            ":lib" to Bytecode(setOf("a.Lib", "a.Kind", "a.Same"), emptyList()),
            ":app" to Bytecode(setOf("a.App"), listOf(ref("a.App", "a.Lib"))),
            "other:api" to Bytecode(setOf("o.Api"), listOf(ref("o.Api", "a.Lib"), ref("o.Api", "a.Same"))),
            "other:dom" to Bytecode(setOf("a.Same"), emptyList()),
        )
        val problem = StructureAdapter.problem(
            projects, code, Depth.MODULE, emptySet(),
            dependsOn = mapOf(":app" to setOf(":lib"), "other:api" to setOf("other:dom", ":lib")),
            // `Kind.ENTRY.name` in the other repository: inlined, only the sources show it (Q58).
            constantUses = mapOf(("o.Api" to "a.Kind") to 1),
            repositoryOf = mapOf("other:api" to "other", "other:dom" to "other"),
            repositoryImports = mapOf("other" to setOf(":lib")),
            copyUses = listOf("other:dom" to "a.Same"),
        ).problem

        assertTrue(Edge(Member("o.Api", "run"), Member("a.Lib", "x")) in problem.edges)
        // Its own copy, not the target's original, is what it uses; the identical copy ties the original to it (Q58, D093).
        assertTrue(Edge(Member("o.Api", "run"), Member("a.Same@other:dom", "x")) in problem.edges)
        assertEquals(listOf("other" to "a.Same@:lib"), problem.repositories!!.ties)
        assertEquals(mapOf("a.Same@other:dom" to "a.Same@:lib"), problem.repositories!!.copyOf)
        assertEquals(mapOf("other" to setOf(":lib")), problem.repositories!!.published)
        // No tie to an original the other repository can never take: pinned here (Q27).
        val pinned = StructureAdapter.problem(
            projects, code, Depth.MODULE, emptySet(), pinned = setOf("a.Same"),
            dependsOn = mapOf(":app" to setOf(":lib"), "other:api" to setOf("other:dom", ":lib")),
            repositoryOf = mapOf("other:api" to "other", "other:dom" to "other"), copyUses = listOf("other:dom" to "a.Same"),
        )
        assertEquals(emptyList<Pair<String, String>>(), pinned.problem.repositories!!.ties)
        assertTrue(problem.edges.any { it.from.atom == "o.Api" && it.to.atom == "a.Kind" })
        // A copy using a constant only its own repository holds: the use is the copy's, not the original's.
        val copyUse = StructureAdapter.problem(
            projects + info("other:web"), code + ("other:web" to Bytecode(setOf("a.Lib", "o.Sources"), emptyList())), Depth.MODULE, emptySet(),
            dependsOn = mapOf(":app" to setOf(":lib"), "other:api" to setOf("other:dom", ":lib")),
            constantUses = mapOf(("a.Lib" to "o.Sources") to 1),
            repositoryOf = mapOf("other:api" to "other", "other:dom" to "other", "other:web" to "other"),
        ).problem
        assertTrue(copyUse.edges.any { it.from.atom == "a.Lib@other:web" && it.to.atom == "o.Sources" })
        // A user folded into its file's main class still sees its own repository's copy of the holder (R044).
        val folded = StructureAdapter.problem(
            listOf(info(":lib"), info("other:dom"), info("other:api")),
            mapOf(
                ":lib" to Bytecode(setOf("a.Same"), emptyList()),
                "other:dom" to Bytecode(setOf("a.Same"), emptyList()),
                "other:api" to Bytecode(setOf("o.Api", "o.Helper"), emptyList(), sources = mapOf("o.Api" to "o/Api.kt", "o.Helper" to "o/Api.kt")),
            ),
            Depth.MODULE, emptySet(), dependsOn = mapOf("other:api" to setOf("other:dom", ":lib")),
            constantUses = mapOf(("o.Helper" to "a.Same") to 1),
            repositoryOf = mapOf("other:dom" to "other", "other:api" to "other"),
        ).problem
        assertTrue(folded.edges.any { it.from.atom == "o.Api" && it.to.atom == "a.Same@other:dom" }, folded.edges.toString())
        assertFalse(copyUse.edges.any { it.from.atom == "a.Lib@:lib" && it.to.atom == "o.Sources" })
        val apps = problem.applications!!
        assertEquals(setOf(":app", "other:api"), apps.groups)
        assertEquals(setOf(":lib", "other:api", "other:dom"), apps.consumerModules["other:api"])
        assertEquals(mapOf("o.Api" to "other", "a.Same@other:dom" to "other"), problem.repositories!!.home)
        // Vendor rules are the target's own: the other repository's classes and modules get no labels.
        val labelled = StructureAdapter.problem(
            projects, code, Depth.MODULE, emptySet(), vendors = Vendors(sortedMapOf("acme" to listOf("api"))),
            repositoryOf = mapOf("other:api" to "other", "other:dom" to "other"),
        ).problem.labels!!
        assertFalse("o.Api" in labelled.atomLabels)
        assertFalse("other:api" in labelled.groupLabels)
        // Nor is its `-api` module a contract module: the default is the target's naming.
        assertEquals(null, problem.contracts)
    }

    @Test
    fun `folds a file facade into its file's class when none is named like the file`() {
        val code = mapOf(
            ":p" to Bytecode(
                setOf("a.ModelsKt", "a.Client", "a.Other"),
                listOf(Reference("a.Other", "run", "a.ModelsKt", "f", ReferenceKind.CALL)),
                sources = mapOf("a.ModelsKt" to "a/Models.kt", "a.Client" to "a/Models.kt", "a.Other" to "a/Other.kt"),
            ),
        )
        val problem = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":p", emptyList(), emptyMap())), code, Depth.MODULE, emptySet()).problem

        assertEquals(setOf("a.Client", "a.Other"), problem.atoms.keys)
        assertTrue(Edge(Member("a.Other", "run"), Member("a.Client", "Kt.f")) in problem.edges)
    }

    @Test
    fun `splits a class into one atom per method group, its fields going with the group using them`() {
        fun ref(from: String, fromMember: String, to: String, toMember: String) = Reference(from, fromMember, to, toMember, ReferenceKind.CALL)
        val code = mapOf(
            ":p" to Bytecode(
                setOf("a.Big", "a.X", "a.Y"),
                listOf(ref("a.X", "run", "a.Big", "m1"), ref("a.Y", "run", "a.Big", "m3"), ref("a.Big", "m3", "a.Big", "f2"), ref("a.Big", "m1", "a.Big", "f1")),
            ),
        )
        val problem = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":p", emptyList(), emptyMap())), code, Depth.MODULE, emptySet(),
            splits = mapOf("a.Big" to listOf(setOf("m1", "m2"), setOf("m3", "m4")))).problem

        assertEquals(listOf("a.Big", "a.Big#2"), problem.splits!!.parts["a.Big"])
        assertTrue(Edge(Member("a.X", "run"), Member("a.Big", "m1")) in problem.edges)
        assertTrue(Edge(Member("a.Y", "run"), Member("a.Big#2", "m3")) in problem.edges)
        // The field m3 uses is in its part: no edge between the parts.
        assertFalse(problem.edges.any { it.from.atom.startsWith("a.Big") && it.to.atom.startsWith("a.Big") })
        assertEquals("a.Big", StructureAdapter.classOf("a.Big#2@:p"))
    }

    @Test
    fun `a pin holds a split class's parts, except a part extracted on purpose (PY16c)`() {
        fun ref(from: String, fromMember: String, to: String, toMember: String) = Reference(from, fromMember, to, toMember, ReferenceKind.CALL)
        val code = mapOf(":p" to Bytecode(setOf("a.Page", "a.X"), listOf(ref("a.X", "run", "a.Page", "catalog"))))
        fun pinned(extractable: Set<String>) = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":p", emptyList(), emptyMap())), code, Depth.MODULE, emptySet(),
            pinned = setOf("a.Page"), splits = mapOf("a.Page" to listOf(setOf("draw"), setOf("catalog"))), extractable = extractable)
            .problem.constraints.filterIsInstance<Constraint.Pinned>().single().atoms

        assertEquals(setOf("a.Page", "a.Page#2"), pinned(emptySet()))
        // The page stays; its catalog, split off by its users, may move to them.
        assertEquals(setOf("a.Page"), pinned(setOf("a.Page")))
    }

    @Test
    fun `pins classes carrying a convention's annotation`() {
        val code = mapOf(":dom" to Bytecode(setOf("d.Row", "d.Helper"), emptyList(), annotations = mapOf("d.Row" to setOf("orm.Entity"))))
        val problem = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":dom", emptyList(), emptyMap())), code, Depth.MODULE, emptySet(),
            pinAnnotations = setOf("orm.Entity")).problem

        assertEquals(setOf("d.Row"), problem.constraints.filterIsInstance<Constraint.Pinned>().single().atoms)
    }

    @Test
    fun `needs a framework's jar for a class using it through annotations only`() {
        // A nested annotation class is indexed by its top-level class (R045).
        val code = mapOf(":cli" to Bytecode(setOf("c.Sub"), emptyList(), annotations = mapOf("c.Sub" to setOf("fw.CommandLine\$Command"))))
        val libraries = StructureCache.LibraryData(size = mapOf("module:fw:cli:1" to 10), classArtifact = mapOf("fw.CommandLine" to "module:fw:cli:1"))
        val problem = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":cli", emptyList(), emptyMap())), code, Depth.MODULE, emptySet(), libraries = libraries).problem

        assertEquals(setOf("module:fw:cli:1"), problem.libraries!!.atomArtifacts["c.Sub"])
    }

    @Test
    fun `ties a user of an interface to its only bean implementation`() {
        fun ref(from: String, to: String, kind: ReferenceKind = ReferenceKind.CALL) = Reference(from, "run", to, "x", kind)
        val singleton = setOf("jakarta.inject.Singleton")
        val code = mapOf(
            ":lib" to Bytecode(setOf("a.Greeter", "a.EnglishGreeter", "a.Store", "a.Disk", "a.Memory"),
                listOf(ref("a.EnglishGreeter", "a.Greeter", ReferenceKind.INHERIT), ref("a.Disk", "a.Store", ReferenceKind.INHERIT), ref("a.Memory", "a.Store", ReferenceKind.INHERIT)),
                annotations = mapOf("a.EnglishGreeter" to singleton, "a.Disk" to singleton, "a.Memory" to singleton)),
            ":app" to Bytecode(setOf("b.Provider"), listOf(ref("b.Provider", "a.Greeter"), ref("b.Provider", "a.Store"))),
        )
        val projects = listOf(me.blzr.gda.model.ProjectInfo(":lib", emptyList(), emptyMap()), me.blzr.gda.model.ProjectInfo(":app", emptyList(), emptyMap()))
        val problem = StructureAdapter.problem(projects, code, Depth.MODULE, emptySet(), dependsOn = mapOf(":app" to setOf(":lib"))).problem
        // An implementation outside the injecting module's dependencies is inversion of control: no tie.
        val inverted = StructureAdapter.problem(projects, code, Depth.MODULE, emptySet()).problem
        assertFalse(inverted.externalUses.any { it.atom == "a.EnglishGreeter" })

        // A use from the injecting module, not an edge: no module cycle at runtime ties.
        assertTrue(ExternalUse(":app", "a.EnglishGreeter") in problem.externalUses)
        assertFalse(problem.edges.any { it.to.atom == "a.EnglishGreeter" && it.from.atom == "b.Provider" })
        // Two implementations: the container picks one by configuration, so neither is tied.
        assertFalse(problem.externalUses.any { it.atom in setOf("a.Disk", "a.Memory") })
    }

    @Test
    fun `moves a source file whole - a class declared in another class's file folds into it`() {
        val code = mapOf(
            ":p" to Bytecode(
                setOf("a.ImportService", "a.LineResult", "a.Other"),
                listOf(Reference("a.Other", "run", "a.LineResult", "kind", ReferenceKind.CALL)),
                sources = mapOf("a.ImportService" to "a/ImportService.kt", "a.LineResult" to "a/ImportService.kt", "a.Other" to "a/Other.kt"),
            ),
        )
        val problem = StructureAdapter.problem(listOf(me.blzr.gda.model.ProjectInfo(":p", emptyList(), emptyMap())), code, Depth.MODULE, emptySet()).problem

        assertEquals(setOf("a.ImportService", "a.Other"), problem.atoms.keys)
        assertTrue(Edge(Member("a.Other", "run"), Member("a.ImportService", "LineResult.kind")) in problem.edges)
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
