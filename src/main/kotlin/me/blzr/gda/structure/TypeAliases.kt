package me.blzr.gda.structure

import java.io.File

/**
 * Kotlin type aliases and value classes for primitive ids (F9,
 * [Replace Primitive with Object](https://refactoring.com/catalog/replacePrimitiveWithObject.html)). Bytecode erases an
 * alias, so this reads the main Kotlin sources:
 *
 * - **(a) Raw uses where an alias exists**: `clientId: String` beside `typealias ClientId = String`: the cheap migration.
 * - **(b) New alias candidates**: an id-like name declared often with a raw `String`, `UUID`, `Long` or `Int` across
 *   modules, with no alias; the value flow (F10) says whether its values are one concept.
 * - **(c) Value class candidates**: two aliases of one type in one signature, which the compiler lets a caller swap.
 * - **(d) Duplicated aliases**: one alias name declared in several places; one type, merge them; different types,
 *   several concepts sharing a name, never merged.
 */
object TypeAliases {
    /** `typealias [name] = [type]` (or a value class wrapping [type]) in [project]'s [file]. [type]: the simple name. */
    data class Alias(val project: String, val file: String, val name: String, val type: String, val valueClass: Boolean = false)

    /** A parameter or property [name] declared with [type] (its simple name) in [project]. */
    data class Declaration(val project: String, val name: String, val type: String)

    /** One function's parameters, as (name, type), with where it is. */
    data class Signature(val project: String, val function: String, val parameters: List<Pair<String, String>>)

    data class Source(val aliases: List<Alias>, val declarations: List<Declaration>, val signatures: List<Signature>)

    /** Types an id is held in raw. */
    val RAW = setOf("String", "UUID", "Long", "Int")

    private val ALIAS = Regex("""(?m)^\s*(?:(?:public|internal|private)\s+)?typealias\s+(\w+)\s*=\s*([\w.]+)""")
    private val VALUE_CLASS = Regex("""@JvmInline\s+(?:(?:public|internal|private)\s+)?value\s+class\s+(\w+)\s*\(\s*(?:(?:private|internal|public)\s+)?val\s+\w+\s*:\s*([\w.]+)""")
    private val DECLARATION = Regex("""(?:[(,]|\bva[lr]\s)\s*(\w+)\s*:\s*([A-Z][\w.]*)""")
    private val FUNCTION = Regex("""\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(([^()]*(?:\([^()]*\)[^()]*)*)\)""")
    private val PARAMETER = Regex("""^\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:va[lr]\s+)?(\w+)\s*:\s*([A-Z][\w.]*)""")
    private val ID_NAME = Regex("""(Id|Code|Number|No|Key)$""")
    private val COMMENT = Regex("""(?s)/\*.*?\*/|//[^\n]*""")

    private fun simple(type: String) = type.substringAfterLast('.')

    /** Reads [projects]' main Kotlin sources under [projectDir]. */
    fun read(projectDir: File, projects: Collection<String>): Source {
        val aliases = mutableListOf<Alias>()
        val declarations = mutableListOf<Declaration>()
        val signatures = mutableListOf<Signature>()
        for (project in projects) {
            val dir = if (project == ":") projectDir else File(projectDir, project.removePrefix(":").replace(':', '/'))
            val root = File(dir, "src/main/kotlin").takeIf { it.isDirectory } ?: continue
            for (file in root.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
                val text = COMMENT.replace(file.readText(), " ")
                val path = file.relativeTo(projectDir).invariantSeparatorsPath
                read(project, path, text, aliases, declarations, signatures)
            }
        }
        return Source(aliases, declarations, signatures)
    }

    /**
     * The aliases of another repository at [root], each project named `[label]:path`: a sibling's copies of an alias
     * are duplicates too (F9 d).
     */
    fun aliasesIn(root: File, label: String): List<Alias> =
        root.walkTopDown().onEnter { it.name !in setOf("build", ".git", ".gradle", "node_modules") }
            .filter { it.isFile && it.extension == "kt" && "/src/main/kotlin/" in it.invariantSeparatorsPath }
            .flatMap { file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                val project = "$label:" + path.substringBefore("/src/main/kotlin/").replace('/', ':')
                val text = COMMENT.replace(file.readText(), " ")
                ALIAS.findAll(text).map { Alias(project, path, it.groupValues[1], simple(it.groupValues[2])) } +
                    VALUE_CLASS.findAll(text).map { Alias(project, path, it.groupValues[1], simple(it.groupValues[2]), valueClass = true) }
            }.toList()

