package me.blzr.gda.structure

import java.io.File

/**
 * Configuration keys (S2): the settings code reads (`@Value("${a.b}")`, `@Property(name = "a.b")`,
 * `@ConfigurationProperties("a")`, `getProperty("a.b")`) against the keys the main `application*.yml` files define.
 * Only the namespaces the code itself reads count (a framework's own keys are read by the framework, invisibly):
 * keys there no code reads are settings nobody uses; keys code reads with no default and no definition come from the
 * environment, or are missing.
 */
object ConfigKeys {
    data class Read(val key: String, val file: String, val hasDefault: Boolean, val prefix: Boolean = false)
    data class Defined(val key: String, val file: String)

    // Kotlin sources escape the dollar (`"\${a.b}"`): an optional backslash before it.
    private val VALUE = Regex("""@(?:field:|param:)?Value\(\s*"\\?\$\{([\w.\-\[\]]+)(:[^}]*)?\}"""")

    /** Any `${key}` placeholder, in an annotation (`@Client("http://${a.b}/x")`) or a YAML value: a read too (R078). */
    private val PLACEHOLDER = Regex("""\\?\$\{([\w.\-\[\]]+)(:[^}]*)?\}""")

    /** Placeholders in YAML values: one setting reading another. */
    fun placeholderReads(texts: Map<String, String>): List<Read> = texts.flatMap { (file, text) ->
        PLACEHOLDER.findAll(text).map { Read(it.groupValues[1], file, hasDefault = true) }.toList()
    }
    private val PROPERTY = Regex("""@(?:field:|param:)?Property\(\s*name\s*=\s*"([\w.\-\[\]]+)"(?:\s*,\s*defaultValue\s*=)?""")
    private val PROPERTY_DEFAULT = Regex("""@(?:field:|param:)?Property\(\s*name\s*=\s*"[\w.\-\[\]]+"\s*,\s*defaultValue""")
    private val CONFIG_PROPERTIES = Regex("""@ConfigurationProperties\(\s*(?:value\s*=\s*)?"([\w.\-]+)"""")
    private val GET_PROPERTY = Regex("""\bgetProperty\(\s*"([\w.\-]+)"""")

    fun reads(texts: Map<String, String>): List<Read> = texts.flatMap { (file, source) ->
        // An example in a comment is no read (R128: gda's own doc comment named `a.b`).
        val text = withoutComments(source)
        val defaults = PROPERTY_DEFAULT.findAll(text).map { it.range.first }.toSet()
        VALUE.findAll(text).map { Read(it.groupValues[1], file, it.groupValues[2].isNotEmpty()) }.toList() +
            // A nullable parameter (`: Duration?`) is optional: the code has its default (R078).
            PROPERTY.findAll(text).map { Read(it.groupValues[1], file, it.range.first in defaults || nullable(text, it.range.last)) }.toList() +
            CONFIG_PROPERTIES.findAll(text).map { Read(it.groupValues[1], file, hasDefault = true, prefix = true) }.toList() +
            GET_PROPERTY.findAll(text).map { Read(it.groupValues[1], file, hasDefault = true) }.toList() +
            // Other placeholders (a declarative client's address, a schedule): reads, their defaults unknown.
            PLACEHOLDER.findAll(text).map { Read(it.groupValues[1], file, hasDefault = true) }.toList()
    }

    /**
     * [text] with its Kotlin or Java comments blanked to spaces (newlines kept, so offsets hold); string and character
     * literals, raw strings included, are left as they are: an address in one holds `//`.
     */
    fun withoutComments(text: String): String {
        val out = StringBuilder(text)
        var i = 0
        fun blank(from: Int, to: Int) { for (k in from until minOf(to, text.length)) if (out[k] != '\n') out[k] = ' ' }
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> { val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }; blank(i, end); i = end }
                text.startsWith("/*", i) -> { val end = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }; blank(i, end); i = end }
                text.startsWith("\"\"\"", i) -> i = text.indexOf("\"\"\"", i + 3).let { if (it < 0) text.length else it + 3 }
                text[i] == '"' || text[i] == '\'' -> {
                    val quote = text[i]
                    i++
                    while (i < text.length && text[i] != quote && text[i] != '\n') i += if (text[i] == '\\') 2 else 1
                    i++
                }
                else -> i++
            }
        }
        return out.toString()
    }

    /** Whether the declaration after [end] has a nullable type: `…) private val x: Duration?,`. */
    private fun nullable(text: String, end: Int): Boolean {
        val rest = text.substring(end + 1, minOf(text.length, end + 160))
        val decl = rest.substringAfter(')', "").takeWhile { it != ',' && it != '\n' && it != '=' && it != '{' }
        return decl.trimEnd().endsWith("?")
    }

    /** The keys a YAML file defines, flattened (`a.b.c`), by indentation; lists and multi-line values skipped. */
    fun defined(file: String, text: String): List<Defined> {
        val stack = ArrayList<Pair<Int, String>>()
        val out = mutableListOf<Defined>()
        for (raw in text.lines()) {
            val line = raw.substringBefore(" #").trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#") || line.trimStart().startsWith("-") || line.trimStart().startsWith("---")) continue
            val indent = line.length - line.trimStart().length
            val m = Regex("""^\s*(['"]?)([\w.\-\[\]/]+)\1\s*:(.*)$""").find(line) ?: continue
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
            stack += indent to m.groupValues[2]
            val key = stack.joinToString(".") { it.second }
            if (m.groupValues[3].isNotBlank()) out += Defined(key, file)
        }
        return out
    }

    fun yamlTexts(projectDir: File, projects: Collection<String>): Map<String, String> = projects.flatMap { project ->
        val dir = if (project == ":") projectDir else File(projectDir, project.removePrefix(":").replace(':', '/'))
        File(dir, "src/main/resources").takeIf { it.isDirectory }?.listFiles { f -> f.isFile && f.name.startsWith("application") && (f.extension == "yml" || f.extension == "yaml") }
            .orEmpty().map { "$project:${it.name}" to it.readText() }
    }.toMap()

    private fun normalize(key: String) = key.lowercase().replace("-", "").replace("_", "")

    data class Result(val unread: List<Defined>, val undefined: List<Read>)

    fun compare(reads: List<Read>, defined: List<Defined>): Result {
        val namespaces = reads.map { normalize(it.key).substringBefore('.') }.toSet()
        val readKeys = reads.filter { !it.prefix }.map { normalize(it.key) }.toSet()
        val prefixes = reads.filter { it.prefix }.map { normalize(it.key) + "." }
        fun isRead(key: String): Boolean {
            val k = normalize(key)
            return k in readKeys || prefixes.any { k.startsWith(it) } || readKeys.any { k.startsWith("$it.") }
        }
        val definedKeys = defined.map { normalize(it.key) }.toSet()
        val unread = defined.filter { normalize(it.key).substringBefore('.') in namespaces && !isRead(it.key) }
        val undefined = reads.filter { !it.prefix && !it.hasDefault && normalize(it.key) !in definedKeys && definedKeys.none { d -> d.startsWith(normalize(it.key) + ".") } }
            .distinctBy { it.key }
        return Result(unread.distinctBy { it.key to it.file }.sortedBy { it.key }, undefined.sortedBy { it.key })
    }

    fun section(result: Result, limit: Int = 25): String = buildString {
        if (result.unread.isEmpty() && result.undefined.isEmpty()) return ""
        appendLine("## Configuration keys")
        appendLine()
        appendLine(
            "Settings the main `application*.yml` files define against those the Kotlin and Java code reads (S2; Groovy not scanned), in the namespaces the " +
                "code reads (a framework's own keys are read invisibly). *Unread*: a setting nobody uses, or read through a " +
                "path the scan misses (check before deleting). *Undefined*: read with no default and defined in no file: it " +
                "must come from the environment, or it is missing.",
        )
        appendLine()
        if (result.unread.isNotEmpty()) {
            appendLine("| Unread key | Defined in |")
            appendLine("| --- | --- |")
            for ((key, of) in result.unread.groupBy { it.key }.entries.take(limit)) appendLine("| `$key` | ${of.joinToString { it.file }} |")
            if (result.unread.map { it.key }.toSet().size > limit) appendLine("| ${result.unread.map { it.key }.toSet().size - limit} more | |")
            appendLine()
        }
        if (result.undefined.isNotEmpty()) {
            appendLine("| Undefined key | Read in |")
            appendLine("| --- | --- |")
            for (r in result.undefined.take(limit)) appendLine("| `${r.key}` | `${r.file.substringAfterLast('/')}` |")
            if (result.undefined.size > limit) appendLine("| ${result.undefined.size - limit} more | |")
            appendLine()
        }
    }
}
