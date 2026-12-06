package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

/** A small helper class: one method, no supertype. */
class Greeting(private val name: String) {
    fun text() = "hello $name"
}

/** Small too, but implements an interface: a strategy, kept. */
class LoudGreeting : Comparable<LoudGreeting> {
    override fun compareTo(other: LoudGreeting) = 0
}

/** Value classes are types on purpose. */
@JvmInline
value class Handle(val raw: String)

/** Classes to inline (F3). */
class InlineClassesTest {
    private fun size(cls: Class<*>) = InlineClasses.read(ClassNode().also {
        ClassReader(cls.getResourceAsStream("/${cls.name.replace('.', '/')}.class")!!.readBytes()).accept(it, 0)
    })!!

    private val greeting = Greeting::class.java.name

    @Test
    fun `measures a class and whether it has a supertype`() {
        val read = size(Greeting::class.java)
        assertEquals(greeting to false, read.cls to read.extends)
        assertEquals(1, read.methods)
        assertTrue(read.instructions in 5..InlineClasses.MAX_INSTRUCTIONS, "$read")
        assertTrue(size(LoudGreeting::class.java).extends)
    }

    @Test
    fun `finds a small class with one user, across modules first`() {
        val handle = Handle::class.java.name
        val bytecode = mapOf(
            ":lib" to Bytecode(
                setOf(greeting, handle, LoudGreeting::class.java.name), emptyList(),
                annotations = mapOf(handle to setOf("kotlin.jvm.JvmInline")),
                sizes = listOf(size(Greeting::class.java), size(Handle::class.java), size(LoudGreeting::class.java)),
            ),
            ":app" to Bytecode(
                setOf("app.Main"),
                listOf(greeting, handle, LoudGreeting::class.java.name).map { Reference("app.Main", "run", it, "", ReferenceKind.CALL) },
            ),
        )
        assertEquals(listOf(greeting to "app.Main"), InlineClasses.find(bytecode).map { it.size.cls to it.user })
        val section = InlineClasses.section(bytecode)
        assertTrue("1, 1 of them used from another module" in section, section)
        assertTrue("| `Greeting` | :lib | 1 |" in section, section)
    }
}