    /** Reads one file's [text] (comments removed). */
    fun read(project: String, path: String, text: String, aliases: MutableList<Alias>, declarations: MutableList<Declaration>, signatures: MutableList<Signature>) {
        ALIAS.findAll(text).forEach { aliases += Alias(project, path, it.groupValues[1], simple(it.groupValues[2])) }
        VALUE_CLASS.findAll(text).forEach { aliases += Alias(project, path, it.groupValues[1], simple(it.groupValues[2]), valueClass = true) }
        DECLARATION.findAll(text).forEach { declarations += Declaration(project, it.groupValues[1], simple(it.groupValues[2])) }
        FUNCTION.findAll(text).forEach { m ->
            val parameters = split(m.groupValues[2]).mapNotNull { p -> PARAMETER.find(p)?.let { it.groupValues[1] to simple(it.groupValues[2]) } }
            if (parameters.size >= 2) signatures += Signature(project, "${path.substringAfterLast('/').removeSuffix(".kt")}.${m.groupValues[1]}", parameters)
        }
    }

    /** Splits a parameter list at its top-level commas. */
    private fun split(list: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        val current = StringBuilder()
        for (c in list) {
            when (c) {
                '(', '<', '[', '{' -> depth++
                ')', '>', ']', '}' -> depth--
            }
            if (c == ',' && depth == 0) { out += current.toString(); current.clear() } else current.append(c)
        }
        if (current.isNotBlank()) out += current.toString()
        return out
    }

    /** Whether declaration [name] is one [alias] names: `clientId`, `parentClientId` for `ClientId` (two words at least). */
    fun names(alias: String, name: String): Boolean =
        alias.count { it.isUpperCase() } >= 2 && name.replaceFirstChar { it.uppercase() }.endsWith(alias)

    /** (a): per alias, the declarations of its names typed with the alias, and those typed with its raw type. */
    data class Migration(val alias: Alias, val typed: Int, val raw: Int, val rawModules: Set<String>)

    fun migrations(source: Source): List<Migration> {
        val byName = source.aliases.filter { !it.valueClass && it.type in RAW }.groupBy { it.name }.mapValues { it.value.first() }
        return byName.values.mapNotNull { alias ->
            val mine = source.declarations.filter { names(alias.name, it.name) }
            val raw = mine.filter { it.type == alias.type }
            if (raw.isEmpty()) return@mapNotNull null
            Migration(alias, mine.count { it.type == alias.name }, raw.size, raw.map { it.project }.toSortedSet())
        }.sortedByDescending { it.raw }
    }

    /** (b): an id-like name declared raw [MIN_RAW] times or more, in two modules or more, that no alias names. */
    data class Candidate(val name: String, val type: String, val count: Int, val modules: Set<String>)

    const val MIN_RAW = 8

    fun candidates(source: Source): List<Candidate> {
        val aliasNames = source.aliases.map { it.name }
        return source.declarations.filter { it.type in RAW && ID_NAME.containsMatchIn(it.name) && aliasNames.none { a -> names(a, it.name) } }
            .groupBy { it.name to it.type }
            .map { (key, of) -> Candidate(key.first, key.second, of.size, of.map { it.project }.toSortedSet()) }
            .filter { it.count >= MIN_RAW && it.modules.size >= 2 }
            .sortedByDescending { it.count }
    }

    /** (c): two aliases of one type in one signature, with how many signatures and one example. */
    data class Mixup(val first: String, val second: String, val type: String, val signatures: Int, val example: String)

    fun mixups(source: Source): List<Mixup> {
        val typeOf = source.aliases.filter { !it.valueClass }.groupBy { it.name }.filterValues { a -> a.map { it.type }.toSet().size == 1 }.mapValues { it.value.first().type }
        val pairs = HashMap<Triple<String, String, String>, MutableList<String>>()
        for (s in source.signatures) {
            val aliased = s.parameters.map { it.second }.filter { it in typeOf }.distinct().sorted()
            for (i in aliased.indices) for (j in i + 1 until aliased.size) {
                val (a, b) = aliased[i] to aliased[j]
                if (typeOf[a] == typeOf[b]) pairs.getOrPut(Triple(a, b, typeOf.getValue(a))) { mutableListOf() } += s.function
            }
        }
        return pairs.map { (k, functions) -> Mixup(k.first, k.second, k.third, functions.size, functions.first()) }.sortedByDescending { it.signatures }
    }

