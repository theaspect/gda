package me.blzr.gda.structure

import me.blzr.gda.history.Git
import java.io.File

/**
 * A survey of a build before its first run (Q25): from its sources and git history only, so its build never runs.
 * It proposes what the setup asks the owner: the committers (one person's addresses merged), teams (authors grouped by
 * the modules they change), the module hierarchy (applications and layers, from the build files), vendor candidates
 * (a word of a module's name used as a package segment in other modules), generated code (freeze candidates), and a
 * draft configuration to confirm.
 */
object Survey {
    data class Author(val name: String, val emails: Set<String>, val commits: Int, val modules: Map<String, Int>)
    data class Team(val authors: List<Author>, val modules: List<String>)
    data class Vendor(val word: String, val home: List<String>, val elsewhere: Map<String, Int>)
    data class Result(
        val projects: List<String>,
        val authors: List<Author>,
        val teams: List<Team>,
        val dependsOn: Map<String, Set<String>>,
        val applications: Set<String>,
        val layers: Map<String, Int>,
        val vendors: List<Vendor>,
        val generated: Map<String, Int>,
        val packageDepth: Int,
    )

    private val INCLUDE = Regex("""\binclude\s*\(?([^)\n]*)""")
    private val QUOTED = Regex("""["']([^"']+)["']""")
    private val APPLICATION = Regex("""\bapplication\b|\bid\s*\(?\s*["'](war|application|io\.micronaut\.application|org\.springframework\.boot|org\.grails\.grails-web)["']|\bapply\s+plugin:\s*["'](war|application)["']""")
    private val GENERIC = setOf("lib", "app", "api", "core", "common", "shared", "util", "utils", "domain", "test", "testing", "web", "service", "client", "model", "impl", "dal", "dsl", "user", "auth")

    /** The projects `settings.gradle(.kts)` includes, as paths (`:a:b`). */
    fun projects(projectDir: File): List<String> {
        val text = listOf("settings.gradle.kts", "settings.gradle").map { File(projectDir, it) }.filter { it.isFile }.joinToString("\n") { it.readText() }
        return INCLUDE.findAll(text).flatMap { QUOTED.findAll(it.groupValues[1]) }.map { it.groupValues[1] }
            .map { if (it.startsWith(":")) it else ":$it" }.distinct().toList()
    }

    private fun dirOf(project: String) = project.removePrefix(":").replace(':', '/')

