package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Constants declared in several places (Q36). */
class ConstantsTest {
    private val texts = mapOf(
        "a:x/A.kt" to "object A {\n  const val TIMEOUT = 30\n  const val BUCKET = \"shop-files-bucket\"\n  const val MODE = \"fast\"\n  const val CALC = 2 * 3\n}",
        "b:y/B.kt" to "object B {\n  const val TIMEOUT: Int = 30\n  const val MODE = \"slow\"\n  const val FILES_BUCKET = \"shop-files-bucket\"\n}",
        "c:z/C.java" to "class C { public static final int TIMEOUT = 30; }",
    )

    @Test
    fun `finds duplicates, conflicting values and one value under several names`() {
        val declarations = Constants.read(texts)
        assertEquals(false, declarations.any { it.name == "CALC" }, "expressions are skipped")
        val names = Constants.byName(declarations)
        assertEquals(mapOf("30" to listOf("a:x/A.kt", "b:y/B.kt", "c:z/C.java")), names.single { it.name == "TIMEOUT" }.values)
        assertEquals(setOf("\"fast\"", "\"slow\""), names.single { it.name == "MODE" }.values.keys)
        assertEquals(setOf("BUCKET", "FILES_BUCKET"), Constants.byValue(declarations).getValue("\"shop-files-bucket\"").keys)
        val section = Constants.section(declarations)
        assertTrue("| `TIMEOUT` | `30` | a `A.kt`, b `B.kt`, c `C.java` |" in section, section)
    }
}
