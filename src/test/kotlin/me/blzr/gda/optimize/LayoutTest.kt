package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.math.abs
import kotlin.random.Random

/** Costs worked out by hand; level costs are 10 for a package, 100 for a module, 1000 for the project. */
class LayoutTest {
    /** A and B share package p1 of module m1; C sits alone in p2 of m2. */
    private val twoModules = problem {
        group("m1") { group("p1") { atoms("A", "B") } }
        group("m2") { group("p2") { atoms("C") } }
        edge("A.foo", "B.bar")
        edge("A.foo", "C.bar", weight = 3)
    }

    private fun cost(sizeBase: Double = 1.0, lambda: Double = 0.0, nodeWeight: Double = 0.0) =
        StructureCost(levelBase = 10.0, sizeBase = sizeBase, lambda = lambda, nodeWeight = nodeWeight, edgeWeight = 1.0,
            modularityWeight = 0.0)

    @Test
    fun `charges each edge by the level of its LCA`() {
        // A → B inside p1: 10 × 1; A → C across modules: 1000 × 3.
        assertEquals(3010.0, Layout(twoModules, cost()).total)
    }

    @Test
    fun `multiplies by the size factor of the LCA`() {
        // p1 holds 2 atoms: 10 × 2² × 1; the root holds 3: 1000 × 2³ × 3.
        assertEquals(24040.0, Layout(twoModules, cost(sizeBase = 2.0)).total)
    }