    /** Commits of [days] days: (author name, email, files). */
    fun commits(projectDir: File, days: Int): List<Triple<String, String, List<String>>> =
        Git.log(projectDir, days, "--name-only", "--format=tformat:%x01%an%x09%ae").split('\u0001').drop(1).map { commit ->
            val lines = commit.lines()
            val (name, email) = lines.first().split('\t').let { it[0].trim() to it.getOrElse(1) { "" }.trim().lowercase() }
            Triple(name, email, lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() })
        }

    /** One person's names and addresses merged: the same address, the same name, or a no-reply login equal to a name. */
    fun authors(commits: List<Triple<String, String, List<String>>>, moduleOf: (String) -> String?): List<Author> {
        fun normal(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
        fun login(email: String) = email.substringBefore('@').substringAfter('+').takeIf { email.endsWith("users.noreply.github.com") }
        val parent = HashMap<String, String>()
        fun find(x: String): String = parent[x]?.takeIf { it != x }?.let { find(it).also { root -> parent[x] = root } } ?: x
        fun union(a: String, b: String) { val ra = find(a); val rb = find(b); if (ra != rb) parent[ra] = rb }
        for ((name, email, _) in commits) {
            val keys = listOfNotNull("e:$email", "n:${normal(name)}".takeIf { normal(name).length > 2 }, login(email)?.let { "n:${normal(it)}" })
            keys.forEach { parent.putIfAbsent(it, it) }
            keys.zipWithNext().forEach { (a, b) -> union(a, b) }
        }
        return commits.groupBy { find("e:${it.second}") }.values.map { group ->
            val modules = HashMap<String, Int>()
            for ((_, _, files) in group) files.mapNotNull(moduleOf).toSet().forEach { modules.merge(it, 1, Int::plus) }
            Author(
                group.groupingBy { it.first }.eachCount().maxBy { it.value }.key,
                group.map { it.second }.filter { it.isNotEmpty() }.toSortedSet(), group.size, modules,
            )
        }.sortedByDescending { it.commits }
    }

    /** Authors grouped by the modules they change: one joins the closest team (cosine at least [similarity]) or starts one. */
    fun teams(authors: List<Author>, minCommits: Int = 5, similarity: Double = 0.5): List<Team> {
        fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
            val dot = a.entries.sumOf { (k, v) -> v * (b[k] ?: 0.0) }
            val norm = Math.sqrt(a.values.sumOf { it * it }) * Math.sqrt(b.values.sumOf { it * it })
            return if (norm == 0.0) 0.0 else dot / norm
        }
        val clusters = mutableListOf<Pair<MutableList<Author>, HashMap<String, Double>>>()
        for (author in authors.filter { it.commits >= minCommits && it.modules.isNotEmpty() }) {
            val vector = author.modules.mapValues { it.value.toDouble() / author.commits }
            val best = clusters.maxByOrNull { cosine(it.second, vector) }?.takeIf { cosine(it.second, vector) >= similarity }
            if (best == null) clusters += mutableListOf(author) to HashMap(vector)
            else {
                best.first += author
                for ((k, v) in vector) best.second.merge(k, v, Double::plus)
            }
        }
        return clusters.map { (members, centroid) -> Team(members, centroid.entries.sortedByDescending { it.value }.take(5).map { it.key }) }
    }

    /** Each project's layer: 1 for one depending on no other, else one more than its highest dependency. */
    fun layers(dependsOn: Map<String, Set<String>>): Map<String, Int> {
        val memo = HashMap<String, Int>()
        fun layer(p: String, seen: Set<String>): Int = memo[p] ?: (1 + (dependsOn[p].orEmpty().filter { it !in seen }.maxOfOrNull { layer(it, seen + p) } ?: 0)).also { memo[p] = it }
        return dependsOn.keys.associateWith { layer(it, emptySet()) }
    }

    /**
     * Vendor candidates: a word of a module's name (not a generic one) that is a package segment, or starts one, in
     * other modules' sources; with how many source files of each other module use it.
     */
    fun vendors(projects: List<String>, sourcesByModule: Map<String, List<String>>, minElsewhere: Int = 3): List<Vendor> {
        val words = projects.flatMap { p -> p.substringAfterLast(':').lowercase().split('-', '_').filter { it.length > 1 && it !in GENERIC }.map { it to p } }
            .groupBy({ it.first }, { it.second })
        return words.mapNotNull { (word, home) ->
            val elsewhere = sourcesByModule.filterKeys { it !in home }.mapValues { (_, files) ->
                files.count { file -> file.substringBeforeLast('/').split('/').any { it.lowercase().startsWith(word) } }
            }.filterValues { it > 0 }
            if (elsewhere.values.sum() < minElsewhere) null else Vendor(word, home, elsewhere)
        }.sortedByDescending { it.elsewhere.values.sum() }
    }

    /** Generated sources per module: files under an `openapi` or `generated` package, or marked generated in their head. */
    fun generated(projectDir: File, sourcesByModule: Map<String, List<String>>): Map<String, Int> =
        sourcesByModule.mapValues { (module, files) ->
            files.count { key ->
                val segments = key.split('/')
                segments.any { it == "openapi" || it == "generated" } || File(projectDir, "${dirOf(module)}/src/main").walkTopDown()
                    .firstOrNull { it.isFile && it.invariantSeparatorsPath.endsWith(key) }
                    ?.useLines { lines -> lines.take(15).any { it.contains("@Generated") || it.contains("Generated by", ignoreCase = true) || it.contains("auto-generated", ignoreCase = true) } } == true
            }
        }.filterValues { it > 0 }

    fun read(projectDir: File, days: Int): Result {
        val projects = projects(projectDir).ifEmpty { listOf(":") }
        val dirs = projects.associateBy(::dirOf).filterKeys { it.isNotEmpty() }
        fun moduleOf(path: String): String? = dirs.entries.filter { path.startsWith(it.key + "/") }.maxByOrNull { it.key.length }?.value
        val sources = Copies.sources(projectDir)
        val sourcesByModule = sources.flatMap { (key, files) -> files.mapNotNull { f -> moduleOf(f.relativeTo(projectDir).invariantSeparatorsPath)?.let { it to key } } }
            .groupBy({ it.first }, { it.second })
        val authors = authors(commits(projectDir, days), ::moduleOf)
        val declared = DeclaredDependencies.declared(projectDir, projects).mapValues { it.value.keys }
        val applications = projects.filter { p ->
            listOf("build.gradle.kts", "build.gradle").map { File(projectDir, "${dirOf(p)}/$it") }.any { it.isFile && APPLICATION.containsMatchIn(it.readText()) }
        }.toSet()
        // A module's package depth: the common prefix of its sources' packages, its most frequent depth overall.
        val depths = sourcesByModule.values.mapNotNull { files ->
            val packages = files.map { it.substringBeforeLast('/', "").split('/') }.filter { it.isNotEmpty() }
            packages.reduceOrNull { a, b -> a.zip(b).takeWhile { it.first == it.second }.map { it.first } }?.size?.takeIf { it >= 2 }
        }
        return Result(
            projects, authors, teams(authors), declared, applications, layers(declared),
            vendors(projects, sourcesByModule), generated(projectDir, sourcesByModule),
            depths.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 0,
        )
    }

    /** The survey as Markdown, and a draft configuration at its end. */
    fun report(result: Result, days: Int): String = buildString {
        appendLine("# Survey")
        appendLine()
        appendLine("From the sources and $days days of git history; the build didn't run. Every line below is a proposal to confirm.")
        appendLine()
        appendLine("## Committers (${result.authors.size}, one person's addresses merged)")
        appendLine()
        appendLine("| Author | Commits | Addresses | Modules (commits) |")
        appendLine("| --- | ---: | --- | --- |")
        for (a in result.authors) appendLine("| ${a.name} | ${a.commits} | ${a.emails.joinToString()} | ${a.modules.entries.sortedByDescending { it.value }.take(4).joinToString { "${it.key} (${it.value})" }} |")
        appendLine()
        appendLine("## Proposed teams")
        appendLine()
        appendLine("Authors with five commits or more, grouped by the modules they change (cosine at least 0.5). Rename, merge, and leave out who isn't a developer.")
        appendLine()
        result.teams.forEachIndexed { i, team -> appendLine("- **team${i + 1}**: ${team.authors.joinToString { it.name }}; mostly ${team.modules.joinToString()}") }
        appendLine()
        appendLine("## Module hierarchy")
        appendLine()
        appendLine("Layers from `project(...)` dependencies in the build files (1: depends on no other module). Applications: the application, war, Spring Boot, Micronaut application or Grails plugin.")
        appendLine()
        for ((layer, modules) in result.layers.entries.groupBy({ it.value }, { it.key }).toSortedMap(reverseOrder())) {
            appendLine("- layer $layer: ${modules.sorted().joinToString { if (it in result.applications) "**$it** (application)" else it }}")
        }
        appendLine()
        if (result.vendors.isNotEmpty()) {
            appendLine("## Vendor candidates")
            appendLine()
            appendLine("A word of a module's name used as a package segment in other modules' sources: an external system's code spread around, or a word to rule out.")
            appendLine()
            appendLine("| Word | Its modules | Files elsewhere |")
            appendLine("| --- | --- | --- |")
            for (v in result.vendors) appendLine("| ${v.word} | ${v.home.joinToString()} | ${v.elsewhere.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }} |")
            appendLine()
        }
        if (result.generated.isNotEmpty()) {
            appendLine("## Generated code")
            appendLine()
            appendLine("Source files under an `openapi` or `generated` package, or marked generated: freeze those modules if they are generated as a whole.")
            appendLine()
            for ((module, n) in result.generated.entries.sortedByDescending { it.value }) appendLine("- $module: $n files")
            appendLine()
        }
        appendLine("## Draft configuration")
        appendLine()
        appendLine("```properties")
        appendLine("# Proposed by the survey: confirm each line.")
        appendLine("project = .")
        appendLine("applications = ${result.applications.sorted().joinToString(",")}")
        appendLine("# Generated modules (check they are generated whole):")
        appendLine("freeze = ${result.generated.keys.sorted().joinToString(",")}")
        result.vendors.forEach { appendLine("vendor.${it.word} = ${it.word}") }
        result.teams.forEachIndexed { i, team -> appendLine("team.team${i + 1} = ${team.authors.flatMap { it.emails }.joinToString(",")}") }
        if (result.packageDepth > 0) appendLine("packageDepth = ${result.packageDepth}")
        appendLine("```")
    }
}
