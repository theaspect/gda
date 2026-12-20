package me.blzr.gda.structure

/**
 * Read and write effects on database tables (ED1a, D176; Zhidkov's effect-based decomposition, plan ED1): a table is a
 * resource every class touching it is coupled through, and a write couples more than a read. A class calling a
 * repository method that writes a table supplies it; one calling a method that reads it consumes it. A class doing both
 * writes it (the article's rule). A method's effect is its `@Query`'s SQL verb, else its name by Micronaut and Spring
 * Data's conventions (`save`, `update`, `delete`… write; `find`, `get`, `count`, `exists`… read); a name neither names
 * is no effect, not a guess.
 *
 * Tables come from [TableOwnership]'s reading: entities, repositories by their entity, `@Query` strings. A table's home
 * is its entity's module; an effect from another module crosses (ED1b's score: crossing reads + 2 × crossing writes).
 */
object Effects {
    data class Effect(val module: String, val cls: String, val table: String, val write: Boolean)

    data class TableEffects(val table: String, val home: String?, val writers: Map<String, Set<String>>, val readers: Map<String, Set<String>>) {
        /** Modules other than the home writing it: a write owned by more than one module. */
        val foreignWriters get() = writers.keys.filter { it != home }

        /** Crossing reads + 2 × crossing writes, one per class: the article's score, lower is better. */
        val score get() = readers.filterKeys { it != home }.values.sumOf { it.size } + 2 * writers.filterKeys { it != home }.values.sumOf { it.size }
    }

    private val WRITE = Regex("""^(save|update|delete|remove|insert|persist|merge|upsert|store)""")
    private val READ = Regex("""^(find|get|read|query|retrieve|search|stream|count|exists|list|select|load)""")
    private val SQL_WRITE = Regex("""(?i)^\s*(update|delete|insert|merge|upsert)\b""")
    private val REPOSITORY = Regex("""\b(?:interface|abstract\s+class|class)\s+(\w+)[^{:]*?(?::|extends|implements)[^{]*?\b\w*Repository\s*<\s*(\w+)""")
    private val QUERY = Regex("""@Query\s*\(\s*(?:value\s*=\s*)?(?:\"\"\"([\s\S]*?)\"\"\"|"((?:[^"\\]|\\.)*)")""")
    private val ANNOTATION = Regex("""@\w+(?:\.\w+)*(?:\([^)]*\))?""")
    private val KOTLIN_FUN = Regex("""\bfun\s+(?:<[^>]*>\s*)?(\w+)\s*\(""")
    private val JAVA_METHOD = Regex("""(\w+)\s*\(""")

    /** A repository's method name → whether it writes, or null when its name says neither. */
    fun writes(method: String): Boolean? = when {
        WRITE.containsMatchIn(method) -> true
        READ.containsMatchIn(method) -> false
        else -> null
    }

    /** The repositories of [files] (module, source text): simple name → its entity's simple name. */
    fun repositories(files: List<Pair<String, String>>): Map<String, String> =
        files.flatMap { (_, text) -> REPOSITORY.findAll(text).map { it.groupValues[1] to it.groupValues[2] }.toList() }.toMap()

