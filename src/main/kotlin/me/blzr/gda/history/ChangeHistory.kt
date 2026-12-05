package me.blzr.gda.history

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * How often each source file changed (D044): the number of non-merge commits touching it within [days], read from
 * the target's git history with `git log` (read-only). Kept apart from the optimizer, which only sees the weights.
 *
 * Keys are source paths relative to their source root (`com/x/Foo.kt`), so they match a class's package and its
 * `SourceFile` attribute whatever module the file lives in today. Only main sources count: a change to a test reruns
 * its own module alone.
 */
object ChangeHistory {
    private val SOURCE_ROOT = Regex("""(?:^|/)src/main/(?:kotlin|java|groovy)/(.+\.(?:kt|java|groovy))$""")

    fun read(projectDir: File, days: Int): Map<String, Int> {
        val process = ProcessBuilder(
            "git", "log", "--since=$days.days", "--no-merges", "--name-only", "--format=@",
            "--", "*.kt", "*.java", "*.groovy",
        ).directory(projectDir).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(2, TimeUnit.MINUTES)) { "git log took too long in $projectDir" }
        check(process.exitValue() == 0) { "git log failed in $projectDir: ${output.take(300)}" }
        return count(output)
    }

    /** Counts the commits touching each main source file in `git log --name-only --format=@` output. */
    fun count(log: String): Map<String, Int> {
        val counts = HashMap<String, Int>()
        for (commit in log.split('@').drop(1)) {
            val files = commit.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
                .mapNotNull { SOURCE_ROOT.find(it)?.groupValues?.get(1) }.toSet()
            for (file in files) counts.merge(file, 1, Int::plus)
        }
        return counts
    }
}
