package me.blzr.gda.structure

import me.blzr.gda.optimize.Layout
import me.blzr.gda.optimize.Relocate
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

class MoveChainTest {
    @Test
    fun `a move the next ones carry on names them and the net change (M9)`() {
        val problem = problem {
            group("m1") { group("p1") { atoms("A", "B") } }
            group("m2") { group("p2") { atoms("C") } }
            group("m3") { group("p3") { atoms("D") } }
        }
        val cost = StructureCost()
        val start = Layout(problem, cost)
        val startModules = problem.atoms.keys.associateWith { start.ancestorOf(it, 2) }
        val moves = listOf(Relocate.atom("A", "p2"), Relocate.atom("B", "p3"), Relocate.atom("A", "p3")).map(start::apply)

        val lines = MoveReport.chainLines(problem, cost, moves, startModules, 2)

        assertEquals(setOf(0, 2), lines.keys)
        assertEquals("Chain (M9): move 3 moves the same files on. Net, moves 1, 3 together: `A` m1 → m3. Judge the net change.", lines.getValue(0)[1])
        assertTrue(lines.getValue(2)[1].startsWith("Chain (M9): continues move 1."))
        // A file moved there and back: nothing moves.
        val back = Layout(problem, cost)
        val undone = listOf(Relocate.atom("A", "p3"), Relocate.atom("A", "p1")).map(back::apply)
        assertTrue("nothing moves" in MoveReport.chainLines(problem, cost, undone, startModules, 2).getValue(0)[1])
    }

    @Test
    fun `at package depth in one module the net compares packages (SB1)`() {
        val problem = problem {
            group("m1") {
                group("p1") { atoms("A", "B") }
                group("p2") { atoms("C") }
                group("p3") { atoms("D") }
            }
        }
        val cost = StructureCost()
        val start = Layout(problem, cost)
        val startPackages = problem.atoms.keys.associateWith { start.ancestorOf(it, 1) }
        val moves = listOf(Relocate.atom("A", "p2"), Relocate.atom("A", "p3")).map(start::apply)

        val line = MoveReport.chainLines(problem, cost, moves, startPackages, 1).getValue(0)[1]

        assertTrue("`A` p1 → p3" in line, line)
    }
}
