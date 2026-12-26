package me.blzr.gda

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * CI downloads the JDK itself (scripts/ci/corretto.sh), which `depbook audit` can't read: the pinned version must stay
 * inside the range depbook approved, so a pin that moves without a yes fails the build, not a later review.
 */
class CorrettoPinTest {
    private fun numbers(version: String) = version.split('.').map { it.toInt() }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }

    @Test
    fun `the JDK CI installs is inside the version range depbook approved`() {
        val pinned = Regex("""(?m)^VERSION=(\S+)""").find(File("scripts/ci/corretto.sh").readText())!!.groupValues[1]
        val decision = File(".depbook/decisions/generic/amazon-corretto-21.md").readText()
        assertTrue(Regex("""(?m)^status = "approved"""").containsMatchIn(decision), "the decision is approved")
        val range = Regex("""(?m)^versions = \["\[(\S+), (\S+)\)"]""").find(decision)!!
        val (low, high) = range.groupValues[1] to range.groupValues[2]

        assertTrue(compare(numbers(pinned), numbers(low)) >= 0 && compare(numbers(pinned), numbers(high)) < 0, "$pinned in [$low, $high)")
        assertEquals(2, Regex("""SHA256_(LINUX|WINDOWS)=[0-9a-f]{64}""").findAll(File("scripts/ci/corretto.sh").readText()).count(), "a checksum per system")
    }
}
