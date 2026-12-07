package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Alternative implementations side by side (Q75). */
class AlternativesTest {
    @TempDir
    lateinit var dir: File

    private fun ref(from: String, to: String) = Reference(from, "m", to, "x", ReferenceKind.CALL)

    @Test
    fun `finds a catalogue's alternatives used or carried, and candidates sharing a service interface`() {
        val groups = Alternatives.catalogue("# c\nhttp\tg:alpha*,g:beta,jdk:java.net.http\tnote\njson\tg:one,g:two\t\n")
        val bytecode = mapOf(
            ":app" to Bytecode(setOf("a.A", "a.B"), listOf(ref("a.A", "alpha.Client"), ref("a.B", "java.net.http.HttpClient"))),
            ":lib" to Bytecode(setOf("l.L"), listOf(ref("l.L", "alpha.Client"), ref("l.L", "one.Mapper"))),
        )
        val classArtifact = mapOf("alpha.Client" to "module:g:alpha-jvm:1.0", "one.Mapper" to "module:g:one:2.0")
        val runtime = mapOf(":app" to mapOf("g:alpha-jvm" to 3_000_000L, "g:beta" to 1_000_000L, "g:one" to 500L))

        val conflicts = Alternatives.conflicts(groups, bytecode, classArtifact, runtime, mapOf("g:alpha-jvm" to setOf("g:beta")))

        assertEquals(listOf("http"), conflicts.map { it.group.capability }, "json has one member present")
        val http = conflicts.single().members.associateBy { it.library }
        assertEquals(setOf("g:alpha-jvm", "g:beta", "jdk:java.net.http"), http.keys)
        assertEquals(mapOf(":app" to setOf("a.A"), ":lib" to setOf("l.L")), http.getValue("g:alpha-jvm").users)
        assertEquals(emptyMap<String, Set<String>>(), http.getValue("g:beta").users, "carried, used by no class: transitive")

        val first = jar("first.jar", "x.Transport", "<project><name>first</name><description>An HTTP transport</description></project>")
        val second = jar("second.jar", "x.Transport", "<project><description>Another</description></project>")
        val facts = mapOf("a.x:first" to Alternatives.facts(first), "b.y:second" to Alternatives.facts(second))
        assertEquals("An HTTP transport", facts.getValue("a.x:first").description)
        assertEquals(mapOf("x.Transport" to listOf("a.x:first", "b.y:second")), Alternatives.candidates(facts, groups, setOf("a.x:first")))
        assertEquals(emptyMap<String, List<String>>(), Alternatives.candidates(facts, groups, emptySet()), "none used by the code")

        val section = Alternatives.section(conflicts, Alternatives.candidates(facts, groups, setOf("a.x:first")), facts, setOf(":lib"))
        assertTrue("| `g:alpha-jvm` | :app 1, :lib (frozen) 1 | 1 | 3.0 |" in section, section)
        assertTrue("| `g:beta` | none (transitive, brought by `g:alpha-jvm`) | 1 | 1.0 |" in section, section)
        assertTrue("### http: 3 alternatives (note)" in section, section)
        assertTrue("| `x.Transport` | `a.x:first`, `b.y:second` |" in section, section)
    }

    @Test
    fun `takes a project page's one-line summary, without GitHub's boilerplate`() {
        assertEquals("A meticulous HTTP client", Summaries.extract("""<head><meta name="description" content="A meticulous HTTP client"></head>"""))
        assertEquals(
            "Portal page for the project.",
            Summaries.extract("""<meta property="og:description" content="Portal page for the project. Contribute to o/p development by creating an account on GitHub.">"""),
        )
        assertEquals("Multi-format serialization", Summaries.extract("""<meta name="description" content="Multi-format serialization - GitHub - o/p: Multi-format serialization">"""))
        assertEquals("Fast & small", Summaries.extract("""<body><p class="x"> Fast &amp; <b>small</b> </p><p>more</p></body>"""))
    }

    private fun jar(name: String, service: String, pom: String): File = File(dir, name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/services/$service")); zip.write("impl.Impl".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("META-INF/maven/g/$name/pom.xml")); zip.write(pom.toByteArray()); zip.closeEntry()
        }
    }
}
