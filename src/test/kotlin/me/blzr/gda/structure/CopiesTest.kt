package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Copies of a target's source files in another project, found and compared from the sources alone. */
class CopiesTest {
    @TempDir
    lateinit var dir: File

    private fun write(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    @Test
    fun `finds files at the same source path and counts the lines that differ, comments and blank lines aside`() {
        write("target/lib/src/main/kotlin/com/x/Same.kt", "package com.x\n\n// ours\ninterface Same { val id: Int }\n")
        write("other/core/src/main/kotlin/com/x/Same.kt", "package com.x\n/* theirs */\ninterface Same { val id: Int }\n")
        write("target/lib/src/main/kotlin/com/x/Moved.kt", "package com.x\nclass Moved(val a: Int)\n")
        write("other/core/src/main/kotlin/com/x/Moved.kt", "package com.x\nclass Moved(val a: Int, val b: Int)\n")
        write("other/core/src/main/kotlin/com/x/Theirs.kt", "package com.x\nclass Theirs\n")
        write("other/core/build/src/main/kotlin/com/x/Generated.kt", "package com.x\nclass Same\n")
        write("other/core/src/test/kotlin/com/x/Same.kt", "package com.x\nclass SameTest\n")

        val copies = Copies.find(File(dir, "target"), File(dir, "other"))

        assertEquals(listOf("com/x/Same.kt" to 0, "com/x/Moved.kt" to 2), copies.map { it.key to it.differing })
    }

    @Test
    fun `labels each copy by what to do with it`() {
        val copies = listOf(
            Copies.Copy("a/Pub.kt", emptyList(), emptyList(), 0),
            Copies.Copy("a/Priv.kt", emptyList(), emptyList(), 0),
            Copies.Copy("a/Clash.kt", emptyList(), emptyList(), 5),
        )
        val modules = mapOf("a/Pub.kt" to ":shared", "a/Priv.kt" to ":domain", "a/Clash.kt" to ":shared")

        val section = Copies.section("other", copies, modules::get, setOf(":shared"))

        assertEquals(true, "| a/Pub.kt | :shared | 0 | identical: delete the copy |" in section)
        assertEquals(true, "| a/Priv.kt | :domain | 0 | identical: publish, then delete the copy |" in section)
        assertEquals(true, "| a/Clash.kt | :shared | 5 | **clash**: diverged, on other's classpath |" in section)
    }

    @Test
    fun `finds copies inside one build, across its modules`() {
        write("proj/a/src/main/kotlin/com/x/Dto.kt", "package com.x\nclass Dto(val a: Int)\n")
        write("proj/b/src/main/kotlin/com/x/Dto.kt", "package com.x\n// copied\nclass Dto(val a: Int)\n")
        write("proj/b/src/main/kotlin/com/x/Only.kt", "package com.x\nclass Only\n")

        val copies = Copies.within(File(dir, "proj"))

        assertEquals(listOf("com/x/Dto.kt" to 0), copies.map { it.first to it.second.second })
        assertEquals(true, "| com/x/Dto.kt | a, b | 0 |" in Copies.withinSection(copies, File(dir, "proj")))
    }
}