    /** (d): alias names declared in two places or more; [others]: aliases of frozen projects and other repositories. */
    fun duplicates(source: Source, others: List<Alias> = emptyList()): Map<String, List<Alias>> =
        (source.aliases + others).groupBy { it.name }.filterValues { it.size >= 2 }.toSortedMap()

    /** The report section; [origins]: what each string id holds (F10), to tell one concept from several. */
    fun section(source: Source, origins: Map<String, Map<String, Int>> = emptyMap(), others: List<Alias> = emptyList(), limit: Int = 20): String = buildString {
        val migrations = migrations(source)
        val candidates = candidates(source)
        val mixups = mixups(source)
        val duplicates = duplicates(source, others)
        if (migrations.isEmpty() && candidates.isEmpty() && mixups.isEmpty() && duplicates.isEmpty()) return ""
        fun originsOf(name: String) = origins[name]?.entries?.sortedByDescending { it.value }?.take(3)?.joinToString { "${it.key} ×${it.value}" } ?: ""
        appendLine("## Type aliases and value classes")
        appendLine()
        appendLine(
            "Ids held in raw `String`, `UUID`, `Long` or `Int` (F9, " +
                "[Replace Primitive with Object](https://refactoring.com/catalog/replacePrimitiveWithObject.html)): an alias " +
                "says what a value is, a value class also stops it being passed for another. Read from the main Kotlin sources: " +
                "${source.aliases.count { !it.valueClass }} aliases, ${source.aliases.count { it.valueClass }} value classes.",
        )
        appendLine()
        if (migrations.isNotEmpty()) {
            appendLine("*Raw where an alias exists* (the cheap migration):")
            appendLine()
            appendLine("| Alias | Type | Declared with it | Declared raw | Modules with raw ones |")
            appendLine("| --- | --- | ---: | ---: | --- |")
            for (m in migrations.take(limit)) appendLine("| `${m.alias.name}` | `${m.alias.type}` | ${m.typed} | ${m.raw} | ${m.rawModules.joinToString()} |")
            appendLine()
        }
        if (candidates.isNotEmpty()) {
            appendLine("*New alias candidates*: names declared raw often, in several modules. Origins of different kinds mean several concepts: one type each.")
            appendLine()
            appendLine("| Name | Type | Declarations | Modules | Origins (F10) |")
            appendLine("| --- | --- | ---: | ---: | --- |")
            for (c in candidates.take(limit)) appendLine("| `${c.name}` | `${c.type}` | ${c.count} | ${c.modules.size} | ${originsOf(c.name)} |")
            appendLine()
        }
        if (mixups.isNotEmpty()) {
            appendLine("*Value class candidates*: two aliases of one type in one signature; a caller can swap them and the compiler won't see it.")
            appendLine()
            appendLine("| Aliases | Type | Signatures | Example |")
            appendLine("| --- | --- | ---: | --- |")
            for (m in mixups.take(limit)) appendLine("| `${m.first}`, `${m.second}` | `${m.type}` | ${m.signatures} | `${m.example}` |")
            appendLine()
        }
        if (duplicates.isNotEmpty()) {
            appendLine("*Duplicated aliases*, frozen projects and other repositories included: one type, merge into one declaration all of them reach (a generated client may keep its own); different types, several concepts sharing a name.")
            appendLine()
            appendLine("| Alias | Declared in | Types | Advice |")
            appendLine("| --- | --- | --- | --- |")
            for ((name, of) in duplicates.entries.take(limit)) {
                val types = of.map { it.type }.toSet()
                val advice = if (types.size == 1) "merge" else "several concepts: rename apart"
                appendLine("| `$name` | ${of.joinToString { "${it.project} (`${it.file.substringAfterLast('/')}`)" }} | ${types.joinToString { "`$it`" }} | $advice |")
            }
            appendLine()
        }
    }
}
