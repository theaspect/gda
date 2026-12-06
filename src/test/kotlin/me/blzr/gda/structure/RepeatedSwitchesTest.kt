package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

enum class Shade { RED, GREEN, BLUE, BLACK, WHITE }

/** The same cases over [Shade] in three places, one copy lacking a constant; and a two-constant comparison. */
class SwitchSample {
    fun price(s: Shade) = when (s) {
        Shade.RED -> 1
        Shade.GREEN -> 2
        Shade.BLUE, Shade.BLACK -> 3
        else -> 0
    }

    fun label(s: Shade?) = when (s) {
        Shade.RED, Shade.GREEN -> "warm"
        Shade.BLUE -> "cold"
        else -> "none"
    }

    fun known(s: Shade) = s in setOf(Shade.RED, Shade.GREEN, Shade.BLUE, Shade.BLACK)

    fun dark(s: Shade) = s == Shade.BLACK || s == Shade.BLUE
}

/** Repeated switches (F1). */
class RepeatedSwitchesTest {
    private fun node(cls: Class<*>) = ClassNode().also {
        ClassReader(cls.getResourceAsStream("/${cls.name.replace('.', '/')}.class")!!.readBytes()).accept(it, 0)
    }

    private val sample = SwitchSample::class.java.name
    private val shade = Shade::class.java.name
    private val reads = listOf(SwitchSample::class.java, Class.forName("$sample\$WhenMappings"), Shade::class.java).map { RepeatedSwitches.read(node(it)) }
    private val sites = RepeatedSwitches.resolve(reads)

    @Test
    fun `reads a when's cases through its mapping, and a set of constants`() {
        assertEquals(setOf(shade), reads.flatMap { it.enums }.toSet())
        assertEquals(
            setOf(
                RepeatedSwitches.Site(sample, "price", shade, RepeatedSwitches.Kind.SWITCH, setOf("RED", "GREEN", "BLUE", "BLACK")),
                RepeatedSwitches.Site(sample, "label", shade, RepeatedSwitches.Kind.SWITCH, setOf("RED", "GREEN", "BLUE")),
                RepeatedSwitches.Site(sample, "known", shade, RepeatedSwitches.Kind.LIST, setOf("RED", "GREEN", "BLUE", "BLACK")),
            ),
            // `dark` names two constants: a comparison, below the minimum.
            sites.filter { it.enum == shade }.toSet(),
        )
    }

    @Test
    fun `groups the copies and lists the drift`() {
        val groups = RepeatedSwitches.copies(sites, setOf(shade))
        assertEquals(1, groups.size)
        assertEquals(3, groups.single().sites.size)
        assertEquals(setOf("BLACK"), groups.single().drift)
        assertEquals(emptyList<RepeatedSwitches.Copies>(), RepeatedSwitches.copies(sites, emptySet()), "library enums don't count")
    }

    @Test
    fun `counts an enum's switches in different methods`() {
        assertEquals(listOf("price", "label"), RepeatedSwitches.switched(sites, setOf(shade)).single().sites.map { it.member })
    }

    @Test
    fun `reports the group with its places`() {
        val section = RepeatedSwitches.section(mapOf(":app" to Bytecode(setOf(sample, shade), emptyList(), enums = setOf(shade), switches = sites)))
        assertTrue("| `Shade` | 3 in 1 module(s) | 4 | `BLACK` |" in section, section)
        assertTrue("`SwitchSample.price` (switch of 4)" in section, section)
    }
}
