package me.blzr.gda.history

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * A pluggable measure of how much each source file changed (D044, D062), read from the target's git history
 * (read-only). Kept apart from the optimizer, which only sees the weights.
 *
 * Keys are source paths relative to their source root (`com/x/Foo.kt`), so they match a class's package and its
 * `SourceFile` attribute whatever module the file lives in today. Only main sources count: a change to a test reruns
 * its own module alone.
 */
interface ChangeMetric {
    /** The name a run configuration selects it by (`history.metric`). */
    val name: String

    /** Each main source file's weight over the last [days] of history. */
    fun read(projectDir: File, days: Int): Map<String, Int>
}

/** The metrics a run can choose from. */
object ChangeMetrics {
    val all: List<ChangeMetric> = listOf(CommitCount, LineChurn, NoHistory)

    fun named(name: String): ChangeMetric =
        requireNotNull(all.find { it.name == name }) { "No history metric '$name'; known: ${all.joinToString { it.name }}" }
}

/** Off: no change weights, so no rebuild cost. */
object NoHistory : ChangeMetric {
    override val name = "none"
    override fun read(projectDir: File, days: Int) = emptyMap<String, Int>()
}

/** How many non-merge commits touched each file: every change counts once, however big. */
object CommitCount : ChangeMetric {
    override val name = "commits"

    override fun read(projectDir: File, days: Int) = count(Git.log(projectDir, days, "--name-only", "--format=tformat:@"))

    /** Counts the commits touching each main source file in `git log --name-only --format=@` output. */
    fun count(log: String): Map<String, Int> {
        val counts = HashMap<String, Int>()
        for (commit in log.split('@').drop(1)) {
            val files = commit.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull(Git::sourceKey).toSet()
            for (file in files) counts.merge(file, 1, Int::plus)
        }
        return counts
    }
}

/** How many lines were added and removed in each file: a rewrite weighs more than a typo fix. */
object LineChurn : ChangeMetric {
    override val name = "churn"

    override fun read(projectDir: File, days: Int) = count(Git.log(projectDir, days, "--numstat", "--format="))

    /** Sums added and removed lines per main source file in `git log --numstat` output; binary files (`-`) skip. */
    fun count(log: String): Map<String, Int> {
        val counts = HashMap<String, Int>()
        for (line in log.lineSequence()) {
            val parts = line.trim().split('\t')
            if (parts.size != 3) continue
            val added = parts[0].toIntOrNull() ?: continue
            val removed = parts[1].toIntOrNull() ?: continue
            val key = Git.sourceKey(parts[2]) ?: continue
            counts.merge(key, added + removed, Int::plus)
        }
        return counts
    }
}

/**
 * Which team changes each file (Conway's law, D064): for each main source file, the commits by each team within the
 * window. A team is a set of authors, matched by name or email, case-insensitive; commits by anyone else don't count.
 */
object TeamOwnership {
    /** Starts each commit's header: `%x01`, since `@` appears in emails. */
    const val COMMIT = '\u0001'

    fun read(projectDir: File, days: Int, teams: Map<String, List<String>>): Map<String, Map<String, Int>> =
        count(Git.log(projectDir, days, "--name-only", "--format=tformat:%x01%an%x09%ae"), teams)

    /** Counts per file and team in `git log --name-only --format=tformat:%x01name%x09email` output (emails hold `@`). */
    fun count(log: String, teams: Map<String, List<String>>): Map<String, Map<String, Int>> {
        val byAuthor = teams.flatMap { (team, authors) -> authors.map { it.trim().lowercase() to team } }.toMap()
        val counts = HashMap<String, HashMap<String, Int>>()
        for (commit in log.split(COMMIT).drop(1)) {
            val lines = commit.lines()
            val (name, email) = lines.first().split('\t').let { it.first().trim().lowercase() to it.getOrElse(1) { "" }.trim().lowercase() }
            val team = byAuthor[name] ?: byAuthor[email] ?: continue
            val files = lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull(Git::sourceKey).toSet()
            for (file in files) counts.getOrPut(file) { HashMap() }.merge(team, 1, Int::plus)
        }
        return counts
    }
}

