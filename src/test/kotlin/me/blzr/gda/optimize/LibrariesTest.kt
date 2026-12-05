package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.random.Random

/** The library term (D046): a module pays for the size of the libraries its classes need, transitively. */
class LibrariesTest {
    private val levelsOnly = StructureCost(levelBase = 10.0, sizeBase = 1.0, lambda = 0.0, nodeWeight = 0.0, edgeWeight = 0.0,
        modularityWeight = 0.0)

    /** Light L needs a small `util` (10 classes); H needs `spring` (5 000), which needs `util` too. */
    private fun twoModules(processors: Map<String, Set<String>> = emptyMap()) = problem {
        group("light") { group("pl") { atoms("L") } }
        group("heavy") { group("ph") { atoms("H") } }
        edge("L", "H")
    }.copy(libraries = Libraries(
        level = 2,
        atomArtifacts = mapOf("L" to setOf("util"), "H" to setOf("spring")),
        size = mapOf("util" to 10, "spring" to 5_000),
        dependsOn = mapOf("spring" to setOf("util")),
        atomProcessors = mapOf("H" to setOf("inject")),
        groupProcessors = processors,
    ))

    @Test
    fun `charges each module the classes of its libraries' closure`() {
        val layout = Layout(twoModules(), levelsOnly.copy(libraryWeight = 1.0))

        // light: util 10; heavy: spring 5 000 + util 10.
        assertEquals(5020.0, layout.total)
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `makes a light module pay for what a heavy class drags in`() {
        val layout = Layout(twoModules(), levelsOnly.copy(libraryWeight = 1.0))

        // H joins light: light now needs spring and util (5 010), heavy is empty and pays nothing.
        val delta = layout.delta(Relocate.atom("H", "pl"))

        assertEquals(5010.0 - 5020.0, delta)
    }

    @Test
    fun `charges only what a module would have to add to its own classpath`() {
        val base = twoModules()
        val problem = base.copy(libraries = base.libraries!!.copy(
            groupProvides = mapOf("light" to setOf("util"), "heavy" to setOf("spring", "util")),
        ))
        val layout = Layout(problem, levelsOnly.copy(libraryWeight = 1.0))

        // Both compile today: nothing missing.
        assertEquals(0.0, layout.total)
        // L joining heavy brings nothing new; H joining light needs spring added: 5 000.
        assertEquals(0.0, layout.delta(Relocate.atom("L", "ph")))
        assertEquals(5000.0, layout.delta(Relocate.atom("H", "pl")))
        // A new module starts with its classes' former classpath.
        assertEquals(0.0, layout.delta(Relocate(setOf("H"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
        assertEquals(layout.costFromScratch(), layout.total)
    }

    @Test
    fun `charges a processor a module needs but doesn't declare`() {
        val declared = mapOf("light" to emptySet<String>(), "heavy" to setOf("inject"))
        val layout = Layout(twoModules(declared), levelsOnly.copy(processorWeight = 700.0))

        assertEquals(0.0, layout.total)
        // H, needing the inject processor, moves into light, which doesn't declare it.
        assertEquals(700.0, layout.delta(Relocate.atom("H", "pl")))
        // A module a move creates lacks nothing: whoever creates it configures it.
        assertEquals(0.0, layout.delta(Relocate(setOf("H"), 0, Target.New(Target.New(Target.Existing(ROOT))))))
    }

    @Test
    fun `keeps the incremental library cost equal to the cost from scratch`() {
        val planted = PlantedPartition(modules = 3, packagesPerModule = 3, atomsPerPackage = 4, scrambled = 6, seed = 12,
            crossEdges = 3).problem
        val random = Random(13)
        val libraries = listOf("a", "b", "c", "d", "e")
        val withLibraries = planted.copy(libraries = Libraries(
            level = 2,
            atomArtifacts = planted.atoms.keys.associateWith { libraries.shuffled(random).take(random.nextInt(3)).toSet() },
            size = libraries.associateWith { random.nextInt(1, 500) },
            dependsOn = mapOf("a" to setOf("b"), "b" to setOf("c"), "d" to setOf("a", "e")),
            atomProcessors = planted.atoms.keys.filter { random.nextBoolean() }.associateWith { setOf("p") },
            groupProcessors = mapOf("m0" to setOf("p"), "m1" to emptySet(), "m2" to emptySet()),
            groupProvides = mapOf("m0" to setOf("a", "b"), "m1" to setOf("e"), "m2" to emptySet()),
        ))
        val layout = Layout(withLibraries, StructureCost(libraryWeight = 0.3, processorWeight = 50.0))
        val packages = { layout.groupsAt(1) }

        repeat(300) {
            val move = when (random.nextInt(3)) {
                0 -> Relocate.atom(layout.atoms.random(random), packages().random(random))
                1 -> Relocate(setOf(packages().random(random)), 1, Target.Existing(layout.groupsAt(2).random(random)))
                else -> Relocate(setOf(layout.atoms.random(random)), 0, Target.New(Target.Existing(layout.groupsAt(2).random(random))))
            }
            layout.apply(move)
            assertEquals(layout.costFromScratch(), layout.total, 1e-9 * abs(layout.total))
        }
    }
}
