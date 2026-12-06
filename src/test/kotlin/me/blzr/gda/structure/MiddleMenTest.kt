package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

interface Shelf {
    fun get(id: String): Int
    fun put(id: String, value: Int)
    fun drop(id: String): Boolean
}

class Store : Shelf {
    override fun get(id: String) = id.length
    override fun put(id: String, value: Int) {}
    override fun drop(id: String) = true
}

/** Four forwarding methods of five, a getter of its own field not counted. */
class StoreFacade(private val store: Store, val owner: String) {
    fun get(id: String) = store.get(id)
    fun put(id: String, value: Int) = store.put(id, value)
    fun drop(id: String) = store.drop(id)
    fun count(id: String, value: Int) = store.put(id, value)
    fun title() = "shelf $owner"
}

/** Does work around its calls: not a middle man. */
class StoreUser(private val store: Store) {
    fun twice(id: String) = store.get(id) * 2
    fun putTrimmed(id: String) = store.put(id.trim(), 0)
    fun get(id: String) = store.get(id)
}

/** Kotlin's class delegation: an adapter on purpose. */
class DelegatingShelf(impl: Shelf) : Shelf by impl

/** Middle men (F2). */
class MiddleMenTest {
    private fun shape(cls: Class<*>) = MiddleMen.read(ClassNode().also {
        ClassReader(cls.getResourceAsStream("/${cls.name.replace('.', '/')}.class")!!.readBytes()).accept(it, 0)
    })

    private val store = Store::class.java.name

    @Test
    fun `counts the methods forwarding to each class`() {
        assertEquals(MiddleMen.Shape(StoreFacade::class.java.name, 5, mapOf(store to 4), implements = false), shape(StoreFacade::class.java))
        assertEquals(mapOf(store to 1), shape(StoreUser::class.java)?.forwarding)
        assertNull(shape(DelegatingShelf::class.java))
    }

    @Test
    fun `finds a class forwarding most of its methods to one delegate`() {
        val found = MiddleMen.find(listOfNotNull(shape(StoreFacade::class.java), shape(StoreUser::class.java)))
        assertEquals(listOf(StoreFacade::class.java.name to store), found.map { it.shape.cls to it.delegate })
        assertEquals(0.8, found.single().share)
    }

    @Test
    fun `reports whether the users' modules reach the delegate`() {
        val facade = StoreFacade::class.java.name
        val bytecode = mapOf(
            ":lib" to Bytecode(setOf(store), emptyList()),
            ":facade" to Bytecode(setOf(facade), emptyList(), middleMen = listOfNotNull(shape(StoreFacade::class.java))),
            ":app" to Bytecode(setOf("app.A"), listOf(Reference("app.A", "run", facade, "get", ReferenceKind.CALL))),
            ":web" to Bytecode(setOf("web.B"), listOf(Reference("web.B", "run", facade, "get", ReferenceKind.CALL))),
        )
        val section = MiddleMen.section(bytecode, mapOf(":facade" to setOf(":lib"), ":app" to setOf(":facade", ":lib"), ":web" to setOf(":facade")))
        assertTrue("| `StoreFacade` | :facade | `Store` | :lib | 4 of 5 | 2 | 1 / :web |" in section, section)
    }
}