/**
 * Files changed together (D071): per pair of main source files, the commits touching both. Pairs a static graph
 * can't see (a change here always needs one there) are hidden coupling. A commit touching more than [maxFiles]
 * files (a rename, a reformat, a dependency bump) says nothing about coupling and is skipped.
 */
object CoChange {
    fun read(projectDir: File, days: Int, maxFiles: Int): Map<Pair<String, String>, Int> =
        count(Git.log(projectDir, days, "--name-only", "--format=tformat:@"), maxFiles)

    /** Counts per file pair (ordered `first < second`) in `git log --name-only --format=tformat:@` output. */
    fun count(log: String, maxFiles: Int): Map<Pair<String, String>, Int> {
        val counts = HashMap<Pair<String, String>, Int>()
        for (commit in log.split('@').drop(1)) {
            val files = commit.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull(Git::sourceKey).toSortedSet()
            if (files.size < 2 || files.size > maxFiles) continue
            val list = files.toList()
            for (i in list.indices) for (j in i + 1 until list.size) counts.merge(list[i] to list[j], 1, Int::plus)
        }
        return counts
    }
}

/**
 * Commit subjects with the main source files each commit touched, for signals read from the messages: tasks (D073)
 * and fixes (D074).
 */
object CommitMessages {
    data class Commit(val subject: String, val files: Set<String>)

    /** Marks each commit's header: `%x01`, as a subject may hold anything printable. */
    const val COMMIT = '\u0001'

    fun read(projectDir: File, days: Int): List<Commit> = parse(Git.log(projectDir, days, "--name-only", "--format=tformat:%x01%s"))

    fun parse(log: String): List<Commit> = log.split(COMMIT).drop(1).map { chunk ->
        val lines = chunk.lines()
        Commit(lines.first().trim(), lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull(Git::sourceKey).toSet())
    }

    /** Per task id found in a subject (by [pattern]), every main source file its commits touched. */
    fun tasks(commits: List<Commit>, pattern: Regex): Map<String, Set<String>> {
        val files = HashMap<String, MutableSet<String>>()
        for (commit in commits) for (id in pattern.findAll(commit.subject).map { it.value }.toSet()) files.getOrPut(id) { HashSet() } += commit.files
        return files.filterValues { it.isNotEmpty() }
    }

    /** Per main source file, the commits whose subject matches [pattern] (fixes, reverts). */
    fun fixes(commits: List<Commit>, pattern: Regex): Map<String, Int> {
        val counts = HashMap<String, Int>()
        for (commit in commits) if (pattern.containsMatchIn(commit.subject)) for (file in commit.files) counts.merge(file, 1, Int::plus)
        return counts
    }
}

/**
 * Who changes each file (D076): per main source file, the commits of each author (by email, lower case) in the
 * window. Read for the report's knowledge section: modules one person knows.
 */
object Authors {
    fun read(projectDir: File, days: Int): Map<String, Map<String, Int>> =
        count(Git.log(projectDir, days, "--name-only", "--format=tformat:%x01%ae"))

    fun count(log: String): Map<String, Map<String, Int>> {
        val counts = HashMap<String, HashMap<String, Int>>()
        for (commit in log.split(CommitMessages.COMMIT).drop(1)) {
            val lines = commit.lines()
            val author = lines.first().trim().lowercase()
            for (file in lines.drop(1).map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull(Git::sourceKey).toSet()) {
                counts.getOrPut(file) { HashMap() }.merge(author, 1, Int::plus)
            }
        }
        return counts
    }

