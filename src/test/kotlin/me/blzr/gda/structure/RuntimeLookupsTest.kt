package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Classes looking classes or beans up at runtime, from their references. */
class RuntimeLookupsTest {
    @Test
    fun `finds class loading and bean lookups, not other calls`() {
        val references = listOf(
            Reference("a.Loader", "load", "java.lang.Class", "forName", ReferenceKind.CALL),
            Reference("a.Finder", "find", "io.micronaut.context.BeanContext", "getBean", ReferenceKind.CALL),
            Reference("a.Starter", "start", "io.micronaut.context.ApplicationContext", "start", ReferenceKind.CALL),
            Reference("a.Plain", "run", "java.lang.Class", "getName", ReferenceKind.CALL),
        )

        assertEquals(setOf("a.Loader", "a.Finder"), RuntimeLookups.find(mapOf(":a" to Bytecode(emptySet(), references))))
    }
}