    @Test
    fun `takes the size of the two groups joined below the LCA, if asked`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            group("m3") { group("p3") { atoms("D") } }
            edge("A", "B")
            edge("A", "C", weight = 3)
        }

        // By LCA: A → B 10 × 2² = 40; A → C in the root of 4 atoms: 1000 × 2⁴ × 3 = 48 000.
        assertEquals(48040.0, Layout(problem, cost(sizeBase = 2.0)).total)
        // Joined: A → B joins two atoms: 40; A → C joins m1 (2) and m2 (1): 1000 × 2³ × 3 = 24 000.
        val joined = cost(sizeBase = 2.0).copy(sizeMeasure = SizeMeasure.JOINED)
        assertEquals(24040.0, Layout(problem, joined).total)
    }

    @Test
    fun `rewards inside edges beyond those expected by chance`() {
        val problem = problem {
            group("m1") {
                group("p1") { atoms("A", "B") }
                group("p2") { atoms("C", "D") }
            }
            edge("A", "B")
            edge("C", "D")
            edge("B", "C")
        }
        val modularityOnly = StructureCost(lambda = 0.0, nodeWeight = 0.0, resolution = 1.0, resolutionBase = 1.0)

        // m = 3. p1: L 1, out A + B = 2, in B = 1: 1 − 2/3. p2: L 1, out C = 1, in C + D = 2: 1 − 2/3. m1 and the
        // root hold everything: 3 − 3 × 3 / 3 = 0.
        assertEquals(-2.0 / 3, Layout(problem, modularityOnly).total, 1e-12)
    }

    @Test
    fun `weighs the expected edges by the resolution`() {
        val problem = problem {
            group("m1") {
                group("p1") { atoms("A", "B") }
                group("p2") { atoms("C", "D") }
            }
            edge("A", "B")
            edge("C", "D")
            edge("B", "C")
        }
        val cost = StructureCost(lambda = 0.0, nodeWeight = 0.0, resolution = 2.0, resolutionBase = 1.0)

        // p1, p2: 1 − 2 × 2/3 each; m1 and the root: 3 − 2 × 3 = −3 each, so they earn −3: a cost of 3 each.
        assertEquals(-2 * (1 - 4.0 / 3) + 6.0, Layout(problem, cost).total, 1e-12)
    }

    @Test
    fun `charges every element seen from outside its group`() {
        // Edges 3010; atoms B and C expose one member each: 1 + 1; C is exposed by p2: 10 and by m2: 100.
        assertEquals(3122.0, Layout(twoModules, cost(lambda = 1.0)).total)
    }

    @Test
    fun `counts members for an atom and atoms for a group`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("C") } }
            edge("A", "C.x")
            edge("A", "C.y")
        }

        // Edges 2 × 1000; C exposes 2 members: 2; p2 and m2 expose the one atom C: 10 + 100.
        assertEquals(2112.0, Layout(problem, cost(lambda = 1.0)).total)
    }

    @Test
    fun `charges each distinct dependency between modules`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            edge("A", "C", weight = 3)
            edge("B", "C", weight = 2)
            edge("C", "A")
        }
        val dependencies = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            dependencyWeight = 7.0)
        val layout = Layout(problem, dependencies)

        // Modules: m1 → m2 and m2 → m1, 7 × 10 each, whatever the weights; packages: p1 → p2 and p2 → p1, 7 × 1 each.
        assertEquals(154.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // C next to A and B: no dependency left at either level.
        layout.apply(Relocate.atom("C", "p1"))
        assertEquals(0.0, layout.total)
    }

    @Test
    fun `keeps the incremental dependency cost equal to the cost from scratch`() {
        val problem = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 8,
            crossEdges = 3).problem
        val layout = Layout(problem, StructureCost(dependencyWeight = 5.0))
        val random = Random(9)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental vendor terms equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 10,
            crossEdges = 3).problem
        val random = Random(11)
        val vendors = listOf(emptySet(), setOf("vendora"), setOf("vendorb"))
        val labeled = planted.copy(labels = Labels(
            level = 2,
            atomLabels = planted.atoms.keys.associateWith { vendors.random(random) },
            groupLabels = mapOf("m0" to emptySet(), "m1" to setOf("vendora"), "m2" to setOf("vendorb")),
            allowed = setOf("vendora" to "vendorb"),
        ))
        val layout = Layout(labeled, StructureCost(misplacedWeight = 300.0, crossingWeight = 7.0, crossingArcWeight = 40.0))

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `predicts each applied move's change in the applications' terms after many trials`() {
        // The closure cache (D133) recomputes only the applications reaching a group a trial changed: trials between
        // moves must leave it right. Libraries, beans, stale and re-exported declarations, package ties all in.
        val planted = PlantedPartition(modules = 4, packagesPerModule = 2, atomsPerPackage = 4, scrambled = 6, seed = 21,
            crossEdges = 4).problem
        val random = Random(22)
        val atoms = planted.atoms.keys.sorted()
        val problem = planted.copy(
            applications = Applications(
                2, setOf("m0", "m3"), entryPoints = atoms.shuffled(random).take(5).toSet(),
                beans = atoms.shuffled(random).take(6).toSet(),
                libraryBytes = mapOf("g:a" to 3_000_000L, "g:b" to 5_000_000L, "g:c" to 1_000_000L),
                declaredArcs = setOf("m0" to "m2"), reexportArcs = mapOf(("m3" to "m1") to setOf("m2")),
            ),
            libraries = Libraries(2, atomArtifacts = atoms.associateWith { setOf(listOf("g:a", "g:b", "g:c").random(random)) }, size = emptyMap(), dependsOn = emptyMap()),
            subtreeTies = SubtreeTies(2, atoms.zipWithNext().take(8).toSet()),
        )
        val cost = StructureCost(draggedWeight = 3.0, foreignEntryWeight = 50.0, draggedBeanWeight = 20.0, libraryMBWeight = 30.0, subtreeTieWeight = 300.0)
        val layout = Layout(problem, cost)
        repeat(120) {
            repeat(4) { randomMove(layout, random)?.let { m -> if (layout.allows(m)) layout.delta(m) } }
            val move = randomMove(layout, random) ?: return@repeat
            val before = layout.costFromScratch()
            val predicted = layout.delta(move)
            layout.apply(move)
            assertEquals(layout.costFromScratch() - before, predicted, 1e-6 * maxOf(1.0, abs(before)))
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `charges each dependency on an application`() {
        val problem = problem {
            group("app1") { group("p1") { atoms("A") } }
            group("app2") { group("p2") { atoms("B") } }
            group("lib") { group("pl") { atoms("L") } }
            edge("A", "L", weight = 3)
            edge("B", "L")
        }.copy(applications = Applications(2, setOf("app1", "app2")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            applicationArcWeight = 1000.0))

        // Both apps depend on the library: fine.
        assertEquals(0.0, layout.total)
        // The library folded into app1: app2 now depends on an application.
        assertEquals(1000.0, layout.delta(Relocate.atom("L", "p1")))
        layout.apply(Relocate.atom("L", "p1"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each foreign entry point an application drags in, transitively`() {
        // app1 → lib → lib2; lib2 holds a controller C. app1 gets C through lib, transitively.
        val problem = problem {
            group("app1") { group("p1") { atoms("A") } }
            group("lib") { group("pl") { atoms("L") } }
            group("lib2") { group("p2") { atoms("C", "D") } }
            edge("A", "L")
            edge("L", "D")
        }.copy(applications = Applications(2, setOf("app1"), entryPoints = setOf("C")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            foreignEntryWeight = 50.0))

        assertEquals(50.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // D joins L: lib no longer depends on lib2, and app1 no longer drags C in.
        assertEquals(-50.0, layout.delta(Relocate.atom("D", "pl")))
    }

    @Test
    fun `charges an application for the classes it drags in through its dependencies`() {
        // app → small (1 class) → big (3 classes): app drags 4 classes. Folding small into big drags the same 4;
        // folding small into app drags only big's 3.
        val problem = problem {
            group("app") { group("pa") { atoms("A") } }
            group("small") { group("ps") { atoms("S") } }
            group("big") { group("pb") { atoms("B1", "B2", "B3") } }
            edge("A", "S")
            edge("S", "B1")
        }.copy(applications = Applications(2, setOf("app")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            draggedWeight = 10.0))

        assertEquals(40.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(0.0, layout.delta(Relocate.atom("S", "pb")))
        assertEquals(-10.0, layout.delta(Relocate.atom("S", "pa")))
    }

    @Test
    fun `counts a test's use of a class in the module dependencies`() {
        // m1's tests use A; moving A to m2 makes m1 depend on m2 (its tests would no longer compile without it).
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("B") } }
        }.copy(externalUses = listOf(ExternalUse("m1", "A", weight = 3)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            dependencyWeight = 7.0))

        assertEquals(0.0, layout.total)
        // Module m1 → m2: 7 × 10; package p1 → p2? No: the use sits in the module, not in a package.
        assertEquals(70.0, layout.delta(Relocate.atom("A", "p2")))
        layout.apply(Relocate.atom("A", "p2"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges one vendor dependency per module and vendor, however many vendor modules it reaches`() {
        // Core c depends on two modules of the same vendor: one bad dependency, not two.
        val problem = problem {
            group("core") { group("pc") { atoms("C") } }
            group("v1") { group("p1") { atoms("V1") } }
            group("v2") { group("p2") { atoms("V2") } }
            edge("C", "V1")
            edge("C", "V2")
        }.copy(labels = Labels(2, mapOf("V1" to setOf("vendora"), "V2" to setOf("vendora")),
            mapOf("core" to emptySet(), "v1" to setOf("vendora"), "v2" to setOf("vendora"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            crossingArcWeight = 1000.0))

        assertEquals(1000.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // Dropping one of the two: core still depends on the vendor.
        assertEquals(0.0, layout.delta(Relocate.atom("V2", "p1")))
    }

    @Test
    fun `charges a contract leaving its api module and anything else entering one`() {
        // api holds the contract I; svc holds the service S. I is contract-shaped, S is not.
        val problem = problem {
            group("api") { group("pa") { atoms("I") } }
            group("svc") { group("ps") { atoms("S") } }
        }.copy(contracts = Contracts(2, apiGroups = setOf("api"), contracts = setOf("I"), shaped = setOf("I")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            contractWeight = 500.0))

        assertEquals(0.0, layout.total)
        assertEquals(500.0, layout.delta(Relocate.atom("I", "ps")))
        assertEquals(500.0, layout.delta(Relocate.atom("S", "pa")))
        layout.apply(Relocate.atom("S", "pa"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each change by the test suites it reruns`() {
        // base ← mid ← leaf (arrows: who depends on whom); all three have tests. H changes 10 times.
        val problem = problem {
            group("base") { group("pb") { atoms("H", "B") } }
            group("mid") { group("pm") { atoms("M") } }
            group("leaf") { group("pl") { atoms("L") } }
            edge("M", "B")
            edge("L", "M")
        }.copy(changes = Changes(2, frequency = mapOf("H" to 10), testGroups = setOf("base", "mid", "leaf")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            rebuildWeight = 1.0))

        // A change to H in base reruns base, mid and leaf: 10 × 3.
        assertEquals(30.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // H in the leaf reruns only the leaf's suite: 10 × 1.
        assertEquals(-20.0, layout.delta(Relocate.atom("H", "pl")))
    }

    @Test
    fun `charges a consumer every class its library drags in, and pays for extracting it`() {
        // other, a planned consumer with no classes of its own, uses S in m1; m1 also holds B, which needs C in m2: it
        // drags m1 and m2, 3 classes. S extracted into the empty lib drags only itself.
        val problem = problem {
            group("m1") { group("p1") { atoms("S", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            group("other") { }
            group("lib") { group("plib") { } }
            edge("B", "C")
        }.copy(applications = Applications(2, setOf("other")), externalUses = listOf(ExternalUse("other", "S")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            draggedWeight = 10.0))

        assertEquals(30.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(-20.0, layout.delta(Relocate.atom("S", "plib")))
        layout.apply(Relocate.atom("S", "plib"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a consumer each application on its classpath, however indirectly`() {
        // other uses S in lib; lib needs H in the application app, which needs nothing else: one application reached.
        // Moving H out of app into lib frees the consumer of the application.
        val problem = problem {
            group("lib") { group("pl") { atoms("S") } }
            group("app") { group("pa") { atoms("H", "M") } }
            group("other") { }
            edge("S", "H")
        }.copy(
            applications = Applications(2, setOf("app", "other"), consumers = setOf("other")),
            externalUses = listOf(ExternalUse("other", "S")),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            consumerApplicationWeight = 1000.0))

        assertEquals(1000.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(-1000.0, layout.delta(Relocate.atom("H", "pl")))
        layout.apply(Relocate.atom("H", "pl"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a consumer the classes it reaches outside its published modules, and those it can't load`() {
        // other takes S in pub (published); S needs U in priv (not published, 2 classes, one of them, U, needing a
        // framework other lacks). Moving U into pub: nothing outside, but U still can't load.
        val problem = problem {
            group("pub") { group("pp") { atoms("S") } }
            group("priv") { group("pv") { atoms("U", "V") } }
            group("other") { }
            edge("S", "U")
        }.copy(
            applications = Applications(
                2, setOf("other"), consumers = setOf("other"),
                consumerModules = mapOf("other" to setOf("pub")), consumerForbidden = mapOf("other" to setOf("U")),
            ),
            externalUses = listOf(ExternalUse("other", "S")),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            consumerOutsideWeight = 10.0, consumerForbiddenWeight = 100.0))

        assertEquals(2 * 10.0 + 100.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(-20.0, layout.delta(Relocate.atom("U", "pp")))
        layout.apply(Relocate.atom("U", "pp"))
        assertEquals(layout.costFromScratch(), layout.total)
        // A module a move creates may be published: U alone in a new module costs only its framework.
        layout.apply(Relocate.atom("U", "pv"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `moves a consumer's classes outside its published modules together, which one at a time gains little`() {
        // other takes A in low and B in high; high depends on low. Publishing A alone saves only A itself: other
        // still reaches low through high. Publishing both empties its reach of unpublished modules.
        val problem = problem(levels = listOf("class", "module", "project")) {
            group("pub") { atoms("P") }
            group("low") { atoms("A", "L") }
            group("high") { atoms("B", "H") }
            group("other") { }
            edge("H", "L")
        }.copy(
            applications = Applications(1, setOf("other"), consumers = setOf("other"), consumerModules = mapOf("other" to setOf("pub"))),
            externalUses = listOf(ExternalUse("other", "A"), ExternalUse("other", "B")),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            consumerOutsideWeight = 10.0))

        assertEquals(40.0, layout.total)
        assertEquals(-10.0, layout.delta(Relocate.atom("A", "pub")))
        val together = ConsumerMoves.candidates(layout).single()
        assertEquals(Relocate(setOf("A", "B"), 0, Target.Existing("pub")), together)
        assertEquals(-40.0, layout.delta(together))
        layout.apply(together)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges an application each bean it drags in but never calls`() {
        // app (entry point A) → lib (beans R1, R2 and a plain class P). A reaches P and R1: R1 is app's own business,
        // R2 is a foreign bean. Moving R2 into app: no foreign bean dragged; moving R1 changes nothing.
        val problem = problem {
            group("app") { group("pa") { atoms("A") } }
            group("lib") { group("pl") { atoms("R1", "R2", "P") } }
            edge("A", "P")
            edge("P", "R1")
        }.copy(applications = Applications(2, setOf("app"), entryPoints = setOf("A"), beans = setOf("R1", "R2")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            draggedBeanWeight = 10.0))

        assertEquals(10.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(0.0, layout.delta(Relocate.atom("R1", "pa")))
        assertEquals(-10.0, layout.delta(Relocate.atom("R2", "pa")))
        layout.apply(Relocate.atom("R2", "pa"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each application the megabytes of the libraries its closure needs`() {
        // app1 → shared, app2 → shared. In shared, S uses the 40 MB library big (which needs the 2 MB core), U uses
        // nothing. app1's own A uses core. Each application carries big and core: 42 MB each, 84 MB in all.
        // S moved into app1: app2 no longer carries big nor core (42 MB less); app1 keeps both (core through A anyway).
        val problem = problem {
            group("app1") { group("p1") { atoms("A") } }
            group("app2") { group("p2") { atoms("B") } }
            group("shared") { group("ps") { atoms("S", "U") } }
            edge("A", "U")
            edge("B", "U")
        }.copy(
            applications = Applications(2, setOf("app1", "app2"), libraryBytes = mapOf("g:big" to 40_000_000L, "g:core" to 2_000_000L)),
            libraries = Libraries(2, atomArtifacts = mapOf("S" to setOf("g:big"), "A" to setOf("g:core")), size = emptyMap(), dependsOn = mapOf("g:big" to setOf("g:core"))),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            libraryMBWeight = 1.0))

        assertEquals(84.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
        assertEquals(-42.0, layout.delta(Relocate.atom("S", "p1")), 1e-9)
        layout.apply(Relocate.atom("S", "p1"))
        assertEquals(42.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
    }

    @Test
    fun `keeps a stale declaration's module on the classpath whatever moves`() {
        // app's A uses X in shared, where S needs the 40 MB library big. app's build file also declares stale, which no
        // class of app uses; stale's T uses S. Moving X into app frees app of big only without the stale declaration.
        fun problem(declared: Set<Pair<String, String>>) = problem {
            group("app") { group("pa") { atoms("A") } }
            group("shared") { group("ps") { atoms("S", "X") } }
            group("stale") { group("pt") { atoms("T") } }
            edge("A", "X")
            edge("T", "S")
        }.copy(
            applications = Applications(2, setOf("app"), libraryBytes = mapOf("g:big" to 40_000_000L), declaredArcs = declared),
            libraries = Libraries(2, atomArtifacts = mapOf("S" to setOf("g:big")), size = emptyMap(), dependsOn = emptyMap()),
        )
        val cost = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, libraryMBWeight = 1.0)

        val codeOnly = Layout(problem(emptySet()), cost)
        assertEquals(40.0, codeOnly.total, 1e-9)
        assertEquals(-40.0, codeOnly.delta(Relocate.atom("X", "pa")), 1e-9)

        val declared = Layout(problem(setOf("app" to "stale")), cost)
        assertEquals(40.0, declared.total, 1e-9)
        assertEquals(declared.costFromScratch(), declared.total, 1e-9)
        assertEquals(0.0, declared.delta(Relocate.atom("X", "pa")), 1e-9)
        // Counted from scratch too: stale's class T is dragged onto app only through the declaration (R079 drifted).
        val dragged = Layout(problem(setOf("app" to "stale")), cost.copy(draggedWeight = 1.0))
        assertEquals(43.0, dragged.total, 1e-9)
        assertEquals(dragged.costFromScratch(), dragged.total, 1e-9)
        // Deleting the line takes T off app; big stays, through A's use of X.
        assertEquals(Layout.Saving(0L, 1L, setOf("app")), dragged.staleSavings()["app" to "stale"])
        val section = me.blzr.gda.structure.DeclaredDependencies.staleSection(dragged.staleSavings())
        assertTrue("| app → stale | 0.0 | 1 | app |" in section, section)
    }

    @Test
    fun `prices a class leaving the classes of its package that use it`() {
        // x.A serves x.C (its package); C in m2, A in m1: one tie. x.sub.B's use of A (another package), C's use of its
        // supertype x.S, and the second part of a split class x.C#2 referring to A tie nothing more.
        val references = listOf(
            Triple("x.sub.B", "x.A", 1), Triple("x.C", "x.A", 2), Triple("x.C#2", "x.A", 1), Triple("x.C", "x.S", 1), Triple("x.A", "y.D", 1),
        )
        val ties = me.blzr.gda.structure.StructureAdapter.subtreeTies(references, setOf("x.C" to "x.S"), 2)
        assertEquals(SubtreeTies(2, setOf("x.A" to "x.C")), ties)
        val problem = problem {
            group("m1") { group("p1") { atoms("x.A", "x.S") } }
            group("m2") { group("p2") { atoms("x.sub.B", "x.C", "x.C#2") } }
            group("m3") { group("p3") { atoms("y.D") } }
        }.copy(subtreeTies = ties, edges = references.map { (from, to, weight) -> Edge(Member(from), Member(to), weight) })
        val cost = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, subtreeTieWeight = 300.0)
        val layout = Layout(problem, cost)
        assertEquals(300.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
        assertEquals(-300.0, layout.delta(Relocate.atom("x.A", "p2")), 1e-9)
        assertEquals(0.0, layout.delta(Relocate.atom("x.sub.B", "p1")), 1e-9)
        layout.apply(Relocate.atom("x.A", "p2"))
        assertEquals(0.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
    }

    @Test
    fun `counts a misplaced class's commits as foreign whoever made them`() {
        // N is a core class the acme team edits; C a core class the core team edits more. In core, N's 10 commits are
        // foreign; moved into acme's module they would be acme's own before D136, a team gain of 10 for a misplaced class.
        val problem = problem {
            group("core") { group("pc") { atoms("N", "C") } }
            group("acme") { group("pa") { atoms("A") } }
        }.copy(
            teams = Teams(2, mapOf("N" to mapOf("acme" to 10.0), "C" to mapOf("core" to 20.0), "A" to mapOf("acme" to 5.0))),
            labels = Labels(level = 2, atomLabels = mapOf("A" to setOf("acme")), groupLabels = mapOf("core" to emptySet(), "acme" to setOf("acme"))),
        )
        // Misplacement at 1, so the labels count; moving N costs that 1 and gains no team commits.
        val cost = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, teamWeight = 1.0, misplacedWeight = 1.0)
        val layout = Layout(problem, cost)
        assertEquals(10.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
        assertEquals(1.0, layout.delta(Relocate.atom("N", "pa")), 1e-9)
        layout.apply(Relocate.atom("N", "pa"))
        assertEquals(11.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
    }

    @Test
    fun `holds a declaration used through its api exports while the use lasts`() {
        // app declares api and uses only C of client, which api exports; api's P needs the 40 MB library big. The line
        // carries big onto app while app uses client: moving C into app ends that use, and the line goes with it.
        val problem = problem {
            group("app") { group("pa") { atoms("A") } }
            group("client") { group("pc") { atoms("C") } }
            group("api") { group("pp") { atoms("P") } }
            edge("A", "C")
        }.copy(
            applications = Applications(2, setOf("app"), libraryBytes = mapOf("g:big" to 40_000_000L),
                reexportArcs = mapOf(("app" to "api") to setOf("client"))),
            libraries = Libraries(2, atomArtifacts = mapOf("P" to setOf("g:big")), size = emptyMap(), dependsOn = emptyMap()),
        )
        val cost = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, libraryMBWeight = 1.0)
        val layout = Layout(problem, cost)
        assertEquals(40.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
        assertEquals(-40.0, layout.delta(Relocate.atom("C", "pa")), 1e-9)
        layout.apply(Relocate.atom("C", "pa"))
        assertEquals(0.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
        // As a stale line, the same declaration would keep big whatever moves.
        val stale = Layout(problem.copy(applications = problem.applications!!.copy(reexportArcs = emptyMap(), declaredArcs = setOf("app" to "api"))), cost)
        assertEquals(0.0, stale.delta(Relocate.atom("C", "pa")), 1e-9)
    }

    @Test
    fun `drops a module's declarations with the module a move empties`() {
        // app declares stale, stale declares other, where O needs big. Moving stale's one class T into app deletes
        // stale and its declaration: app no longer carries big. The delta sees it before the emptied group goes.
        val problem = problem {
            group("app") { group("pa") { atoms("A") } }
            group("stale") { group("pt") { atoms("T") } }
            group("other") { group("po") { atoms("O") } }
        }.copy(
            applications = Applications(2, setOf("app"), libraryBytes = mapOf("g:big" to 40_000_000L),
                declaredArcs = setOf("app" to "stale", "stale" to "other")),
            libraries = Libraries(2, atomArtifacts = mapOf("O" to setOf("g:big")), size = emptyMap(), dependsOn = emptyMap()),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, libraryMBWeight = 1.0))

        assertEquals(40.0, layout.total, 1e-9)
        assertEquals(-40.0, layout.delta(Relocate.atom("T", "pa")), 1e-9)
        layout.apply(Relocate.atom("T", "pa"))
        assertEquals(0.0, layout.total, 1e-9)
        assertEquals(layout.costFromScratch(), layout.total, 1e-9)
    }

    @Test
    fun `offers a vendor package its vendor's module as a target, ties or not`() {
        // core module m1 holds vendor-labelled x.v.A, x.v.B (one package) used by core's C; the vendor's module v
        // holds nothing they touch.
        val problem = problem(levels = listOf("class", "module", "project")) {
            group("m1") { atoms("A", "B", "C") }
            group("v") { atoms("V") }
        }.copy(
            atoms = mapOf("x.v.A" to "m1", "x.v.B" to "m1", "x.c.C" to "m1", "y.V" to "v"),
            edges = listOf(Edge(Member("x.c.C"), Member("x.v.A")), Edge(Member("x.v.A"), Member("x.v.B"))),
            // x.v.B is a neutral helper of the vendor package: unlabelled.
            labels = Labels(1, atomLabels = mapOf("x.v.A" to setOf("acme"), "y.V" to setOf("acme")),
                groupLabels = mapOf("v" to setOf("acme"))),
        )
        val layout = Layout(problem, StructureCost(misplacedWeight = 10.0))

        assertTrue(Relocate(setOf("x.v.A", "x.v.B"), 0, Target.Existing("v")) in PackageMoves.candidates(layout))
        // The vendor's module emptied by a move is gone: no target, no failure (R034).
        layout.apply(Relocate.atom("y.V", "m1"))
        assertFalse(PackageMoves.candidates(layout).any { it.target == Target.Existing("v") })
    }

    @Test
    fun `charges a vendor's class in another vendor's module more than in core`() {
        // A is acme's; core module c, acme's module a, globex's module g.
        val problem = problem {
            group("c") { group("pc") { atoms("A") } }
            group("a") { group("pa") { atoms("X") } }
            group("g") { group("pg") { atoms("Y") } }
        }.copy(labels = Labels(2, atomLabels = mapOf("A" to setOf("acme"), "X" to setOf("acme"), "Y" to setOf("globex")),
            groupLabels = mapOf("a" to setOf("acme"), "g" to setOf("globex"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            misplacedWeight = 100.0, foreignVendorWeight = 50.0))

        assertEquals(100.0, layout.total)
        assertEquals(50.0, layout.delta(Relocate.atom("A", "pg")))
        assertEquals(-100.0, layout.delta(Relocate.atom("A", "pa")))
        layout.apply(Relocate.atom("A", "pg"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a class in another repository's module, a new module taking its first class's repository`() {
        // A is the target's (module a); X the other repository's (module x).
        val problem = problem {
            group("a") { group("pa") { atoms("A") } }
            group("x") { group("px") { atoms("X") } }
        }.copy(repositories = Repositories(2, home = mapOf("X" to "other"), groupRepository = mapOf("x" to "other")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            repositoryMoveWeight = 40.0))

        assertEquals(0.0, layout.total)
        assertEquals(40.0, layout.delta(Relocate.atom("A", "px")))
        assertEquals(40.0, layout.delta(Relocate.atom("X", "pa")))
        assertEquals(0.0, layout.delta(Relocate(setOf("X"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
        layout.apply(Relocate.atom("A", "px"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `offers another repository's copy-tied original the modules it imports`() {
        // The other repository's module x keeps a copy of S, whose original sits in the target's unpublished priv.
        val problem = problem {
            group("pub") { group("pp") { atoms("P") } }
            group("priv") { group("pv") { atoms("S", "Q") } }
            group("x") { group("px") { atoms("X") } }
            group("o") { group("po") { atoms("O") } }
            edge("O", "X")
        }.copy(
            applications = Applications(2, setOf("o"), consumerModules = mapOf("o" to setOf("pub", "x", "o"))),
            repositories = Repositories(
                2, home = mapOf("X" to "other", "O" to "other"), groupRepository = mapOf("x" to "other", "o" to "other"),
                ties = listOf("other" to "S"), published = mapOf("other" to setOf("pub")),
            ),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, copyTieWeight = 300.0))

        assertTrue(Relocate(setOf("S"), 0, Target.New(Target.Existing("pub"))) in ConsumerMoves.candidates(layout))
        // The copy X joining its original P in an imported module is a deletion; anywhere else, a move. It is offered.
        val withCopy = Layout(problem.copy(repositories = problem.repositories!!.copy(copyOf = mapOf("X" to "P"))), StructureCost(levelBase = 10.0,
            lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, repositoryMoveWeight = 1000.0))
        assertEquals(0.0, withCopy.delta(Relocate.atom("X", "pp")))
        assertEquals(1000.0, withCopy.delta(Relocate.atom("X", "pv")))
        assertTrue(Relocate(setOf("X"), 0, Target.New(Target.Existing("pub"))) in ConsumerMoves.candidates(withCopy))
        // The tie costs until the original sits where the repository can take it: priced once, not per class reached.
        assertEquals(300.0, layout.total)
        assertEquals(-300.0, layout.delta(Relocate.atom("S", "pp")))
        assertEquals(0.0, layout.delta(Relocate.atom("Q", "pp")))
        layout.apply(Relocate.atom("S", "pp"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each library a module lacks for its classes, in no version`() {
        // A needs json (one class: size 1); module a has it in another version, module b has nothing.
        val problem = problem {
            group("a") { group("pa") { atoms("A") } }
            group("b") { group("pb") { atoms("B") } }
        }.copy(libraries = Libraries(
            2, atomArtifacts = mapOf("A" to setOf("module:g:json:2")), size = mapOf("module:g:json:2" to 1), dependsOn = emptyMap(),
            groupProvides = mapOf("a" to setOf("module:g:json:1"), "b" to emptySet()),
        ))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, missingLibraryWeight = 200.0))

        assertEquals(0.0, layout.total)
        assertEquals(200.0, layout.delta(Relocate.atom("A", "pb")))
        layout.apply(Relocate.atom("A", "pb"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a split class per extra module its parts sit in`() {
        val problem = problem {
            group("a") { group("pa") { atoms("B", "B#2") } }
            group("v") { group("pv") { atoms("V") } }
            edge("B#2", "V")
        }.copy(splits = ClassSplits(2, mapOf("B" to listOf("B", "B#2")), scope = mapOf("B" to 3)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, classSplitWeight = 500.0,
            splitScopeWeight = 20.0))

        // The split itself, and the three classes it makes change.
        assertEquals(0.0, layout.total)
        assertEquals(560.0, layout.delta(Relocate.atom("B#2", "pv")))
        layout.apply(Relocate.atom("B#2", "pv"))
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(-560.0, layout.delta(Relocate.atom("B", "pv")))
    }

    @Test
    fun `leaves a module's test uses out of what its applications drag`() {
        // The application app depends on lib; lib's tests use V in the big module v. At runtime app gets lib only.
        val problem = problem {
            group("app") { group("pa") { atoms("A") } }
            group("lib") { group("pl") { atoms("L") } }
            group("v") { group("pv") { atoms("V", "W", "Z") } }
            edge("A", "L")
        }.copy(applications = Applications(2, setOf("app")), externalUses = listOf(ExternalUse("lib", "V", test = true)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, draggedWeight = 1.0))

        assertEquals(1.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // The same use by lib's main code would drag v in.
        val runtime = Layout(problem.copy(externalUses = listOf(ExternalUse("lib", "V"))), StructureCost(levelBase = 10.0, lambda = 0.0,
            nodeWeight = 0.0, modularityWeight = 0.0, draggedWeight = 1.0))
        assertEquals(4.0, runtime.total)
        layout.apply(Relocate.atom("W", "pl"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `breaks the total down by term, the applications' terms also per application`() {
        val problem = problem {
            group("pub") { group("pp") { atoms("P") } }
            group("priv") { group("pv") { atoms("Q") } }
            group("x") { group("px") { atoms("X") } }
            group("o") { group("po") { atoms("O") } }
            edge("O", "X")
            edge("X", "Q")
        }.copy(applications = Applications(2, setOf("o"), consumerModules = mapOf("o" to setOf("pub", "x", "o"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.5, consumerOutsideWeight = 10.0, dependencyWeight = 7.0))

        val breakdown = layout.breakdown()
        assertTrue(abs(breakdown.filterKeys { ' ' !in it }.values.sum() - layout.total) < 1e-6, breakdown.toString())
        assertEquals(10.0, breakdown["consumerOutside o"])
        assertEquals(breakdown["consumerOutside"], breakdown["consumerOutside o"])
    }

    @Test
    fun `leaves another repository's dependencies on the target's vendor modules out of the vendor bounds`() {
        // X (the other repository's module x) uses V in acme's module v: not a crossing; A (core, the target's) using V is.
        val problem = problem {
            group("a") { group("pa") { atoms("A") } }
            group("v") { group("pv") { atoms("V") } }
            group("x") { group("px") { atoms("X") } }
            edge("A", "V")
            edge("X", "V")
        }.copy(
            labels = Labels(2, atomLabels = mapOf("V" to setOf("acme")), groupLabels = mapOf("v" to setOf("acme"))),
            repositories = Repositories(2, home = mapOf("X" to "other"), groupRepository = mapOf("x" to "other")),
        )
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            crossingArcWeight = 100.0))

        assertEquals(100.0, layout.total)
        // X in a new module stays the other repository's: still no crossing.
        assertEquals(0.0, layout.delta(Relocate(setOf("X"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `prices another repository's application as a consumer of its own modules and the published ones`() {
        // The other repository's application o uses X (its module x), which uses P in the target's published pub.
        // P moving into priv (unpublished) puts priv's two classes outside o's reach; into the target's application,
        // o gets that application too.
        val problem = problem {
            group("pub") { group("pp") { atoms("P") } }
            group("priv") { group("pv") { atoms("Q") } }
            group("app") { group("pa") { atoms("E") } }
            group("x") { group("px") { atoms("X") } }
            group("o") { group("po") { atoms("O") } }
            edge("O", "X")
            edge("X", "P")
        }.copy(applications = Applications(2, setOf("app", "o"), consumerModules = mapOf("o" to setOf("pub", "x", "o"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            consumerOutsideWeight = 10.0, consumerApplicationWeight = 1000.0))

        assertEquals(0.0, layout.total)
        assertEquals(20.0, layout.delta(Relocate.atom("P", "pv")))
        assertEquals(1020.0, layout.delta(Relocate.atom("P", "pa")))
        layout.apply(Relocate.atom("P", "pv"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each module a move creates`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") }; group("p2") { atoms("B") } }
        }
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            newModuleWeight = 50.0))

        assertEquals(0.0, layout.total)
        // p2 splits off into a module of its own.
        val split = Relocate(setOf("p2"), 1, Target.New(Target.Existing(ROOT)))
        assertEquals(50.0, layout.delta(split))
        layout.apply(split)
        assertEquals(50.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each module dependency on a cycle (D148, PY8)`() {
        // m1 ⇄ m2 (A ⇄ B), m3 → m1 (C → A): two of the three module dependencies are on the cycle.
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("B") } }
            group("m3") { group("p3") { atoms("C") } }
            edge("A", "B")
            edge("B", "A")
            edge("C", "A")
            acyclicAt("module", tolerateExisting = true)
        }
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            cycleWeight = 10.0))

        assertEquals(20.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(20.0, layout.breakdown().getValue("cycle"))
        // B joining A dissolves the cycle; C joining B instead adds a module dependency, but not one on the cycle.
        assertEquals(-20.0, layout.delta(Relocate.atom("B", "p1")))
        assertEquals(0.0, layout.delta(Relocate.atom("C", "p2")))
        layout.apply(Relocate.atom("B", "p1"))
        assertEquals(0.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each reference going up the layer order, a split-off module keeping its layer (DM6, D153)`() {
        // m1 is the ground (layer 0), m2 and m3 above it (layer 1), m4 in no layer: above them all. Up: A → C (3),
        // B → D (4), C → E (1). C → A and E → A go down, D → C stays in its layer: free.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            group("m3") { group("p3") { atoms("D") } }
            group("m4") { group("p4") { atoms("E") } }
            edge("A", "C", weight = 3)
            edge("C", "A", weight = 2)
            edge("D", "C")
            edge("B", "D", weight = 4)
            edge("C", "E")
            edge("E", "A")
        }.copy(layers = Layers(2, mapOf("m1" to 0, "m2" to 1, "m3" to 1)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            upwardWeight = 5.0))

        assertEquals(40.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(40.0, layout.breakdown().getValue("upward"))
        // C into the ground: A → C inside m1 (-15), D → C now down, but C → E now goes up from the ground: still 5.
        assertEquals(-15.0, layout.delta(Relocate.atom("C", "p1")))
        // A into the unlayered m4 escapes nothing: A → C now goes down from the top (-15), but C → A now goes up to it (+10).
        assertEquals(-5.0, layout.delta(Relocate.atom("A", "p4")))
        // C's package split off into a module of its own keeps m2's layer: A → C still goes up.
        assertEquals(0.0, layout.delta(Relocate(setOf("p2"), 1, Target.New(Target.Existing(ROOT)))))
        layout.apply(Relocate.atom("B", "p2"))
        assertEquals(20.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each file outside the module it started in, a move back free (D155)`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") }; group("p2") { atoms("C") } }
            group("m2") { group("p3") { atoms("D") } }
        }
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            displacedWeight = 7.0))

        assertEquals(0.0, layout.total)
        // Within its module, a file is not displaced; into another module it is.
        assertEquals(0.0, layout.delta(Relocate.atom("A", "p2")))
        assertEquals(7.0, layout.delta(Relocate.atom("A", "p3")))
        // A package of two files into m2: both displaced.
        assertEquals(14.0, layout.delta(Relocate(setOf("p1"), 1, Target.Existing("m2"))))
        layout.apply(Relocate.atom("A", "p3"))
        assertEquals(7.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // Onwards to a new module: still one file displaced; back home: none.
        assertEquals(0.0, layout.delta(Relocate(setOf("A"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
        assertEquals(-7.0, layout.delta(Relocate.atom("A", "p1")))
    }

    @Test
    fun `in a one-module build the packages are the unit, where displaced files and cycles count (M12)`() {
        // One module, three packages: p1 ⇄ p2 (A ⇄ C), p3 → p1 (D → A). With the unit at packages, two of the three
        // package dependencies are on a cycle, and a file leaving its package is displaced.
        val problem = problem {
            group("m1") {
                group("p1") { atoms("A", "B") }
                group("p2") { atoms("C") }
                group("p3") { atoms("D") }
            }
            edge("A", "C")
            edge("C", "A")
            edge("D", "A")
            acyclicAt("module", tolerateExisting = true)
        }.copy(unitLevel = 1)
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            cycleWeight = 10.0, displacedWeight = 7.0))

        assertEquals(20.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(20.0, layout.breakdown().getValue("cycle"))
        // C joining A: the cycle dissolves (-20), one file displaced (+7).
        assertEquals(-13.0, layout.delta(Relocate.atom("C", "p1")))
        // B into p3: displaced, no cycle changes.
        assertEquals(7.0, layout.delta(Relocate.atom("B", "p3")))
        layout.apply(Relocate.atom("C", "p1"))
        assertEquals(7.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // Without the unit, the module level counts: nothing is displaced and the one module has no cycle.
        assertEquals(0.0, Layout(problem.copy(unitLevel = null), StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0,
            modularityWeight = 0.0, cycleWeight = 10.0, displacedWeight = 7.0)).total)
    }

    @Test
    fun `charges each file in a higher listed layer than it started in (D160)`() {
        // m1 is the ground (layer 0), m2 and m3 above it (layer 1), m4 in no layer.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            group("m3") { group("p3") { atoms("D") } }
            group("m4") { group("p4") { atoms("E") } }
        }.copy(layers = Layers(2, mapOf("m1" to 0, "m2" to 1, "m3" to 1)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            liftedWeight = 50.0))

        assertEquals(0.0, layout.total)
        // Up a layer: lifted. Across a layer, down, or into a plugin (no layer): not. A file starting in no layer: never.
        assertEquals(50.0, layout.delta(Relocate.atom("A", "p2")))
        assertEquals(0.0, layout.delta(Relocate.atom("C", "p3")))
        assertEquals(0.0, layout.delta(Relocate.atom("C", "p1")))
        assertEquals(0.0, layout.delta(Relocate.atom("A", "p4")))
        assertEquals(0.0, layout.delta(Relocate.atom("E", "p1")))
        // Both ground files up: two lifts.
        assertEquals(100.0, layout.delta(Relocate(setOf("p1"), 1, Target.Existing("m3"))))
        layout.apply(Relocate.atom("A", "p2"))
        assertEquals(50.0, layout.total)
        assertEquals(50.0, layout.breakdown().getValue("lifted"))
        assertEquals(layout.costFromScratch(), layout.total)
        // Onwards into a new module, which keeps m2's layer: still lifted; back home: free.
        assertEquals(0.0, layout.delta(Relocate(setOf("A"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
        assertEquals(-50.0, layout.delta(Relocate.atom("A", "p1")))
    }

    @Test
    fun `charges each file in a group forbidding one of its imports, once per file (M10)`() {
        // p2 forbids org.gradle: C there uses it (one file, however many uses); A uses it too but sits in p1.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") }; group("p2") { atoms("C") } }
        }.copy(forbiddenImports = ForbiddenImports(1, mapOf("p2" to setOf("org.gradle")),
            mapOf("A" to setOf("org.gradle"), "C" to setOf("org.gradle", "kotlin.text.Regex"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            forbiddenImportWeight = 7.0))

        assertEquals(7.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(7.0, layout.breakdown().getValue("forbiddenImport"))
        // A into p2: a second file there; B (no such import) into p2: free; C out: free of it.
        assertEquals(7.0, layout.delta(Relocate.atom("A", "p2")))
        assertEquals(0.0, layout.delta(Relocate.atom("B", "p2")))
        assertEquals(-7.0, layout.delta(Relocate.atom("C", "p1")))
        layout.apply(Relocate.atom("A", "p2"))
        assertEquals(14.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // A new package forbids nothing.
        assertEquals(-7.0, layout.delta(Relocate(setOf("A"), 0, Target.New(Target.Existing("m1")))))
    }

    @Test
    fun `charges each class reading or writing a table from outside its entity's module, the home moving with the entity (ED1c)`() {
        // Table t, entity E in m1. W (m2) writes it, Q (m3) reads it, R (m1, beside E) writes it.
        val problem = problem {
            group("m1") { group("p1") { atoms("E", "R") } }
            group("m2") { group("p2") { atoms("W") } }
            group("m3") { group("p3") { atoms("Q") } }
        }.copy(resourceEffects = ResourceEffects(2, mapOf("t" to "E"),
            mapOf("W" to mapOf("t" to true), "Q" to mapOf("t" to false), "R" to mapOf("t" to true))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            effectReadWeight = 10.0, effectWriteWeight = 20.0))

        // W's crossing write 20, Q's crossing read 10.
        assertEquals(30.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(20.0, layout.breakdown().getValue("effectWrite"))
        assertEquals(10.0, layout.breakdown().getValue("effectRead"))
        // The writer joining the home: -20; the reader: -10.
        assertEquals(-20.0, layout.delta(Relocate.atom("W", "p1")))
        assertEquals(-10.0, layout.delta(Relocate.atom("Q", "p1")))
        // The entity into m2: W stops crossing, R starts (a write), Q still crosses: 0.
        assertEquals(0.0, layout.delta(Relocate.atom("E", "p2")))
        // The entity into m3: Q stops, R starts: +10.
        layout.apply(Relocate.atom("E", "p3"))
        assertEquals(40.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `keeps the incremental table effects equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 20,
            crossEdges = 3).problem
        val atoms = planted.atoms.keys.toList()
        val entity = mapOf("t1" to atoms[0], "t2" to atoms[5], "t3" to "missing")
        val effects = atoms.withIndex().filter { it.index % 2 == 1 }.associate { (i, atom) ->
            atom to mapOf("t1" to (i % 3 == 0), "t2" to (i % 5 == 0), "t3" to true)
        }
        val layout = Layout(planted.copy(resourceEffects = ResourceEffects(2, entity, effects)),
            StructureCost(effectReadWeight = 3.0, effectWriteWeight = 7.0))
        val random = Random(21)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental forbidden imports equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 18,
            crossEdges = 3).problem
        val packages = planted.groups.filter { it.level == 1 }.map { it.id }
        val forbidden = planted.copy(forbiddenImports = ForbiddenImports(1, packages.take(4).associateWith { setOf("x") },
            planted.atoms.keys.filterIndexed { i, _ -> i % 3 == 0 }.associateWith { setOf("x") }))
        val layout = Layout(forbidden, StructureCost(forbiddenImportWeight = 13.0))
        val random = Random(19)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental lifted files equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 16,
            crossEdges = 3).problem
        val layered = planted.copy(layers = Layers(2, mapOf("m0" to 0, "m1" to 1)))
        val layout = Layout(layered, StructureCost(liftedWeight = 11.0))
        val random = Random(17)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental displaced files equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 14,
            crossEdges = 3).problem
        val layout = Layout(planted, StructureCost(displacedWeight = 9.0))
        val random = Random(15)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental upward references equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 12,
            crossEdges = 3).problem
        val layered = planted.copy(layers = Layers(2, mapOf("m0" to 0, "m1" to 1, "m2" to 2)))
        val layout = Layout(layered, StructureCost(upwardWeight = 7.0))
        val random = Random(13)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `charges each module a task touches beyond its first`() {
        // Task T1 changed A (m1) and B, C (m2): 2 modules, 1 beyond the first. T2 changed only C.
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("B", "C") } }
        }.copy(features = Features(2, mapOf("T1" to setOf("A", "B", "C"), "T2" to setOf("C"))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            featureScatterWeight = 10.0))

        assertEquals(10.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(-10.0, layout.delta(Relocate.atom("A", "p2")))
        // B alone to m1 leaves T1 in both modules still.
        assertEquals(0.0, layout.delta(Relocate.atom("B", "p1")))
        layout.apply(Relocate.atom("A", "p2"))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges each commit that changed two classes now in different modules`() {
        // A and B changed together 3 times, but sit in m1 and m2; B and C (both in m2) 5 times.
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            group("m2") { group("p2") { atoms("B", "C") } }
        }.copy(coChanges = CoChanges(2, mapOf(("A" to "B") to 3.0, ("B" to "C") to 5.0)))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            coChangeWeight = 10.0))

        assertEquals(30.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // A joins B: nothing split. B alone to m1 would split B from C (5) and join it to A: +20.
        assertEquals(-30.0, layout.delta(Relocate.atom("A", "p2")))
        assertEquals(20.0, layout.delta(Relocate.atom("B", "p1")))
        // Both B and C to m1: all three together.
        assertEquals(-30.0, layout.delta(Relocate(setOf("B", "C"), 0, Target.Existing("p1"))))
        layout.apply(Relocate(setOf("B", "C"), 0, Target.Existing("p1")))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a module the changes made by teams other than its main one`() {
        // m1 holds A (alpha 5 commits) and B (beta 2); m2 holds C (beta 4). m1's main team is alpha: beta's 2 cost.
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
        }.copy(teams = Teams(2, mapOf("A" to mapOf("alpha" to 5.0), "B" to mapOf("beta" to 2.0), "C" to mapOf("beta" to 4.0))))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            teamWeight = 10.0))

        assertEquals(20.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        // B joins beta's m2: no module is touched by a second team.
        assertEquals(-20.0, layout.delta(Relocate.atom("B", "p2")))
    }

    @Test
    fun `charges nothing for an application packaging another`() {
        // lambda packages svc (another runtime) and depends on it whole; svc holds a controller C.
        val problem = problem {
            group("svc") { group("ps") { atoms("S", "C") } }
            group("lambda") { group("pl") { atoms("H") } }
            edge("H", "S")
        }
        val apps = Applications(2, setOf("svc", "lambda"), entryPoints = setOf("C"))
        val cost = StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            applicationArcWeight = 1000.0, foreignEntryWeight = 50.0)

        assertEquals(1050.0, Layout(problem.copy(applications = apps), cost).total)
        val wrapped = Layout(problem.copy(applications = apps.copy(wraps = setOf("lambda" to "svc"))), cost)
        assertEquals(0.0, wrapped.total)
        assertEquals(wrapped.costFromScratch(), wrapped.total)
    }

    @Test
    fun `keeps a wrapper depending on what it wraps, whatever its code refers to`() {
        // lambda wraps svc; its only reference to svc is H → S. svc depends on lib (2 classes).
        val problem = problem {
            group("svc") { group("ps") { atoms("S", "T") } }
            group("lambda") { group("pl") { atoms("H") } }
            group("lib") { group("pb") { atoms("L1", "L2") } }
            edge("H", "S")
            edge("T", "L1")
        }.copy(applications = Applications(2, setOf("svc", "lambda"), wraps = setOf("lambda" to "svc")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0,
            draggedWeight = 10.0))

        // svc and lambda each drag lib's 2 classes.
        assertEquals(40.0, layout.total)
        // S moving into lambda cuts lambda's reference to svc, yet lambda still runs all of svc: nothing saved.
        assertEquals(0.0, layout.delta(Relocate.atom("S", "pl")))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges every atom and non-empty group`() {
        // Edges 3010; atoms 3 × 1; p1, p2: 10 each; m1, m2: 100 each; the root 1000.
        assertEquals(4233.0, Layout(twoModules, cost(nodeWeight = 1.0)).total)
    }

    @Test
    fun `costs nothing for an edge inside one atom`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A") } }
            edge("A.foo", "A.bar", weight = 5)
        }

        assertEquals(0.0, Layout(problem, cost(lambda = 1.0)).total)
    }

    @Test
    fun `creates a new group as a target and removes a group the move empties`() {
        val layout = Layout(twoModules, cost(nodeWeight = 1.0))

        val move = layout.apply(Relocate(setOf("C"), 0, Target.New(Target.Existing("m1"))))

        assertEquals(listOf("new-1"), move.created)
        assertEquals(listOf("m2", "p2"), move.removed)
        assertEquals(Group("new-1", 1, "m1"), layout.groups().last())
        // Edges: A → B 10, A → C inside m1: 100 × 3; atoms 3; p1, new-1: 20; m1: 100; the root: 1000.
        assertEquals(1433.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `moves a whole group with its atoms`() {
        val layout = Layout(twoModules, cost())

        layout.apply(Relocate(setOf("p2"), 1, Target.Existing("m1")))

        assertEquals("m1", layout.parentOfGroup("p2"))
        // A → C now meets in m1: 100 × 3.
        assertEquals(310.0, layout.total)
    }

    @Test
    fun `keeps the incremental cost equal to the cost from scratch`() {
        val problem = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 1)
            .problem
        val layout = Layout(problem, StructureCost())
        val random = Random(2)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental joined cost equal to the cost from scratch`() {
        val problem = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 3)
            .problem
        val layout = Layout(problem, StructureCost(edgeWeight = 1.0, sizeMeasure = SizeMeasure.JOINED))
        val random = Random(4)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `keeps the incremental modularity equal to the cost from scratch`() {
        val problem = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 5,
            crossEdges = 3, sizeSpread = 2).problem
        val layout = Layout(problem, StructureCost(modularityWeight = 1.0, modularityBase = 2.0))
        val random = Random(6)

        repeat(300) {
            layout.apply(randomMove(layout, random) ?: return@repeat)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }

    @Test
    fun `leaves the layout unchanged when computing a delta`() {
        val layout = Layout(twoModules, StructureCost())
        val total = layout.total
        val groups = layout.groups()

        layout.delta(Relocate(setOf("A", "B"), 0, Target.New(Target.New(Target.Existing(ROOT)))))

        assertEquals(total, layout.total)
        assertEquals(twoModules.atoms, layout.assignment())
        assertEquals(groups, layout.groups())
    }

    @Test
    fun `rejects an atom outside a level-1 group`() {
        assertThrows<IllegalArgumentException> {
            Problem(
                levels = listOf(Level("class", ExposureUnit.MEMBER), Level("package", ExposureUnit.ATOM),
                    Level("project", ExposureUnit.ATOM)),
                groups = listOf(Group(ROOT, 2, null), Group("p1", 1, ROOT)),
                atoms = mapOf("A" to ROOT),
                edges = emptyList(),
            )
        }
    }

    /** One of: an atom or two into a package, existing or new; a package into a module, existing or new. */
    private fun randomMove(layout: Layout, random: Random): Relocate? {
        val packages = layout.groupsAt(1)
        val modules = layout.groupsAt(2)
        return when (random.nextInt(4)) {
            0 -> Relocate(setOf(layout.atoms.random(random)), 0, Target.Existing(packages.random(random)))
            1 -> Relocate(layout.atoms.shuffled(random).take(2).toSet(), 0, Target.New(Target.Existing(modules.random(random))))
            2 -> Relocate(setOf(packages.random(random)), 1, Target.Existing(modules.random(random)))
            else -> Relocate(setOf(packages.random(random)), 1, Target.New(Target.Existing(ROOT)))
        }
    }

    @Test
    fun `prices a package split over modules, and keeps the counter equal to the cost from scratch (D185)`() {
        // Package p: A and B in :one, D in :two (split once); q: C and E in :one.
        val problem = problem(levels = listOf("class", "module", "project")) {
            group("one") { atoms("A", "B", "C", "E") }
            group("two") { atoms("D") }
        }.copy(splitPackages = SplitPackages(1, mapOf("A" to "p", "B" to "p", "C" to "q", "E" to "q", "D" to "p")))
        val layout = Layout(problem, StructureCost(levelBase = 10.0, lambda = 0.0, nodeWeight = 0.0, modularityWeight = 0.0, splitPackageWeight = 10.0))

        assertEquals(10.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
        assertEquals(0.0, layout.delta(Relocate.atom("A", "two")), "p stays split")
        assertEquals(10.0, layout.delta(Relocate.atom("C", "two")), "q splits too")
        assertEquals(-10.0, layout.delta(Relocate.atom("D", "one")), "p whole again")
        layout.apply(Relocate.atom("D", "one"))
        assertEquals(0.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }
}