    /**
     * The report section: per module, its file-commits, authors, the top author's share, and its bus factor (the
     * fewest authors who made more than half of its commits). Modules one person knows come first.
     */
    fun section(byFile: Map<String, Map<String, Int>>, moduleOf: (String) -> String?): String = buildString {
        val byModule = HashMap<String, HashMap<String, Int>>()
        for ((file, authors) in byFile) {
            val module = moduleOf(file) ?: continue
            for ((author, commits) in authors) byModule.getOrPut(module) { HashMap() }.merge(author, commits, Int::plus)
        }
        if (byModule.isEmpty()) return ""
        appendLine("## Knowledge per module")
        appendLine()
        appendLine(
            "Who changed each module in the history window (D076). Bus factor: the fewest people who made more than half " +
                "of its commits; 1 means one person knows it.",
        )
        appendLine()
        appendLine("| Module | File-commits | Authors | Top author's share | Bus factor |")
        appendLine("| --- | --- | --- | --- | --- |")
        val rows = byModule.map { (module, authors) ->
            val total = authors.values.sum()
            val sorted = authors.values.sortedDescending()
            var covered = 0
            val bus = sorted.indexOfFirst { covered += it; covered * 2 > total } + 1
            listOf(module, total, authors.size, 100 * sorted.first() / total, bus)
        }.sortedWith(compareBy({ it[4] as Int }, { -(it[1] as Int) }))
        for (row in rows) appendLine("| ${row[0]} | ${row[1]} | ${row[2]} | ${row[3]} % | ${row[4]} |")
        appendLine()
    }
}

internal object Git {
    /**
     * The history window's end, when a run fixes it (`historyUntil`): the window is then the days before it, so the
     * same configuration reads the same history after new commits (D134). Null: up to now.
     */
    @Volatile
    var until: java.time.OffsetDateTime? = null

    private val SOURCE_ROOT = Regex("""(?:^|/)src/main/(?:kotlin|java|groovy)/(.+\.(?:kt|java|groovy))$""")

    /** A Python `src/` layout's file (D147): the key is its path under `src`, as the Python reader's sources. */
    private val PYTHON_SOURCE_ROOT = Regex("""(?:^|/)src/(?!main/|test/)(.+\.py)$""")

    /**
     * A Python project's top-level packages (PY9): in a flat layout they sit at the repository's root, and a file
     * under one is keyed by its own path. Empty for anything else.
     */
    @Volatile
    var pythonPackages: Set<String> = emptySet()

    /** The path under its source root of a main source file, or null for anything else. */
    fun sourceKey(path: String): String? =
        SOURCE_ROOT.find(path)?.groupValues?.get(1) ?: PYTHON_SOURCE_ROOT.find(path)?.groupValues?.get(1)
            ?: path.takeIf { it.endsWith(".py") && it.substringBefore('/') in pythonPackages }

    /** Whether [dir] is inside a git work tree: a copy without `.git` has no history to read (SB7). */
    fun isRepository(dir: File): Boolean = try {
        val process = ProcessBuilder("git", "rev-parse", "--is-inside-work-tree").directory(dir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor(1, TimeUnit.MINUTES) && process.exitValue() == 0 && output.trim() == "true"
    } catch (_: Exception) {
        false
    }

    /**
     * The sources' fingerprint at [dir] (D139): its commit, the files changed or untracked, and the uncommitted diff,
     * hashed. Empty outside a git repository (a cache is then reused as before).
     */
    fun fingerprint(dir: File): String {
        fun run(vararg args: String): String? = try {
            val process = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start()
            val output = process.inputStream.readBytes()
            if (process.waitFor(2, TimeUnit.MINUTES) && process.exitValue() == 0) String(output) else null
        } catch (_: Exception) {
            null
        }
        val head = run("rev-parse", "HEAD") ?: return ""
        val status = run("status", "--porcelain", "--untracked-files=all") ?: return ""
        val diff = run("diff", "HEAD") ?: return ""
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest((head + status + diff).toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun log(projectDir: File, days: Int, vararg options: String): String {
        val end = until
        val window = if (end == null) listOf("--since=$days.days") else listOf("--since=${end.minusDays(days.toLong())}", "--until=$end")
        val command = listOf("git", "log") + window + listOf("--no-merges") + options + listOf("--", "*.kt", "*.java", "*.groovy")
        val process = ProcessBuilder(command).directory(projectDir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(2, TimeUnit.MINUTES)) { "git log took too long in $projectDir" }
        check(process.exitValue() == 0) { "git log failed in $projectDir: ${output.take(300)}" }
        return output
    }
}
