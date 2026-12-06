package me.blzr.gda.structure

/**
 * Constants (Q36), from the sources (the compiler inlines them, so bytecode can't see their uses):
 *
 * - **Duplicates**: one name with one value declared in several files: merge into one declaration all of them reach.
 * - **One name, several values**: the same name meaning different things, or a copy left behind when the original
 *   changed: rename apart or align.
 * - **One value, several names**: a long literal declared under different names, possibly one concept.
 */
object Constants {
    /** `NAME = value` declared in [file] (a source key: module and path). */
    data class Declaration(val file: String, val name: String, val value: String)

    private val KOTLIN = Regex("""\bconst\s+val\s+(\w+)\s*(?::\s*[\w.<>?]+\s*)?=\s*([^\n;]+)""")
    private val JAVA = Regex("""\bstatic\s+final\s+[\w<>\[\], .]+?\s+(\w+)\s*=\s*([^;\n]+);""")

    /** A literal value: a string or a number, its whitespace normalized; anything else (an expression) is skipped. */
    private val LITERAL = Regex("""^("(?:[^"\\]|\\.)*"|-?\d[\d_.]*[LlFfDd]?)$""")

    /** [projects]' main Kotlin and Java sources under [projectDir], keyed `project:path` (so two modules' files stay apart). */
    fun texts(projectDir: java.io.File, projects: Collection<String>): Map<String, String> = projects.flatMap { project ->
        val dir = if (project == ":") projectDir else java.io.File(projectDir, project.removePrefix(":").replace(':', '/'))
        listOf("src/main/kotlin", "src/main/java").map { java.io.File(dir, it) }.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .map { "$project:${it.relativeTo(root).invariantSeparatorsPath}" to it.readText() }.toList()
        }
    }.toMap()

    fun read(texts: Map<String, String>): List<Declaration> = texts.flatMap { (file, text) ->
        (KOTLIN.findAll(text) + JAVA.findAll(text)).mapNotNull { m ->
            val value = m.groupValues[2].trim().removeSuffix(",").trim()
            if (!LITERAL.matches(value)) null else Declaration(file, m.groupValues[1], value)
        }.toList()
    }

    data class Group(val name: String, val values: Map<String, List<String>>)

    /** Names declared in two files or more: with one value (duplicates) or several. */
    fun byName(declarations: List<Declaration>): List<Group> = declarations.groupBy { it.name }
        .filterValues { decls -> decls.map { it.file }.toSet().size >= 2 }
        .map { (name, decls) -> Group(name, decls.groupBy({ it.value }, { it.file }).mapValues { it.value.distinct().sorted() }) }
        .sortedWith(compareByDescending<Group> { g -> g.values.values.sumOf { it.size } }.thenBy { it.name })

    /** String values of [MIN_VALUE] characters or more declared under two names or more. */
    fun byValue(declarations: List<Declaration>): Map<String, Map<String, List<String>>> = declarations
        .filter { it.value.startsWith("\"") && it.value.length >= MIN_VALUE + 2 }
        .groupBy { it.value }
        .filterValues { decls -> decls.map { it.name }.toSet().size >= 2 }
        .mapValues { (_, decls) -> decls.groupBy({ it.name }, { it.file }) }
        .toSortedMap()

    const val MIN_VALUE = 8

    private fun module(file: String) = file.substringBeforeLast(':', "")
    private fun short(file: String) = file.substringAfterLast('/')

    fun section(declarations: List<Declaration>, limit: Int = 15): String = buildString {
        val names = byName(declarations)
        val duplicates = names.filter { it.values.size == 1 }
        val conflicts = names.filter { it.values.size > 1 }
        val values = byValue(declarations)
        if (duplicates.isEmpty() && conflicts.isEmpty() && values.isEmpty()) return ""
        appendLine("## Constants")
        appendLine()
        appendLine(
            "Constants declared in several places, from the sources (Q36; the compiler inlines them). *Duplicates*: merge " +
                "into one declaration all users reach. *One name, several values*: different meanings under one name, or a " +
                "copy left behind: rename apart or align. *One value, several names*: possibly one concept.",
        )
        appendLine()
        if (duplicates.isNotEmpty()) {
            appendLine("| Duplicate | Value | Files |")
            appendLine("| --- | --- | --- |")
            for (g in duplicates.take(limit)) {
                val (value, files) = g.values.entries.single()
                appendLine("| `${g.name}` | `${value.take(40)}` | ${files.take(4).joinToString { "${module(it)} `${short(it)}`" }}${if (files.size > 4) ", ${files.size - 4} more" else ""} |")
            }
            if (duplicates.size > limit) appendLine("| ${duplicates.size - limit} more | | |")
            appendLine()
        }
        if (conflicts.isNotEmpty()) {
            appendLine("| One name | Values (files) |")
            appendLine("| --- | --- |")
            for (g in conflicts.take(limit)) {
                appendLine("| `${g.name}` | ${g.values.entries.joinToString("; ") { (v, files) -> "`${v.take(30)}` (${files.take(2).joinToString { short(it) }}${if (files.size > 2) ", …" else ""})" }} |")
            }
            if (conflicts.size > limit) appendLine("| ${conflicts.size - limit} more | |")
            appendLine()
        }
        if (values.isNotEmpty()) {
            appendLine("| One value | Names (files) |")
            appendLine("| --- | --- |")
            for ((v, byName) in values.entries.take(limit)) {
                appendLine("| `${v.take(40)}` | ${byName.entries.joinToString("; ") { (n, files) -> "`$n` (${files.take(2).joinToString { short(it) }})" }} |")
            }
            if (values.size > limit) appendLine("| ${values.size - limit} more | |")
            appendLine()
        }
    }
}
