package me.blzr.gda.structure

import me.blzr.gda.optimize.problem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Public classes only their own module uses (K3). */
class ModuleLocalTest {
    @Test
    fun `reads a class's visibility from its declaration`() {
        assertTrue(ModuleLocal.declaredPublic("package a\n\nclass Helper\n", "Helper", java = false))
        assertTrue(ModuleLocal.declaredPublic("package a\n\ndata class Helper(val x: Int)\n", "Helper", java = false))
        assertFalse(ModuleLocal.declaredPublic("package a\n\ninternal class Helper\n", "Helper", java = false))
        assertFalse(ModuleLocal.declaredPublic("package a\n\nprivate object Helper\n", "Helper", java = false))
        assertTrue(ModuleLocal.declaredPublic("package a;\n\npublic final class Helper {}\n", "Helper", java = true))
        assertFalse(ModuleLocal.declaredPublic("package a;\n\nfinal class Helper {}\n", "Helper", java = true))
    }

    @Test
    fun `finds public classes no other module uses, entry points and internal ones aside`() {
        val p = problem {
            group("lib") { group("pl") { atoms("Api", "Helper", "Done", "Entry", "Root") } }
            group("app") { group("pa") { atoms("Main") } }
            edge("Main", "Api")
            edge("Api", "Helper")
            edge("Api", "Done")
            edge("Api", "Entry")
        }
        val sources = mapOf("Helper" to "class Helper", "Done" to "internal class Done", "Entry" to "class Entry", "Api" to "class Api")
        val found = ModuleLocal.find(p, { if (it == "Main") "app" else "lib" }, setOf("Entry")) { atom -> sources[atom]?.let { it to false } }

        assertEquals(listOf(ModuleLocal.Candidate("lib", "Helper")), found)
    }
}
