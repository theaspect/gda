package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** External libraries' weight per application (L1). */
class LibraryWeightTest {
    private fun jar(dir: File, name: String, bytes: Int): File = File(dir, "$name.jar").also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("x/$name/Thing.class"))
            zip.write(ByteArray(bytes))
            zip.closeEntry()
        }
    }

    private fun call(from: String, to: String) = Reference(from, "run", to, "go", ReferenceKind.CALL)

    @Test
    fun `weighs what an application carries against what its code needs`(@TempDir dir: File) {
        val app = ProjectInfo(
            ":app", emptyList(), emptyMap(), deployable = true,
            runtimeArtifacts = mapOf(
                "module:g:used:1" to jar(dir, "used", 1_000),
                "module:g:heavy:1" to jar(dir, "heavy", 50_000),
                "module:g:none:1" to jar(dir, "none", 3_000),
            ),
        )
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("app.Main"), listOf(call("app.Main", "lib.Used"))),
            ":lib" to Bytecode(setOf("lib.Used", "lib.Trainer"), listOf(call("lib.Used", "ext.Used"), call("lib.Trainer", "ext.Heavy"))),
        )
        val result = LibraryWeight.analyze(
            listOf(app, ProjectInfo(":lib", emptyList(), emptyMap())), bytecode, mapOf(":app" to setOf(":lib")),
            mapOf("ext.Used" to "module:g:used:1", "ext.Heavy" to "module:g:heavy:1"), emptyMap(), EntryPoints(),
        )
        val weighed = result.apps.single()
        assertEquals(setOf("g:used"), weighed.needs)
        assertEquals(setOf("g:heavy", "g:none"), weighed.unneeded.keys)
        val heavy = result.proposals.first()
        assertEquals("g:heavy", heavy.library)
        assertEquals(mapOf(":lib" to sortedSetOf("lib.Trainer")), heavy.users)
        assertEquals(emptyMap<String, Set<String>>(), result.proposals.single { it.library == "g:none" }.users)
        assertEquals(mapOf("appLibraryMB" to 0.054, "appUnneededLibraryMB" to 0.05), LibraryWeight.metrics(result))
        val section = LibraryWeight.section(result, emptyList())
        assertTrue("| `g:heavy` | 0.1 MB | :app 0.1 MB | :lib: `Trainer` | move its users" in section, section)
        assertTrue("| `g:none` | 0.0 MB | :app 0.0 MB | no class | no class refers to it: check" in section, section)
    }

    @Test
    fun `finds a library another library's bytecode names`(@TempDir dir: File) {
        fun jarWith(name: String, entry: String, content: String) = File(dir, "$name.jar").also { file ->
            ZipOutputStream(file.outputStream()).use { zip -> zip.putNextEntry(ZipEntry(entry)); zip.write(content.toByteArray()); zip.closeEntry() }
        }
        val files = mapOf(
            "g:native" to jarWith("native", "org/example/native/Log.class", "x"),
            "g:checks" to jarWith("checks", "org/example/checks/Crc.class", "...org/example/native/Log..."),
            "g:plain" to jarWith("plain", "org/example/plain/P.class", "nothing"),
        )
        assertEquals("g:checks", LibraryWeight.referredBy("g:native", setOf("g:plain", "g:checks"), files))
        assertEquals(null, LibraryWeight.referredBy("g:native", setOf("g:plain"), files))
    }

    @Test
    fun `an entry point of a packaged module is reached`() {
        assertEquals(setOf(":app", ":lib", ":base"), LibraryWeight.packaged(":app", mapOf(":app" to setOf(":lib"), ":lib" to setOf(":base"))))
    }
}
