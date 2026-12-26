package me.blzr.gda.report

/**
 * Each setting's decisions, for the report's configuration block (RS2, D188): the reference rows of
 * docs/RUN-CONFIGURATION.md, packed into the build, name the decisions behind each key. A reader of a shared report sees
 * why a key exists without the repository at hand, and a permalink to the docs of the gda that ran.
 */
object SettingDocs {
    const val REPOSITORY = "https://github.com/theaspect/gda"

    /** The reference rows packed into the build; null when absent (a test classpath without the resources). */
    fun load(): String? = SettingDocs::class.java.getResourceAsStream("/me/blzr/gda/RUN-CONFIGURATION.md")?.use { it.reader().readText() }

    /** Per documented key, a pattern for the configuration's keys and the decisions its row names, in order. */
    fun rows(doc: String): List<Pair<Regex, List<String>>> = doc.lines().filter { it.startsWith("| `") }.map { row ->
        val first = row.split('|')[1]
        val names = Regex("`([^`]+)`").findAll(first).map { it.groupValues[1].substringBefore(" = ").substringBefore(' ').trim() }
        val pattern = names.joinToString("|") { name ->
            // A placeholder is one segment (`consumer.<name>.modules`), but a class name holds dots.
            Regex.escape(name).replace(Regex("<[^>]*>")) { if (it.value == "<class>") "\\E.+\\Q" else "\\E[^.]+\\Q" }.let { "(?:cost\\.)?$it" }
        }
        Regex("^(?:$pattern)$") to Regex("""\bD\d{3}\b""").findAll(row).map { it.value }.distinct().toList()
    }

    /** The decisions behind [key] (`closed`, `cost.draggedWeight`, `consumer.web.modules`); empty when none or unknown. */
    fun decisions(key: String, rows: List<Pair<Regex, List<String>>>): List<String> =
        rows.firstOrNull { it.first.matches(key) }?.second.orEmpty()

    /**
     * The configuration lines with a comment line before each key whose row names decisions: still a valid
     * properties file to copy (a `#` after a value would join the value).
     */
    fun annotate(configuration: List<String>, doc: String?): List<String> {
        val rows = doc?.let(::rows) ?: return configuration
        return configuration.flatMap { line ->
            val found = decisions(line.substringBefore('=').trim(), rows)
            if (found.isEmpty()) listOf(line) else listOf("# ${found.joinToString(", ")}", line)
        }
    }

    /** Where a reader finds each setting and decision, at the commit of the gda that ran (its default branch when unknown). */
    fun links(commit: String): String {
        val at = commit.ifEmpty { "master" }
        return "Each key: [docs/RUN-CONFIGURATION.md]($REPOSITORY/blob/$at/docs/RUN-CONFIGURATION.md); the decisions (`# D…` above a key): " +
            "[10-DECISIONS.md]($REPOSITORY/blob/$at/.claude/specs/50-decisions/10-DECISIONS.md), gda at `${at.take(12)}`."
    }
}
