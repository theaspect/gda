package me.blzr.gda.structure

import java.io.File

/**
 * Which module owns which database table, read from the sources (D084): mapped entities (`@MappedEntity`, `@Entity`,
 * `@Table`) name their tables, repositories (`…Repository<Entity, …>`) and hand-written queries (`@Query("…")`) use them.
 * A table several modules reach is hidden coupling through the database, and the first thing an extraction with data
 * has to settle (plan S1).
 */
object TableOwnership {
    private val ENTITY = Regex("""@(?:MappedEntity|Entity|Table)\s*(?:\(\s*(?:value\s*=\s*|name\s*=\s*)?"(\w+)"[^)]*\))?[\s\S]{0,400}?\b(?:class|interface|record)\s+(\w+)""")
    private val REPOSITORY = Regex("""\b(?:interface|abstract\s+class|class)\s+(\w+)[^{:]*?(?::|extends|implements)[^{]*?\b\w*Repository\s*<\s*(\w+)""")
    private val QUERY = Regex("""@Query\s*\(\s*(?:value\s*=\s*)?(?:\"\"\"([\s\S]*?)\"\"\"|"((?:[^"\\]|\\.)*)")""")
    private val TABLE_IN_SQL = Regex("""(?i)\b(?:from|join|update|into)\s+([a-z_][a-z0-9_]*)""")

    data class Table(val name: String, val entity: String?, val entityModule: String?, val repositoryModules: Set<String>, val queryModules: Set<String>) {
        val modules get() = setOfNotNull(entityModule) + repositoryModules + queryModules
    }

    fun snake(name: String) = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

    /**
     * Every main source file of [projectDir] with its module's Gradle path: the path before `/src/` (`:app:web` for
     * `app/web/src/…`), `:` for the root project's own sources.
     */
    fun files(projectDir: File): List<Pair<String, String>> = Copies.sources(projectDir).values.flatten().map { file ->
        val path = file.relativeTo(projectDir).invariantSeparatorsPath
        val module = if (path.startsWith("src/")) ":" else ":" + path.substringBefore("/src/").replace('/', ':')
        module to file.readText()
    }

    fun find(projectDir: File): List<Table> = find(files(projectDir))

    fun find(files: List<Pair<String, String>>): List<Table> {
        val entityTable = HashMap<String, String>()
        val entityModule = HashMap<String, String>()
        for ((module, text) in files) for (m in ENTITY.findAll(text)) {
            val cls = m.groupValues[2]
            entityTable[cls] = m.groupValues[1].ifEmpty { snake(cls) }
            entityModule[cls] = module
        }
        val repositories = HashMap<String, MutableSet<String>>()
        val queries = HashMap<String, MutableSet<String>>()
        for ((module, text) in files) {
            for (m in REPOSITORY.findAll(text)) entityTable[m.groupValues[2]]?.let { repositories.getOrPut(it) { HashSet() } += module }
            for (m in QUERY.findAll(text)) {
                val sql = m.groupValues[1].ifEmpty { m.groupValues[2] }
                for (t in TABLE_IN_SQL.findAll(sql)) queries.getOrPut(t.groupValues[1].lowercase()) { HashSet() } += module
            }
        }
        val known = entityTable.values.toSet()
        val byTable = entityTable.entries.associate { (cls, table) -> table to cls }
        return (known + queries.keys.filter { it in known }).map { table ->
            val entity = byTable[table]
            Table(table, entity, entity?.let { entityModule[it] }, repositories[table].orEmpty(), queries[table].orEmpty())
        }.sortedWith(compareBy({ -it.modules.size }, { it.name }))
    }

    fun section(tables: List<Table>): String = buildString {
        if (tables.isEmpty()) return ""
        val shared = tables.count { it.modules.size > 1 }
        appendLine("## Tables and the modules reaching them")
        appendLine()
        appendLine(
            "From the sources (D084): each mapped table, the module of its entity, and the modules with a repository or a " +
                "hand-written query on it. $shared of ${tables.size} tables are reached from more than one module.",
        )
        appendLine()
        appendLine("| Table | Entity | Entity's module | Repositories in | Queries in |")
        appendLine("| --- | --- | --- | --- | --- |")
        for (t in tables) {
            appendLine("| ${t.name} | ${t.entity.orEmpty()} | ${t.entityModule.orEmpty()} | ${t.repositoryModules.sorted().joinToString()} | ${t.queryModules.sorted().joinToString()} |")
        }
        appendLine()
    }
}
