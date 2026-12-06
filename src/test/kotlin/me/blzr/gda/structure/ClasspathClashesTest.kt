package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Classpath clashes (B2). */
class ClasspathClashesTest {
    private fun jar(dir: File, name: String, vararg entries: Pair<String, String>) = File(dir, "$name.jar").also { file ->
        ZipOutputStream(file.outputStream()).use { zip -> for ((e, content) in entries) { zip.putNextEntry(ZipEntry(e)); zip.write(content.toByteArray()); zip.closeEntry() } }
    }

    @Test
    fun `finds a class two jars hold, telling equal copies from differing ones`(@TempDir dir: File) {
        val app = ProjectInfo(
            ":app", emptyList(), emptyMap(), deployable = true,
            runtimeArtifacts = mapOf(
                "module:g:api:1" to jar(dir, "api", "x/Api.class" to "v1", "x/Same.class" to "s", "module-info.class" to "m"),
                "module:h:api-renamed:2" to jar(dir, "renamed", "x/Api.class" to "v2", "x/Same.class" to "s", "module-info.class" to "m"),
                "module:g:other:1" to jar(dir, "other", "y/Other.class" to "o"),
            ),
        )
        val clash = ClasspathClashes.find(listOf(app)).single()
        assertEquals(Triple("g:api", "h:api-renamed", 2), Triple(clash.first, clash.second, clash.classes))
        assertEquals(1, clash.differing)
        assertEquals("x.Api", clash.example)
        assertTrue("| `g:api` | `h:api-renamed` | 2 | 1 | `x.Api` | :app |" in ClasspathClashes.section(listOf(clash)))
    }
}