    /**
     * The `@Query` methods of each repository: (repository, method) → whether it writes, from the SQL's first verb.
     * The method is the first declared after the annotation; its repository the last one declared before it.
     */
    fun queryMethods(files: List<Pair<String, String>>): Map<Pair<String, String>, Boolean> {
        val result = HashMap<Pair<String, String>, Boolean>()
        for ((_, text) in files) {
            val repositories = REPOSITORY.findAll(text).toList()
            for (m in QUERY.findAll(text)) {
                val repository = repositories.lastOrNull { it.range.first < m.range.first }?.groupValues?.get(1) ?: continue
                val sql = m.groupValues[1].ifEmpty { m.groupValues[2] }
                val tail = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 600)).replace(ANNOTATION, " ")
                val method = KOTLIN_FUN.find(tail)?.groupValues?.get(1) ?: JAVA_METHOD.find(tail)?.groupValues?.get(1) ?: continue
                result[repository to method] = SQL_WRITE.containsMatchIn(sql)
            }
        }
        return result
    }

    /**
     * The effects of [bytecode]'s classes on the tables [tables] knows, through calls to the repositories [files]
     * declare. A repository is matched by its simple name among the build's classes.
     *
     * A table is a database's, not a name's (D179): [others], the modules of the team's other repositories, run against
     * databases of their own, so their calls, and their copies of a repository, touch tables of the same name but not
     * these. Only the target's modules write or read its tables.
     */
    fun find(
        bytecode: Map<String, Bytecode>, files: List<Pair<String, String>>, tables: List<TableOwnership.Table>,
        others: Set<String> = emptySet(),
    ): List<Effect> {
        val tableOfEntity = tables.mapNotNull { t -> t.entity?.let { it to t.name } }.toMap()
        val repositoryTable = repositories(files).mapNotNull { (repository, entity) -> tableOfEntity[entity]?.let { repository to it } }.toMap()
        if (repositoryTable.isEmpty()) return emptyList()
        val queries = queryMethods(files)
        val own = bytecode.filterKeys { it !in others }
        val classes = own.values.flatMapTo(HashSet()) { it.classes }
        val effects = HashMap<Triple<String, String, String>, Boolean>()
        for ((module, read) in own) for (r in read.references) {
            if (r.toClass !in classes) continue
            val repository = r.toClass.substringAfterLast('.').substringAfterLast('$')
            val table = repositoryTable[repository] ?: continue
            if (r.fromClass == r.toClass) continue
            val write = queries[repository to r.toMember] ?: writes(r.toMember) ?: continue
            val key = Triple(module, r.fromClass, table)
            effects[key] = (effects[key] ?: false) || write
        }
        return effects.map { (key, write) -> Effect(key.first, key.second, key.third, write) }
    }

    /** Per table, its home and the classes writing and reading it, by module; tables with no effect left out. */
    fun byTable(effects: List<Effect>, tables: List<TableOwnership.Table>): List<TableEffects> {
        val home = tables.associate { it.name to it.entityModule }
        return effects.groupBy { it.table }.map { (table, list) ->
            TableEffects(
                table, home[table],
                list.filter { it.write }.groupBy({ it.module }, { it.cls }).mapValues { it.value.toSet() },
                list.filter { !it.write }.groupBy({ it.module }, { it.cls }).mapValues { it.value.toSet() },
            )
        }.sortedWith(compareBy<TableEffects>({ -it.foreignWriters.size }, { -it.score }, { it.table }))
    }

    fun section(byTable: List<TableEffects>, limit: Int = 40): String = buildString {
        if (byTable.isEmpty()) return ""
        val sharedWrites = byTable.count { it.writers.size > 1 }
        appendLine("## Effects on tables")
        appendLine()
        appendLine(
            "Which modules write each table and which only read it (ED1, the effect-based decomposition: a table couples " +
                "every class touching it, a write more than a read). A class calling a repository's writing method writes the " +
                "table, one calling only reading methods reads it; a `@Query` by its SQL verb. Home: the entity's module. " +
                "*Score*: crossing reads + 2 × crossing writes, one per class outside the home (lower is better). " +
                "$sharedWrites of ${byTable.size} tables are written from more than one module: one module should own the writes.",
        )
        appendLine()
        appendLine("| Table | Home | Written from | Read from | Score |")
        appendLine("| --- | --- | --- | --- | ---: |")
        fun cell(m: Map<String, Set<String>>) = m.entries.sortedByDescending { it.value.size }
            .joinToString("; ") { (module, classes) -> "$module (${classes.size}: ${classes.sorted().take(3).joinToString { c -> "`${c.substringAfterLast('.')}`" }}${if (classes.size > 3) ", …" else ""})" }
        for (t in byTable.take(limit)) appendLine("| ${t.table} | ${t.home.orEmpty()} | ${cell(t.writers)} | ${cell(t.readers)} | ${t.score} |")
        if (byTable.size > limit) appendLine("| ${byTable.size - limit} more | | | | |")
        appendLine()
    }
}
