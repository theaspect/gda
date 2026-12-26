package me.blzr.gda.structure

import java.io.File

/**
 * Uses of compile-time constants, read from the sources (D075): the compiler inlines a constant's value, so the
 * bytecode of its user doesn't name the class declaring it. Moving that class away from its users still breaks their
 * compilation (R016, R021). A source file uses a holder when it imports the holder or one of its constants, or names
 * `Holder.NAME` in the holder's own package.
 *
 * A Kotlin typealias is erased the same way (D198): its users' bytecode names the aliased type, not the file declaring
 * the alias, yet they don't compile without it (R174: a module looked free of the shared module whose aliases it used).
 * A file importing the alias, or naming it in the alias's own package or under a wildcard import, uses the alias's
 * file. A `private` alias is its own file's.
 */
object InlinedConstants {
    private val PACKAGE = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE)
    // The name ends in a word character: `[\w.]+` took `a.` of `import a.*` and the wildcard was never seen.
    private val IMPORT = Regex("""^\s*import\s+(?:static\s+)?([\w.]*\w)(\.\*)?""", RegexOption.MULTILINE)
    private val KOTLIN_CONST = Regex("""\bconst\s+val\s+(\w+)""")
    private val KOTLIN_ALIAS = Regex("""(?m)^\s*(?:(?:public|internal)\s+)?typealias\s+(\w+)""")
    private val CAPITALIZED = Regex("""\b[A-Z]\w*""")
    private val JAVA_CONST = Regex("""\bstatic\s+final\s+[\w<>\[\], ]+?\s+(\w+)\s*=""")
    private val QUALIFIED = Regex("""\b([A-Z]\w*)\.([A-Z_][A-Z0-9_]*)\b""")
    private val ENUM = Regex("""\benum\s+(?:class\s+)?(\w+)""")
    private val ENUM_NAME = Regex("""\b([A-Z]\w*)\.([A-Z_][A-Z0-9_]*)\.(?:name|ordinal)\b""")

    private class Source(val key: String, val pkg: String, val imports: Set<String>, val wildcards: Set<String>, val text: String)

    /**
     * Per (user class, holder class), how many source files of the user use the holder's constants. [sources] maps
     * each source path under its root (`com/x/Foo.kt`) to its text; [classesOf] maps it to its top-level classes.
     */
    fun find(sources: Map<String, String>, classesOf: Map<String, List<String>>): Map<Pair<String, String>, Int> {
        val parsed = sources.map { (key, raw) ->
            // A companion object's constant is its class's: `Holder.Companion.CONST` is `Holder.CONST` (R036, Q16).
            val text = raw.replace(".Companion.", ".")
            val imports = IMPORT.findAll(text).toList()
            Source(
                key, PACKAGE.find(text)?.groupValues?.get(1).orEmpty(),
                imports.filter { it.groupValues[2].isEmpty() }.map { it.groupValues[1].removeSuffix(".Companion") }.toSet(),
                imports.filter { it.groupValues[2].isNotEmpty() }.map { it.groupValues[1] }.toSet(), text,
            )
        }
        // A holder: its classes, keyed by simple name, and its constant names; a file's top-level constants belong to
        // its first class (a Kotlin file facade folds into it).
        data class Holder(val pkg: String, val classes: Map<String, String>, val constants: Set<String>, val aliases: Set<String>)
        val holders = parsed.mapNotNull { source ->
            val constants = (KOTLIN_CONST.findAll(source.text) + JAVA_CONST.findAll(source.text)).map { it.groupValues[1] }.toSet()
            val aliases = if (source.key.endsWith(".kt")) KOTLIN_ALIAS.findAll(source.text).map { it.groupValues[1] }.toSet() else emptySet()
            val classes = classesOf[source.key].orEmpty()
            if ((constants.isEmpty() && aliases.isEmpty()) || classes.isEmpty()) null
            else source.key to Holder(source.pkg, classes.associateBy { it.substringAfterLast('.') }, constants, aliases)
        }.toMap()
        val bySimpleName = holders.entries.flatMap { (key, holder) -> holder.classes.map { (simple, cls) -> simple to (key to cls) } }
            .groupBy({ it.first }, { it.second })
        val byConstantImport = holders.entries.flatMap { (key, holder) ->
            holder.constants.map { "${holder.pkg}.$it" to (key to holder.classes.values.first()) }
        }.groupBy({ it.first }, { it.second })
        // Aliases by import and by package (a use by simple name in the alias's package or under a wildcard import),
        // within one repository: another repository's package of the same name is another package (R174: a cycle).
        val byAliasImport = holders.entries.flatMap { (key, holder) ->
            holder.aliases.map { "${holder.pkg}.$it" to (key to holder.classes.values.first()) }
        }.groupBy({ it.first }, { it.second })
        val aliasesByPackage = holders.entries.filter { it.value.aliases.isNotEmpty() }
            .groupBy({ it.value.pkg }, { (key, holder) -> Triple(key, holder.classes.values.first(), holder.aliases) })

        // Enums: `Enum.ENTRY.name` folds to a string constant at compile time too (R031).
        val enums = parsed.flatMap { source ->
            val classes = classesOf[source.key].orEmpty().associateBy { it.substringAfterLast('.') }
            ENUM.findAll(source.text).mapNotNull { m -> classes[m.groupValues[1]]?.let { m.groupValues[1] to Triple(source.key, source.pkg, it) } }.toList()
        }.groupBy({ it.first }, { it.second })

        val uses = HashMap<Pair<String, String>, Int>()
        for (source in parsed) {
            // A file's use is its main class's (named after the file) when it has one: crediting every class of the
            // file made false ties (R031).
            val all = classesOf[source.key].orEmpty().ifEmpty { continue }
            val fileName = source.key.substringAfterLast('/').substringBeforeLast('.')
            val users = all.filter { it.substringAfterLast('.') == fileName }.ifEmpty { all }
            val used = HashSet<String>()
            // `import pkg.CONST` (a top-level constant) and `import pkg.Holder.CONST` or `import pkg.Holder`.
            for (import in source.imports) {
                byConstantImport[import]?.forEach { (key, cls) -> if (key != source.key) used += cls }
                byAliasImport[import]?.forEach { (key, cls) -> if (key != source.key && repository(key) == repository(source.key)) used += cls }
                val holderName = import.substringBeforeLast('.')
                (bySimpleName[import.substringAfterLast('.')].orEmpty() + bySimpleName[holderName.substringAfterLast('.')].orEmpty())
                    .filter { (key, cls) -> key != source.key && (cls == import || cls == holderName) }
                    .forEach { used += it.second }
            }
            // `Holder.CONST` where Holder is in the same package or under a wildcard import.
            for (match in QUALIFIED.findAll(source.text)) {
                for ((key, cls) in bySimpleName[match.groupValues[1]].orEmpty()) {
                    if (key == source.key) continue
                    val holder = holders.getValue(key)
                    if (match.groupValues[2] !in holder.constants) continue
                    if (holder.pkg == source.pkg || holder.pkg in source.wildcards) used += cls
                }
            }
            val visible = (setOf(source.pkg) + source.wildcards).flatMap { aliasesByPackage[it].orEmpty() }
            if (visible.isNotEmpty()) {
                val words = CAPITALIZED.findAll(source.text).map { it.value }.toSet()
                for ((key, cls, aliases) in visible) {
                    if (key != source.key && repository(key) == repository(source.key) && aliases.any { it in words }) used += cls
                }
            }
            for (match in ENUM_NAME.findAll(source.text)) {
                for ((key, pkg, cls) in enums[match.groupValues[1]].orEmpty()) {
                    if (key == source.key) continue
                    if (pkg == source.pkg || pkg in source.wildcards || cls in source.imports) used += cls
                }
            }
            for (holder in used) for (user in users) if (user != holder) uses.merge(user to holder, 1, Int::plus)
        }
        return uses
    }

    /** A source key's repository: another repository's keys are `name:path`, the target's a bare path. */
    private fun repository(key: String) = key.substringBefore(':', "")

    /** Reads every main source file of [projectDir] for [find]. */
    fun texts(projectDir: File): Map<String, String> =
        Copies.sources(projectDir).mapValues { (_, files) -> files.joinToString("\n") { it.readText() } }
}
