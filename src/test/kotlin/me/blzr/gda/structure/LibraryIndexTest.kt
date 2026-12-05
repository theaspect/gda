package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryIndexTest {
    @TempDir
    lateinit var dir: File

    private fun jar(name: String, vararg entries: String) = File(dir, name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { zip.putNextEntry(ZipEntry(it)); zip.closeEntry() } }
    }

    @Test
    fun `counts a library's top-level classes and knows which library holds each`() {
        val util = jar("util.jar", "com/u/A.class", "com/u/A\$Inner.class", "com/u/B.class", "META-INF/versions/9/com/u/A.class",
            "module-info.class", "com/u/readme.txt")
        val big = jar("big.jar", "org/b/X.class", "com/u/B.class")

        val index = LibraryIndex.read(mapOf("module:u:util:1" to util, "module:b:big:1" to big))

        assertEquals(mapOf("module:u:util:1" to 2, "module:b:big:1" to 2), index.size)
        assertEquals("module:u:util:1", index.classArtifact["com.u.A"])
        assertEquals("module:b:big:1", index.classArtifact["org.b.X"])
        // com.u.B is in both: the first library by id wins, deterministically.
        assertEquals("module:b:big:1", index.classArtifact["com.u.B"])
    }

    @Test
    fun `maps annotations to the processors they need`() {
        val needed = LibraryIndex.processorsFor(listOf("io.micronaut.data.annotation.MappedEntity"))

        assertEquals(setOf("io.micronaut:micronaut-inject-java", "io.micronaut.data:micronaut-data-processor"), needed)
        assertEquals(emptySet<String>(), LibraryIndex.processorsFor(listOf("kotlin.Metadata")))
    }
}
